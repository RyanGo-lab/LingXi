package app.lingxi

/** Absolute offset. Positive means the lyric clock is ahead of the player. */
fun alignedOffset(original:Long,heard:Long):Int?{
    if(original<0 || heard<0 || original-heard !in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong())return null
    return (original-heard).toInt()
}

// Reuse a complete timeline only if every local line is found in order. Never substitute remote text.
fun matchTimeline(rows:List<Line>,remote:List<Line>):List<Long>?{
    if(rows.isEmpty() || remote.size<rows.size)return null
    val keys=remote.map{normalizedSong(it.text.substringBefore('\n'))}
    var j=0
    val result=mutableListOf<Long>()
    for(row in rows){
        val key=normalizedSong(row.text.substringBefore('\n'))
        if(key.isEmpty())return null
        while(j<keys.size && keys[j]!=key)j++
        if(j>=keys.size || remote[j].ms<0)return null
        result+=remote[j++].ms
    }
    return fillMarks(result)
}

fun estimateTimeline(rows:List<Line>,points:List<Long?>,duration:Long,reference:List<Long>?):List<Long>?{
    if(points.size!=rows.size || points.isEmpty())return null
    val anchors=points.indices.filter{points[it]!=null}
    if(reference!=null && (reference.size!=rows.size || reference.zipWithNext().any{(a,b)->a>=b}))return null
    if(anchors.isEmpty())return reference?.takeIf{duration<=0 || it.last()<duration}
    val first=anchors.first()
    val start=points[first]!!
    if(reference!=null && anchors.size==1){
        val shifted=reference.map{it-reference[first]+start}
        return shifted.takeIf{it.first()>=0 && (duration<=0 || it.last()<duration)}
    }
    if(first!=0)return null
    if(points.last()!=null && reference==null)return fillMarks(points)
    val times=points.toMutableList()
    val weights=DoubleArray(rows.size+1)
    for(i in rows.indices){
        val n=normalizedSong(rows[i].text.substringBefore('\n')).length.coerceIn(2,48)
        weights[i+1]=weights[i]+(1.5+kotlin.math.sqrt(n.toDouble()))
    }
    val end=if(points.last()==null){
        if(duration<=start)return null
        times.add(duration);rows.size
    }else rows.lastIndex
    var a=0
    for(b in 1..end){
        val until=times[b]?:continue
        val from=times[a]!!
        if(until-from<(b-a)*30L)return null
        for(i in a+1 until b){
            val part=if(reference!=null && b<rows.size)
                (reference[i]-reference[a]).toDouble()/(reference[b]-reference[a])
                else (weights[i]-weights[a])/(weights[b]-weights[a])
            times[i]=from+((until-from)*part).toLong()
        }
        a=b
    }
    return fillMarks(times.take(rows.size))
}
