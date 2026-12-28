package app.lingxi

import android.net.Uri
import java.net.URI
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

private val instrumental=Regex("""(?i)(纯音乐|純音樂|無人聲|无人声|伴奏版?[\s)）】\]]*$|\binstrumental\b|\boff[ -]?vocal\b|インストゥルメンタル)""")
fun instrumentalTitle(s:String)=instrumental.containsMatchIn(s)
fun onlyNotice(s:String)=s.trim().matches(Regex("""(?i)(纯音乐|純音樂|instrumental)([，,。！! ]*(请欣赏|請欣賞)?)?[。！! ]*"""))

private val hosts=listOf("music.126.net","mzstatic.com","kugou.com","gtimg.cn","y.qq.com","qqmusic.qq.com","kuwo.cn","lrc.cx")
private val artworkSize=Regex("""/\d+x\d+bb\.""")
private val unofficialAlbum=Regex("""(?i)(精选|精選|合辑|合輯|合集|抖音|网红|網紅|热歌|熱歌|串烧|串燒|翻唱|伴奏|广场舞|慢摇|karaoke|tribute|lullaby|8-bit|compilation|various artists|greatest hits|best of|hits collection|cover version|sped up|slowed)""")

fun safeImage(raw:String):String{
    val src=raw.trim().replace("{w}","1000").replace("{h}","1000").replace("{f}","jpg")
    val uri=runCatching{URI(src)}.getOrNull()?:return ""
    val site=uri.host?.lowercase()?:return ""
    if(uri.scheme !in listOf("https","http") || uri.userInfo!=null || uri.port!=-1 ||
        hosts.none{site==it || site.endsWith("."+it)})return ""
    return "https:"+uri.rawSchemeSpecificPart
}
fun isOfficialRelease(m:Match):Boolean =
    !unofficialAlbum.containsMatchIn(m.album) && !unofficialAlbum.containsMatchIn(m.artist) && !unofficialAlbum.containsMatchIn(m.title)

private fun officialRank(m:Match):Int{
    val official=isOfficialRelease(m)
    return when{
        m.verifiedRelease && m.release.isNotBlank() && official->5
        m.source=="Apple Music" && m.image.isNotEmpty() && official->4
        m.release.isNotBlank() && official->3
        m.source=="Apple Music" && m.image.isNotEmpty()->2
        m.image.isNotEmpty() && official->1
        else->0
    }
}

fun readItunes(json:String):List<Match>{
    val results=JSONObject(json).optJSONArray("results")?:return emptyList()
    return buildList{
        for(i in 0 until minOf(25,results.length())){
            val row=results.optJSONObject(i)?:continue
            fun value(key:String)=if(row.isNull(key))"" else row.optString(key).trim().take(512)
            val kind=value("kind")
            if(kind.isNotEmpty() && kind!="song")continue
            val title=value("trackName")
            if(title.isEmpty())continue
            val rawArt=value("artworkUrl100").ifEmpty{value("artworkUrl60")}
            val hiRes=if(rawArt.isNotEmpty())artworkSize.replace(rawArt,"/1000x1000bb.") else ""
            val ms=row.optLong("trackTimeMillis",0L).takeIf{it in 1000L..86400000L}?:0L
            val trackNo=row.optInt("trackNumber",0).takeIf{it>0}?.toString().orEmpty()
            add(Match(
                title=title,
                artist=value("artistName"),
                album=value("collectionName"),
                year=value("releaseDate").take(4).takeIf{it.toIntOrNull() in 1000..2999}.orEmpty(),
                length=ms,
                release="",
                image=safeImage(hiRes),
                composer="",
                trackNo=trackNo,
                source="Apple Music",collectionArtist=value("collectionArtistName")
            ))
        }
    }
}

internal fun itunesCountries(title:String,artist:String):List<String>{
    val text=title+" "+artist
    return when{
        text.any{it in 'ぁ'..'ヿ'}->listOf("JP","US")
        text.any{it in '一'..'鿿'}->listOf("CN","TW","US","JP")
        else->listOf("US","JP")
    }
}

private suspend fun findItunes(app:Lingxi,title:String,artist:String,length:Long,album:String,quick:Boolean):List<Match>{
    val cleanName=title.cleanSearch()
    val compact=lyricQueries(title,artist).lastOrNull()?.song?.cleanSearch().orEmpty()
    val primary=lyricQueries(title,artist).firstOrNull{it.artist.isNotBlank() && it.artist!=artist}?.artist?:artist
    val terms=listOf(
        listOf(cleanName,primary.trim()).filter{it.isNotBlank()}.joinToString(" "),
        listOf(compact,primary.trim()).filter{it.isNotBlank()}.joinToString(" "),
        cleanName
    ).filter{it.isNotBlank()}.distinct()
    val out=mutableListOf<Match>()
    val countries=itunesCountries(title,artist)
    for(country in countries.take(if(quick)2 else countries.size)){
        for(term in terms.take(if(country=="CN" || quick)1 else 2)){
            currentCoroutineContext().ensureActive()
            val url="https://itunes.apple.com/search?media=music&entity=song&limit=10&country=$country&term="+Uri.encode(term)
            val rows=try{readItunes(String(Catalog.get(app,url,""),Charsets.UTF_8))}
            catch(e:CancellationException){throw e}
            catch(e:NetworkStatus){if(e.code in listOf(403,429,503))return out else continue}
            catch(_:java.io.IOException){return out}
            catch(_:Exception){continue}
            out+=rows
            if(out.any{it.canAutoCover(title,artist,length,album)})return out
        }
    }
    return out
}

fun readDetails(json:String):List<Match>{
    val data=JSONArray(json)
    return buildList{
        for(i in 0 until minOf(50,data.length())){
            val row=data.optJSONObject(i)?:continue
            fun value(key:String)=if(row.isNull(key))"" else row.optString(key).trim().take(512)
            val extra=row.has("title")
            val title=value(if(extra)"title" else "trackName")
            if(title.isEmpty())continue
            val duration=row.optDouble("duration",0.0)
            add(Match(title,value(if(extra)"artist" else "artistName"),value(if(extra)"album" else "albumName"),
                value("releaseDate").take(4).takeIf{it.toIntOrNull() in 1000..2999}.orEmpty(),
                if(duration in 1.0..86400.0)(duration*1000).toLong() else 0,"",safeImage(value("cover")),
                value("composerName").takeUnless{it=="[]"}.orEmpty(),
                value("trackNumber").takeIf{(it.toIntOrNull()?:0)>0}.orEmpty(),
                if(extra)"LrcAPI" else "LRCLIB"))
        }
    }
}
// A duration belongs to a recording, never infer it from a cover URL or the last lyric.
fun reconcileDetails(rows:List<Match>,duration:Long):List<Match>{
    fun key(m:Match)=normalizedSong(m.title) to normalizedSong(m.artist)
    val timed=rows.filter{it.length>0 && it.artist.isNotBlank()}.groupBy(::key)
    return rows.map{row->
        if(row.length>0 || row.image.isEmpty())return@map row
        val matches=timed[key(row)].orEmpty().filter{it.source!=row.source}
        val album=matches.filter{row.album.isNotBlank() && normalizedSong(it.album)==normalizedSong(row.album)}
        val proof=album.ifEmpty{matches}
        if(proof.isEmpty() || proof.maxOf{it.length}-proof.minOf{it.length}>2500)return@map row
        val ref=proof.minBy{kotlin.math.abs(it.length-duration)}
        row.copy(length=ref.length,source=row.source+" + "+ref.source)
    }
}
private fun Match.sameAlbum(albumHint:String)=usableAlbum(albumHint) && likeness(albumHint,album)==1.0
private fun Match.artistEdition()=collectionArtist.isBlank() || likeness(collectionArtist,artist)>=.9
internal fun Match.canAutoCover(name:String,who:String,ms:Long,hint:String):Boolean {
    val apple=source=="Apple Music" && safeImage(image).isNotBlank()
    if(!apple && !(source=="MusicBrainz" && verifiedRelease && release.isNotBlank()) || album.isBlank())return false
    val f=matchFor(name,who,ms)
    // Video extractions often include several seconds of credits. This exception
    // is for art only, never for timed lyrics or fuzzy recording matches.
    val exactVideo=who.isNotBlank() && likeness(who,artist)==1.0 && likeness(name,title)==1.0 &&
        ms>60000 && f.gap in 0..minOf(16000L,ms/15)
    if(!f.safe && !exactVideo || f.variant || !isOfficialRelease(this) && !sameAlbum(hint))return false
    if(usableAlbum(hint) && !sameAlbum(hint))return false
    return likeness(recordingTitle(title),recordingTitle(name))>=.90 && (who.isNotBlank() && likeness(artist,who)>=.8 || f.gap in 0..1300)
}
// A secondary source can fill a gap but never replace existing art.
internal fun Match.alternateArt(name:String,who:String,ms:Long,hint:String,broad:Boolean):Boolean {
    if(safeImage(image).isBlank() || artist.isBlank() || !isOfficialRelease(this))return false
    val match=matchFor(name,who,ms)
    if(match.variant || likeness(name,title)<.96 || usableAlbum(hint) && !sameAlbum(hint))return false
    if(who.isBlank())return match.gap in 0..(if(broad)3500L else 1300L)
    if(likeness(artist,who)<.9)return false
    return match.gap in 0..5000 || (match.gap<0 && (sameAlbum(hint) || broad && likeness(artist,who)==1.0))
}
internal fun Match.confirmedArt(rows:List<Match>,name:String,who:String,ms:Long,hint:String):Boolean {
    if(who.isNotBlank() || ms<30000 || source!="Apple Music" || album.isBlank() ||
        !alternateArt(name,who,ms,hint,true))return false
    return rows.any{other->other.source in setOf("LRCLIB","MusicBrainz","LrcAPI") &&
        other.length>0 && kotlin.math.abs(other.length-length)<=1500 &&
        likeness(other.artist,artist)==1.0 && likeness(other.title,title)==1.0 &&
        !other.matchFor(name,who,ms).variant}
}

fun rankRecordings(rows:List<Match>,title:String,artist:String,length:Long,album:String=""):List<Match>{
    return candidates(reconcileDetails(rows,length),title,artist,length).sortedWith(
        compareByDescending<Match>{it.canAutoCover(title,artist,length,album)}
            .thenByDescending{it.matchFor(title,artist,length).safe && it.image.isNotEmpty()}
            .thenByDescending{it.sameAlbum(album)}
            .thenByDescending{likeness(it.title,title)==1.0}
            .thenByDescending{officialRank(it)}
            .thenByDescending{it.artistEdition()}
            .thenByDescending{it.matchFor(title,artist,length).gap in 0..3500}
            .thenBy{it.year.toIntOrNull()?:9999}
            .thenByDescending{it.matchFor(title,artist,length).safe}
            .thenByDescending{it.matchFor(title,artist,length).score}
    )
}
internal fun combinedResults(rows:List<Match>,title:String,artist:String,length:Long,album:String):List<Match>{
    val ranked=reconcileDetails(rows,length).distinct().map{m->
        val f=m.matchFor(title,artist,length)
        val score=f.score + (if(f.safe)45 else 0) + (if(m.sameAlbum(album))32 else 0) +
            (if(m.verifiedRelease)14 else 0) + (if(m.artistEdition())8 else 0) +
            (if(m.image.isNotEmpty() || m.release.isNotEmpty())12 else 0) -
            (if(!isOfficialRelease(m))40 else 0) - (if(f.variant)60 else 0) -
            (if(f.gap>12000)35 else 0)
        m to score
    }.sortedByDescending{it.second}.map{it.first}
    return ranked.distinctBy{listOf(it.source,normalizedSong(it.title),normalizedSong(it.artist),normalizedSong(it.album),it.year,it.release)}
        .take(48)
}

internal suspend fun manualSearch(app:Lingxi,title:String,artist:String,length:Long,album:String,
    show:(List<Match>)->Unit):List<Match> = coroutineScope{
    val pool=mutableListOf<Match>()
    val lock=kotlinx.coroutines.sync.Mutex()
    val queries=lyricPlan(title,artist,false,true)
    val jobs=listOf<suspend ()->List<Match>>(
        {findItunes(app,title,artist,length,album,true)},
        {Catalog.search(app,title,artist,"https://github.com/RyanGo-lab/LingXi")},
    )+listOf(true,false).map{extra->suspend {
        val step=queries.firstOrNull{it.extra==extra}
        if(step==null)emptyList() else readDetails(String(Catalog.get(app,step.address(),""),Charsets.UTF_8))
    }}
    jobs.map{job->launch(Dispatchers.IO){
        val found=try{job()}catch(e:CancellationException){throw e}catch(_:Exception){emptyList()}
        if(found.isNotEmpty()){
            lock.lock()
            try{
                pool.addAll(found)
                val results=combinedResults(pool,title,artist,length,album)
                withContext(Dispatchers.Main){show(results)}
            }finally{lock.unlock()}
        }
    }}.joinAll()
    combinedResults(pool,title,artist,length,album)
}

suspend fun findRecordings(app:Lingxi,title:String,artist:String,length:Long,contact:String="",
                            seen:Map<String,List<Match>> = emptyMap(),album:String="",automatic:Boolean=false,broad:Boolean=false):List<Match> = withContext(Dispatchers.IO){
    if(contact.isNotBlank())return@withContext findBrainz(app,title,artist,length,contact)
    val rows=mutableListOf<Match>()
    rows+=findItunes(app,title,artist,length,album,automatic && !broad)
    rows+=seen.values.flatten()
    var failure:Exception?=null
    val unavailable=mutableSetOf<Boolean>()
    if(rows.none{it.canAutoCover(title,artist,length,album)} && (artist.isNotBlank() || broad)){
        try{rows+=Catalog.search(app,title,artist,"https://github.com/RyanGo-lab/LingXi")}
        catch(e:CancellationException){throw e}
        catch(e:Exception){failure=e}
    }
    val hasOfficialSafe=rows.any{it.canAutoCover(title,artist,length,album)}
    if(automatic && hasOfficialSafe && !broad)return@withContext rankRecordings(rows,title,artist,length,album)
    if(!hasOfficialSafe || broad)for(step in lyricPlan(title,artist,false,true).sortedByDescending{it.extra}.take(if(automatic && !broad)3 else 12)){
        ensureActive()
        if(!broad && reconcileDetails(rows,length).any{it.image.isNotEmpty() && it.matchFor(title,artist,length).safe})break
        val url=step.address()
        if(url in seen || step.extra in unavailable)continue
        try{rows+=readDetails(String(Catalog.get(app,url,""),Charsets.UTF_8))}
        catch(e:CancellationException){throw e}
        catch(e:Exception){
            if(e is NetworkStatus && e.code==404)continue
            unavailable+=step.extra
            failure=e
        }
    }
    if(rows.isEmpty())failure?.let{throw it}
    rankRecordings(rows,title,artist,length,album)
}
fun Match.artLinks():List<String>{
    if(release.matches(Regex("[a-fA-F0-9-]{36}")))return listOf(1200,500).map{"https://coverartarchive.org/release/$release/front-$it"}
    val direct=safeImage(image)
    if(source=="Apple Music" && direct.isNotEmpty())return listOf(direct)
    val query=SourceQuery(true,LyricQuery(title,artist)).address().replace("/jsonapi?","/cover?")
    if(direct.isNotBlank())return listOf(direct)
    return listOf(direct,query).filter{it.isNotEmpty()}.distinct()
}
suspend fun fetchArtBytes(app:Lingxi,m:Match):ByteArray=withContext(Dispatchers.IO){
    var failure:Exception?=null
    for(url in m.artLinks()){
        try{
            val bytes=Catalog.get(app,url,"")
            ensureActive()
            val bounds=android.graphics.BitmapFactory.Options().apply{inJustDecodeBounds=true}
            android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
            val short=minOf(bounds.outWidth,bounds.outHeight)
            val long=maxOf(bounds.outWidth,bounds.outHeight)
            if(short>=240 && long<=8192 && short*4>=long*3)return@withContext bytes
            failure=java.io.IOException("封面格式无效")
        }catch(e:CancellationException){throw e}
        catch(e:Exception){
            if(e is NetworkStatus && e.code in listOf(429,503))throw e
            failure=e
        }
    }
    throw failure?:java.io.IOException("无封面地址")
}
suspend fun loadCover(app:Lingxi,t:Track,m:Match):String=withContext(Dispatchers.IO){
    if(t.validArt())t.cover else app.picture(t.id,fetchArtBytes(app,m))
}
