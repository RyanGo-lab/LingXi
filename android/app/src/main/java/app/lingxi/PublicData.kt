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
                source="Apple Music"
            ))
        }
    }
}

internal fun itunesCountries(title:String,artist:String):List<String>{
    val text=title+" "+artist
    return when{
        text.any{it in 'ぁ'..'ヿ'}->listOf("JP","US")
        text.any{it in '一'..'鿿'}->listOf("TW","US","JP")
        else->listOf("US","JP")
    }
}

private suspend fun findItunes(app:Lingxi,title:String,artist:String,length:Long):List<Match>{
    val cleanName=title.cleanSearch()
    val compact=lyricQueries(title,artist).lastOrNull()?.song?.cleanSearch().orEmpty()
    val terms=listOf(
        listOf(cleanName,artist.substringBefore('/').trim()).filter{it.isNotBlank()}.joinToString(" "),
        listOf(compact,artist.substringBefore('/').trim()).filter{it.isNotBlank()}.joinToString(" "),
        cleanName
    ).filter{it.isNotBlank()}.distinct()
    val out=mutableListOf<Match>()
    val countries=itunesCountries(title,artist)
    for(country in countries){
        for(term in terms.take(2)){
            currentCoroutineContext().ensureActive()
            val url="https://itunes.apple.com/search?media=music&entity=song&limit=10&country=$country&term="+Uri.encode(term)
            val rows=try{readItunes(String(Catalog.get(app,url,""),Charsets.UTF_8))}
            catch(e:CancellationException){throw e}
            catch(_:Exception){continue}
            out+=rows
            if(out.any{it.image.isNotEmpty() && isOfficialRelease(it) && it.matchFor(title,artist,length).safe})return out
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
fun rankRecordings(rows:List<Match>,title:String,artist:String,length:Long):List<Match>{
    return candidates(reconcileDetails(rows,length),title,artist,length).sortedWith(
        compareByDescending<Match>{it.matchFor(title,artist,length).safe && it.image.isNotEmpty()}
            .thenByDescending{officialRank(it)}
            .thenByDescending{it.matchFor(title,artist,length).safe}
            .thenByDescending{it.matchFor(title,artist,length).score}
    )
}
suspend fun findRecordings(app:Lingxi,title:String,artist:String,length:Long,contact:String="",
                            seen:Map<String,List<Match>> = emptyMap()):List<Match> = withContext(Dispatchers.IO){
    if(contact.isNotBlank())return@withContext findBrainz(app,title,artist,length,contact)
    val rows=mutableListOf<Match>()
    rows+=findItunes(app,title,artist,length)
    rows+=seen.values.flatten()
    var failure:Exception?=null
    val unavailable=mutableSetOf<Boolean>()
    val hasOfficialSafe=rows.any{it.source=="Apple Music" && it.image.isNotEmpty() && isOfficialRelease(it) && it.matchFor(title,artist,length).safe}
    if(!hasOfficialSafe)for(step in lyricPlan(title,artist,false,true).sortedByDescending{it.extra}){
        ensureActive()
        if(reconcileDetails(rows,length).any{it.image.isNotEmpty() && it.matchFor(title,artist,length).safe})break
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
    rankRecordings(rows,title,artist,length)
}
fun Match.artLinks():List<String>{
    if(release.matches(Regex("[a-fA-F0-9-]{36}")))return listOf("https://coverartarchive.org/release/$release/front-500")
    val direct=safeImage(image)
    if(source=="Apple Music" && direct.isNotEmpty())return listOf(direct)
    val query=SourceQuery(true,LyricQuery(title,artist)).address().replace("/jsonapi?","/cover?")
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
            if(minOf(bounds.outWidth,bounds.outHeight)>=64)return@withContext bytes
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
