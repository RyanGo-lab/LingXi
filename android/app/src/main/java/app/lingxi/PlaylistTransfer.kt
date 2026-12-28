package app.lingxi

import java.util.Base64
import kotlin.math.abs

// Missing slots live in Playlist.ids so moves and deletes preserve their place.
// A reserved prefix cannot collide with a locally generated track UUID.
internal data class ImportSong(val name:String,val by:String="",val time:Long=0,val album:String="",val path:String=""){
    fun pending():String{
        val text=listOf(name.take(180),by.take(120),time.toString(),album.take(120)).joinToString("\u001f"){it.replace('\u001f',' ')}
        return "~1"+Base64.getUrlEncoder().withoutPadding().encodeToString(text.toByteArray())
    }
    companion object{
        fun read(id:String):ImportSong?=if(!id.startsWith("~1"))null else runCatching{
            val s=String(Base64.getUrlDecoder().decode(id.drop(2)),Charsets.UTF_8).split('\u001f')
            ImportSong(s[0],s[1],s[2].toLong(),s[3])
        }.getOrNull()
    }
}
internal data class ImportRow(val song:ImportSong,val match:String?,val options:List<String> = emptyList(),val index:Int=0)
internal fun Track.portable()=ImportSong(title,artist,duration,album)
internal fun playlistName(base:String,used:Collection<String>):String{
    val title=base.trim().take(96).ifBlank{"导入歌单"}
    if(title !in used)return title
    var i=2
    while("$title ($i)" in used)i++
    return "$title ($i)"
}
private val numberPrefix=Regex("""^\s*\d{1,5}(?:[、.．]\s*|\s*[-:]\s+)(?=\D)""")
private val audioExt=Regex("""(?i)\.(?:flac|mp3|m4a|wav|aiff?|aac|opus|ogg|ape|wma|alac|dsf|dff|wv)$""")
private val pairSplit=Regex("""\s+[-–—－]\s+|[—－]|(?<=[\u4e00-\u9fff])-(?=[\u4e00-\u9fff])""")
private fun secs(text:String):Long{
    val v=text.trim().split(':','：')
    if(v.size !in 1..3)return 0
    var total=0.0
    for(n in v)total=total*60+(n.toDoubleOrNull()?:return 0)
    if(total !in 0.0..86400000.0)return 0
    return (if(v.size==1&&total>=10000)total else total*1000).toLong()
}
private fun plain(line:String,path:String="",length:Long=0):ImportSong?{
    val clean=line.trim().replace(numberPrefix,"").replace(audioExt,"").trim()
    if(clean.isBlank())return null
    val fields=clean.split(pairSplit,limit=2)
    val (name,artist)=when{
        clean.contains('《')&&clean.contains('》')->identify("$clean.x")
        fields.size==2->fields[1] to fields[0]
        else->clean to ""
    }
    return ImportSong(cleanTitle(name).take(240),artist.trim().take(160),length,path=path.take(2048))
}
private fun delimited(line:String,d:Char):List<String>{
    val fields=ArrayList<String>()
    var quote=false
    val field=StringBuilder()
    var n=0
    while(n<line.length){
        val c=line[n++]
        when{
            c=='"'&&quote&&line.getOrNull(n)=='"'->{field.append(c);n++}
            c=='"'->quote=!quote
            c==d&&!quote->{fields+=field.toString().trim();field.clear()}
            else->field.append(c)
        }
    }
    fields+=field.toString().trim()
    return fields
}
internal fun parseTable(rows:List<List<String>>):List<ImportSong>{
    val first=rows.firstOrNull{row->row.any{it.isNotBlank()}}?:return emptyList()
    fun column(vararg labels:String)=first.indexOfFirst{it.trim().lowercase().replace(" ","") in labels}
    val title=column("标题","歌曲名称","歌曲","歌名","歌曲名","曲名","音乐名称","名称","title","name","song","track","trackname")
    val artist=column("歌手","歌手名","艺术家","演唱","作者","artist","artistname","artistname(s)","artists","歌手名称")
    val length=column("时长","歌曲时长","长度","duration","durationms","duration(ms)","length","time")
    val album=column("专辑","专辑名","专辑名称","album","albumname")
    val result=ArrayList<ImportSong>()
    for(r in rows.drop(if(title>=0)rows.indexOf(first)+1 else 0)){
        fun value(i:Int)=r.getOrNull(i).orEmpty().trim()
        if(r.size<=1&&title<0){plain(value(0))?.let{result+=it};continue}
        val start=if(title<0&&r.size>=3&&value(0).toIntOrNull()!=null)1 else 0
        val name=value(if(title<0)start else title)
        if(name.isBlank())continue
        val by=value(if(title<0)start+1 else artist)
        result+=ImportSong(name.take(240),by.take(160),secs(value(length)),value(album).take(160))
    }
    return result
}
internal fun parseCollection(text:String,file:String=""):List<ImportSong>{
    require(text.length<=4_000_000&&!text.contains('\u0000')){"文件不是可用的歌单文本"}
    val lines=text.removePrefix("\uFEFF").lineSequence().map{it.trim()}.filter{it.isNotEmpty()}.take(20005).toList()
    require(lines.size<20005&&lines.all{it.length<8192}){"歌单过长，请按一万首以内分开导入"}
    val first=lines.firstOrNull().orEmpty()
    val ext=file.substringAfterLast('.',"").lowercase()
    if(ext in listOf("m3u","m3u8")||first.startsWith("#EXT")||lines.any{it.startsWith("content://")}){
        require(lines.none{it.startsWith("#EXT-X-")}){"不支持流媒体分片清单，请选择歌曲列表"}
        val result=ArrayList<ImportSong>()
        var next:ImportSong?=null
        for(line in lines){
            if(line.startsWith("#EXTINF:",true)){
                next=plain(line.substringAfter(',',""),length=secs(line.substringAfter(':').substringBefore(',')))
            }else if(!line.startsWith("#")){
                val leaf=line.substringBefore('?').substringAfterLast('/').substringAfterLast('\\')
                val meta=next?.copy(path=line.take(2048))?:plain(leaf,line)
                if(meta!=null)result+=meta
                next=null
            }
        }
        return result
    }
    val d=when{
        '\t' in first->'\t'
        ext=="csv"||first.substringBefore(',').trim('"').lowercase() in listOf("歌名","歌曲名","歌曲名称","歌手","歌曲","title","track name","序号")->if(first.count{it==';'}>first.count{it==','})';' else ','
        else->null
    }
    if(d!=null)return parseTable(lines.map{delimited(it,d)})
    return lines.filterNot{it.startsWith("#")||it.startsWith("http",true)}.mapNotNull{
        if(audioExt.containsMatchIn(it))plain(it.substringAfterLast('/').substringAfterLast('\\'),it) else plain(it)
    }
}
private val alt=Regex("""(?i)[（(【\[][^）)】\]]+[）)】\]]|(?:\b(?:live|remix|cover|instrumental|demo)\b|现场版|原唱版|伴奏|翻唱|DJ版)$""")
private fun base(s:String)=normalizedSong(cleanTitle(s).replace(alt,"")).take(110)
internal class SongIndex(tracks:List<Track>){
    private data class Entry(val t:Track,val title:String,val artist:String,val key:String)
    private val locations=tracks.associateBy{it.location}
    private val entries=tracks.map{
        val (title,by)=it.searchName()
        Entry(it,title,by,base(title))
    }
    private val byTitle=entries.groupBy{it.key}
    private val byArtist=entries.filter{it.artist.isNotBlank()}.groupBy{normalizedSong(it.artist)}
    private val byFirst=entries.groupBy{it.key.take(2)}
    fun match(s:ImportSong,index:Int=0):ImportRow{
        locations[s.path]?.takeIf{t->s.path.isNotBlank()&&(s.name==s.path.substringAfterLast('/')||(normalizedSong(t.title)==normalizedSong(s.name)&&(s.by.isBlank()||normalizedSong(t.artist)==normalizedSong(s.by))))}?.let{return ImportRow(s,it.id,index=index)}
        val key=base(s.name)
        val artist=base(s.by)
        val regular=byTitle[key].orEmpty()
        val flipped=if(artist.isNotEmpty())byTitle[artist].orEmpty() else emptyList()
        val approx=if(regular.isEmpty())(byArtist[normalizedSong(s.by)].orEmpty().take(80)+
            (if(key.length>=3)byFirst[key.take(2)].orEmpty().take(32) else emptyList())) else emptyList()
        val candidates=(regular+flipped+approx).distinctBy{it.t.id}.take(150)
        val scored=candidates.mapNotNull{e->
            val reversed=e.key==artist&&artist!=key&&normalizedSong(e.artist)==normalizedSong(s.name)
            if(e.key!=key&&!reversed&&e !in approx)return@mapNotNull null
            val name=if(reversed)s.by else s.name
            val who=if(reversed)s.name else s.by
            val exact=normalizedSong(cleanTitle(e.title))==normalizedSong(cleanTitle(name))
            val same=who.isNotBlank()&&normalizedSong(who).isNotBlank()&&normalizedSong(who)==normalizedSong(e.artist)
            val album=s.album.isNotBlank()&&normalizedSong(s.album)==normalizedSong(e.t.album)
            val delta=if(s.time>0&&e.t.duration>0)abs(s.time-e.t.duration) else -1
            val near=likeness(e.title,name)
            if(!exact && e.key!=key && near<.68)return@mapNotNull null
            val score=(near*40).toInt()+(if(same)40 else 0)+(if(album)10 else 0)+(if(delta in 0..2000)10 else 0)
            val certain=key.isNotEmpty()&&exact&&delta<=5000&&((same&&!descriptiveArtist(who))||
                (who.isBlank()&&delta in 0..1000&&album))
            Triple(e.t.id,score,certain)
        }.sortedByDescending{it.second}
        val best=scored.firstOrNull()
        val matched=best?.takeIf{it.third&&(scored.size==1||scored[1].second+8<=it.second)}?.first
        return ImportRow(s,matched,scored.take(5).map{it.first},index)
    }
}
internal fun portableM3u(ids:List<String>,map:Map<String,Track>)=buildString{
    appendLine("#EXTM3U")
    for(id in ids){
        val t=map[id]
        val song=t?.portable()?:ImportSong.read(id)?:continue
        val label=listOf(song.by,song.name).filter{it.isNotBlank()}.joinToString(" - ").replace('\n',' ').replace('\r',' ')
        appendLine("#EXTINF:"+(if(song.time>0)song.time/1000 else -1)+","+label)
        appendLine(t?.location?:"lingxi-missing://track")
    }
}
