package app.lingxi

import java.util.Locale

/** The returned cursor is in UTF-16 offsets, matching Compose text layout. */
fun sweep(line:Line,now:Long,end:Long,length:Int):Float{
    if(now<line.ms || line.ms<0 || length<=0)return 0f
    if(now>=end && end>line.ms)return length.toFloat()
    val words=line.words
    val i=words.indexOfLast{it.start<=now}
    if(words.isNotEmpty() && i<0)return 0f
    val unit=words.getOrNull(i)
    val from=unit?.from?:0
    val until=unit?.until?:length
    val start=unit?.start?:line.ms
    val stop=unit?.end?.takeIf{it>start}?:words.getOrNull(i+1)?.start?:end
    val f=((now-start).toFloat()/(stop-start).coerceAtLeast(1L)).coerceIn(0f,1f)
    return (from+f*(until-from)).coerceIn(0f,length.toFloat())
}
fun timedEnd(lines:List<Line>,i:Int,duration:Long):Long{
    val start=lines[i].ms
    return lines.getOrNull(i+1)?.ms?:duration.takeIf{it>start}?:maxOf(lines[i].words.lastOrNull()?.end?:0L,start+4000)
}
fun fillMarks(marks:List<Long?>):List<Long>?{
    if(marks.isEmpty() || marks.first()==null || marks.last()==null)return null
    val out=MutableList(marks.size){0L}
    var prev=0
    out[0]=marks.first()!!
    if(out[0]<0)return null
    for(i in 1..marks.lastIndex){
        val t=marks[i]?:continue
        if(t-out[prev]<(i-prev)*30L)return null
        for(j in prev+1..i)out[j]=out[prev]+(t-out[prev])*(j-prev)/(i-prev)
        prev=i
    }
    return out
}
fun stampLines(lines:List<Line>,marks:List<Long?>):String?{
    val times=fillMarks(marks)?:return null
    if(lines.size!=times.size)return null
    return lines.mapIndexed{i,line->
        val v=times[i]
        val stamp=String.format(Locale.ROOT,"[%02d:%02d.%03d]",v/60000,v/1000%60,v%1000)
        line.text.lines().joinToString("\n"){stamp+it}
    }.joinToString("\n")
}
