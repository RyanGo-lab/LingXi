package app.lingxi

import kotlin.math.*

private val hi=Regex("""(?i)(?<![a-z])hi[\s_‐‑–—-]*res(?:olution)?(?![a-z])""")
private val tech=Regex("""(?i)【百万录音棚】|(?<![a-z])(?:flac|lossless|(?:16|24|32)\s*bits?|\d+(?:\.\d+)?\s*khz|\d+\s*kbps|无损(?:音质)?)(?![a-z])""")
private val empty=Regex("""(?:【[\s·,，/+_-]*】|\[[\s·,，/+_-]*]|\([\s·,，/+_-]*\)|（[\s·,，/+_-]*）)""")
fun cleanTitle(s:String):String{
    var name=s.replace(hi,"").replace(tech,"")
    repeat(2){name=empty.replace(name," ")}
    return name.replace(Regex("""\s+""")," ").trim(' ','-','_','·').ifBlank{s.trim()}
}
fun hasHiName(s:String)=hi.containsMatchIn(s)
fun Track.badge():String{
    val actual=audioBadge(file,bits,sampleRate)
    return if(!actual.startsWith("Hi-Res") && (hasHiName(file)||hasHiName(title)))
        listOf(actual,"Hi-Res 标注").filter{it.isNotEmpty()}.joinToString(" · ") else actual
}
private val description=Regex("""(?i)^(?:<unknown>|unknown(?: artist)?|未知|未知歌手|未知艺术家|佚名|群星|Various Artists|【.*|《.*|.*(?:主题曲|插曲|片尾曲|片头曲|出场BGM|游戏原声|电影配乐))$""")
fun descriptiveArtist(name:String)=description.matches(name.trim())
fun Track.searchName():Pair<String,String>{
    if(!locked && (file.contains('「') || file.contains('『')) &&
        (artist.contains('「') || artist.contains('『') || title.contains("杜比全景声"))){
        val (song,by)=identify(file)
        if(!placeholderTitle(song))return song to by.takeUnless{it.contains('「') || it.contains('『')}.orEmpty()
    }
    val parsed=identify(file)
    val tidy=trackStem(title.replace(Regex("""(?i)\.(mp3|flac|m4a|aac|wav|ogg|opus|ape)$"""),""))
    val parts=if('《' in tidy || (" - " in tidy && artist.isBlank()))identify(tidy+".x") else tidy to ""
    val performer=listOf(artist,parts.second,parsed.second.takeIf{placeholderTitle(tidy) || likeness(parts.first,parsed.first)>=.9 || tidy==trackStem(file.substringBeforeLast('.'))}.orEmpty()).map{it.trim()}.firstOrNull{it.isNotBlank() && !descriptiveArtist(it)}.orEmpty()
    if(performer.isEmpty() && '《' in tidy){
        val before=tidy.substringBefore('《').trim()
        if(before.contains(' ') && before.firstOrNull()?.isLetter()==true && before.first().code<128 &&
            tidy.substringAfter('《').any{it in '一'..'鿿'})return before.removeSuffix("游戏").removeSuffix("电影").trim() to ""
    }
    val name=if(placeholderTitle(tidy) || tidy==file || tidy==trackStem(file.substringBeforeLast('.')))parsed.first else parts.first
    val stripped=name.replace(Regex("""(?i)\.(mp3|flac|m4a|aac|wav|ogg|opus|ape)$"""),"")
        .replace(Regex("""^\s*\d{1,3}[.、_-]\s+"""),"").trim()
    val split=stripped.split(Regex("""\s+[-–—]\s+"""),limit=2)
    val bare=if(split.size==2 && normalizedSong(split[0])==normalizedSong(performer))split.last() else stripped
    return cleanTitle(bare).ifBlank{tidy} to performer
}
fun String.cleanSearch()=replace(Regex("""[“”"《》]""")," ").trim()
internal fun placeholderTitle(value:String)=value.isBlank() || Regex("""(?i)^(?:(?:unknown(?: title)?|track|untitled|audio|未知(?:歌曲|标题|音频)?|未命名|音频|曲目|录音)[ _-]*\d*|[a-f\d]{24,})$""").matches(value.trim())
private val version=Regex("""(?i)\b(live|remix|instrumental|cover|demo|acoustic|karaoke|sped up|slowed)\b|伴奏|翻唱|混剪|(?<![a-z])dj(?![a-z])|粤语版|混音|重制版|重製版|女声版|男声版|加长版|remaster(?:ed)?|现场|現場|合唱|纯音乐|钢琴版|加速版|慢速版|说唱版|倍速|降调|升调""")
private val aliases=mapOf("周杰倫" to "周杰伦","jaychou" to "周杰伦","房東的貓" to "房东的猫")
@androidx.annotation.RequiresApi(29)
private object ChineseKeys{
    private val convert=runCatching{android.icu.text.Transliterator.getInstance("Traditional-Simplified")}.getOrNull()
    @Synchronized fun simplify(key:String)=convert?.transliterate(key)?:key
}
internal fun simplified(s:String)=if(android.os.Build.VERSION.SDK_INT>=29 && s.any{it in '一'..'鿿'})ChineseKeys.simplify(s) else s
private fun canon(s:String):String{
    val key=normalizedSong(s).take(100)
    return aliases[key]?:if(android.os.Build.VERSION.SDK_INT>=29 && key.any{it in '一'..'鿿'})ChineseKeys.simplify(key) else key
}
fun likeness(x:String,y:String):Double{
    val a=canon(x);val b=canon(y)
    if(a.isEmpty() || b.isEmpty())return 0.0
    if(a==b)return 1.0
    val longer=max(a.length,b.length)
    val shorter=min(a.length,b.length)
    val row=IntArray(b.length+1){it}
    for(i in 1..a.length){
        var last=row[0];row[0]=i
        for(j in 1..b.length){
            val old=row[j]
            row[j]=minOf(row[j]+1,row[j-1]+1,last+(if(a[i-1]==b[j-1])0 else 1))
            last=old
        }
    }
    val edit=1.0-row.last().toDouble()/longer
    val contained=shorter>=2 && (a.contains(b) || b.contains(a))
    return if(contained)max(edit,.69+.29*shorter/longer) else edit
}
// Only remove explicit soundtrack credits. Live, remix and cover markers stay significant.
private val soundtrackCredit=Regex("""(?i)\s*[(（\[]\s*(?:from\s+[^)）\]]+|(?:电影|电视剧|动画|游戏|动漫|剧集)?《[^》]+》(?:片尾曲|主题曲|片头曲|插曲|推广曲))\s*[)）\]]$""")
internal fun recordingTitle(s:String)=if(version.containsMatchIn(s))s else s.replace(soundtrackCredit,"").trim().ifBlank{s}

data class Fit(val score:Int,val safe:Boolean,val gap:Long,val variant:Boolean)
fun fit(title:String,artist:String,length:Long,candidate:String,who:String,ms:Long):Fit{
    val titleScore=likeness(recordingTitle(cleanTitle(title)),recordingTitle(cleanTitle(candidate)))
    val author=likeness(artist,who)
    val gap=if(ms>0 && length>0)abs(ms-length) else -1
    fun variants(s:String)=version.findAll(s).map{when(val key=it.value.lowercase()){
        "現場","现场"->"live"
        "重制版","重製版","remastered"->"remaster"
        "翻唱"->"cover"
        else->key
    }}.toSet()
    val mismatch=variants(title)!=variants(candidate)
    val time=when{gap<0->8;gap<=1000->26;gap<=2500->23;gap<=4500->17;gap<=7000->10;gap<=12000->0;else->-20}
    val known=artist.isNotBlank() && who.isNotBlank()
    val raw=49*titleScore+(if(known)25*author else 10.0)+time-(if(mismatch)36 else 0)
    val safe=!mismatch && if(known)author>=.80 &&
        ((titleScore>=.78 && gap in 0..5000) || (titleScore>=.65 && author>=.98 && gap in 0..1500) ||
        (titleScore==1.0 && author==1.0 && (gap==-1L || gap<=7000)))
        else titleScore==1.0 && gap in 0..1300 && who.isNotBlank()
    return Fit(raw.roundToInt().coerceIn(0,100),safe,gap,mismatch)
}
fun Hit.matchFor(title:String,artist:String,length:Long):Fit{
    val base=fit(title,artist,length,song,this.artist,duration)
    if(source!="LrcAPI")return base
    val afterEnd=length>0 && lastCue>length+2000
    // Missing duration is common. Never label the final timestamp as the track's length.
    val plausible=duration>0 || (length>0 && synced && cues>=4 &&
        lastCue in maxOf(length*2/3,length-60000)..(length+2000))
    return if(!afterEnd && plausible)base else base.copy(safe=false,score=(base.score-22).coerceAtLeast(0))
}
fun Match.matchFor(title:String,artist:String,duration:Long)=fit(title,artist,duration,this.title,this.artist,length)
fun candidates(found:List<Match>,title:String,artist:String,duration:Long)=found.distinct().map{
    it to it.matchFor(title,artist,duration)
}.sortedWith(compareByDescending<Pair<Match,Fit>>{it.second.safe}.thenByDescending{it.second.score}
    .thenBy{if(it.second.gap<0)Long.MAX_VALUE else it.second.gap}).map{it.first}
fun Fit.label()=listOf(if(variant)"版本不同" else if(safe)"推荐" else "需核对",
    if(gap<0)"时长未知" else "相差 %.1f 秒".format(gap/1000.0)).joinToString(" · ")
