package app.lingxi

import java.nio.ByteBuffer
import java.nio.charset.Charset

data class Syllable(val start:Long,val end:Long,val from:Int,val until:Int)
data class Line(val ms:Long,val text:String,val words:List<Syllable> = emptyList())
fun List<Line>.kind()=when{
    isEmpty()->"未读到歌词"
    any{it.words.isNotEmpty()}->"逐字同步"
    first().ms>=0->"逐行同步"
    else->"纯文本"
}
fun decodeText(bytes:ByteArray):String{
 if(bytes.size>=2 && ((bytes[0].toInt()==-1 && bytes[1].toInt()==-2) || (bytes[0].toInt()==-2 && bytes[1].toInt()==-1)))return String(bytes,Charsets.UTF_16).trimEnd('\u0000')
 return runCatching {
    Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
}.getOrElse {String(bytes,Charset.forName("GB18030"))}.removePrefix("\uFEFF").trimEnd('\u0000')
}

private val stamp=Regex("""\[(\d{1,6}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
private val enhanced=Regex("""<(\d{1,6}):(\d{1,2})(?:[.:](\d{1,3}))?>""")
private val timedRow=Regex("""^\[(\d{1,10}),(\d{1,8})]""")
private val unitStamp=Regex("""\((\d{1,10}),(\d{1,8}),\d+\)""")
private val meta=Regex("""(?i)^\[(ar|ti|al|by|offset|re|ve|length|language|au):.*]$""")
private fun MatchResult.ms():Long{
    val (m,s,f)=destructured
    return m.toLong()*60000+s.toLong()*1000+f.padEnd(3,'0').toLong()
}
internal fun cueOffset(raw:String)=Regex("""(?i)\[offset:\s*([+-]?\d{1,9})]""").find(raw)?.groupValues?.get(1)?.toLongOrNull()?:0
fun parseLrc(raw:String):List<Line>{
    val offset=cueOffset(raw)
    val lines=sortedMapOf<Long,Line>()
    val plain=mutableListOf<Line>()
    val after=mutableListOf<Long?>()
    var preceding:Long?=null
    fun put(time:Long,text:String,stamps:List<Syllable>){
        if(text.isBlank())return
        val key=(time-offset).coerceAtLeast(0L)
        val old=lines[key]
        if(old==null)lines[key]=Line(key,text,stamps)
        else if(text !in old.text.lines())lines[key]=old.copy(text=old.text+"\n"+text)
    }
    raw.lineSequence().map{it.trim()}.filter{it.isNotBlank() && !meta.matches(it)}.forEach{row->
        val yrc=timedRow.find(row)
        val times=if(yrc!=null)listOf(yrc.groupValues[1].toLong()) else stamp.findAll(row).take(64).map{it.ms()}.toList()
        if(times.isEmpty()){
            plain+=Line(-1,row)
            after+=preceding
            preceding=null
            return@forEach
        }
        preceding=times.singleOrNull()?.let{(it-offset).coerceAtLeast(0L)}
        val content=if(yrc==null)stamp.replace(row,"").trim() else row.substring(yrc.range.last+1)
        val pieces=(if(yrc==null)enhanced else unitStamp).findAll(content).toList()
        if(pieces.isEmpty()){times.forEach{put(it,content,emptyList())};return@forEach}
        val words=mutableListOf<Syllable>()
        val clean=StringBuilder(content.substring(0,pieces.first().range.first))
        pieces.forEachIndexed{i,m->
            val next=pieces.getOrNull(i+1)
            val start=if(yrc!=null)m.groupValues[1].toLong() else m.ms()
            val end=if(yrc!=null)start+m.groupValues[2].toLong() else next?.ms()?:start
            val from=clean.length
            clean.append(content.substring(m.range.last+1,next?.range?.first?:content.length))
            if(clean.length>from)words+=Syllable(start-offset,maxOf(start,end)-offset,from,clean.length)
        }
        val text=clean.toString()
        times.forEach{at->
            val delta=at-times.first()
            put(at,text,words.map{it.copy(start=it.start+delta,end=it.end+delta)})
        }
    }
    if(lines.isEmpty())return pairedPlain(plain)
    // Only pair unmarked continuations if each cue has exactly one, in order.
    if(plain.size>=2 && plain.size==lines.size && after==lines.keys.toList()){
        val rows=lines.values.toList()
        val pairs=pairedPlain(rows.zip(plain).flatMap{listOf(it.first,it.second)})
        if(pairs.size==rows.size && rows.none{'\n' in it.text})return pairs
    }
    return lines.values.toList()
}
fun lyricIndex(lines:List<Line>,time:Long):Int{
 if(lines.isEmpty() || lines[0].ms<0)return -1
 val k=lines.binarySearchBy(time){it.ms}
 return if(k>=0)k else -k-2
}
private val trackNumberPrefix=Regex("""(?i)^(?:(?:cd|disc)\s*\d+\s*[-_. ]\s*)?(?:\d{1,3}\s*[-.、_]\s+|\d{2,3}[._、](?!\d)|0\d\s*-\s*(?=.+\s+-\s+)|0\d\s+(?=.+\s+-\s+))""")
private val videoSuffix=Regex("""(?i)\s*[\[【(（]\s*(?:(?:official\s+)?(?:music\s+video|lyric\s+video|mv|audio|video)|官方(?:版|高清)?(?:MV|音乐录像带)|高清MV|1080p|2160p|4K)\s*[\]】)）]\s*$""")
internal fun trackStem(raw:String):String{
    val title=cleanTitle(trimVideoTags(raw))
    var text=title.replaceFirst(trackNumberPrefix,"")
    repeat(3){text=text.replace(videoSuffix,"").trim()}
    return text.ifBlank{title}
}
fun identify(name:String):Pair<String,String>{
    val cleaned=trackStem(name.substringBeforeLast('.'))
    videoName(cleaned)?.let{return it}
    val m=Regex("""^(.*?)《(.+?)》(.*)$""").find(cleaned)
    if(m!=null){
        val prefix=m.groupValues[1].trim(' ','-')
        val core=prefix.replace(Regex("""(?i)\s*(游戏|电影|動畫|动画|动漫|影视|电视剧|原声|来自|出自|OST)$"""),"").trim()
        if(core.isNotBlank() && (core!=prefix || core.matches(Regex("""[a-zA-Z][a-zA-Z0-9'’ &.,-]*\s+[a-zA-Z0-9'’ &.,-]+""")) &&
            m.groupValues[2].any{it in '一'..'鿿'} && m.groupValues[3].contains(Regex("主题曲|配乐|插曲|原声"))))return core to ""
        if(descriptiveArtist(prefix))return m.groupValues[2].trim() to ""
    }
    if(m!=null)return (m.groupValues[2]+" "+m.groupValues[3].trim()).trim() to m.groupValues[1].trim(' ','-')
    val parts=cleaned.split(Regex("""\s+-\s+|[—－]"""),limit=2)
    if(parts.size==2)return parts[1].trim() to parts[0].trim()
    // Don't split hyphenated Western names, numeric titles, or version labels.
    val compact=Regex("""^([\p{IsHan}、·]{2,18})\s*[-_]\s*([\p{IsHan}].*)$""").matchEntire(cleaned)
    if(compact!=null && !Regex("""^(?:现场|翻唱|伴奏|原版|完整版|纯音乐|女声版|男声版)""").containsMatchIn(compact.groupValues[2]))
        return compact.groupValues[2] to compact.groupValues[1]
    return cleaned to ""
}
fun clock(ms:Long):String{
    val s=ms.coerceAtLeast(0)/1000
    return (s/60).toString()+":"+(s%60).toString().padStart(2,'0')
}