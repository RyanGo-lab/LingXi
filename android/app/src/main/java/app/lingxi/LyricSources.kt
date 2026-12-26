package app.lingxi

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONArray

internal fun extraLyric(song:String,artist:String,album:String,durationSeconds:Double,raw:String):Hit? {
    val words=raw.trim().removePrefix("\uFEFF")
    if(song.isBlank() || words.length !in 1..180000 || words.startsWith("<html",true) ||
        words.startsWith("<!DOCTYPE",true) || words=="null")return null
    val lines=parseLrc(words)
    if(lines.isEmpty() || lines.all{it.text.isBlank()})return null
    val ms=if(durationSeconds in 1.0..86400.0)(durationSeconds*1000).toLong() else 0L
    return Hit(song,artist,album,ms,words,lines.first().ms>=0,"LrcAPI",lastCue=lines.last().ms,cues=lines.size)
}

internal fun readLrcApi(json:String):List<Hit>{
    val rows=JSONArray(json)
    return buildList{
        for(i in 0 until rows.length().coerceAtMost(50)){
            val row=rows.optJSONObject(i)?:continue
            fun field(key:String)=if(row.isNull(key))"" else row.optString(key).trim()
            extraLyric(field("title"),field("artist"),field("album"),row.optDouble("duration",0.0),withTranslation(row.lyricText("lrc"),row))?.let{add(it)}
        }
    }
}

internal data class SourceQuery(val extra:Boolean,val query:LyricQuery)
internal fun lyricPlan(title:String,artist:String,wide:Boolean,expanded:Boolean):List<SourceQuery>{
    val q=lyricQueries(title,artist)
    if(q.isEmpty())return emptyList()
    val standard=q.map{SourceQuery(false,it)}
    if(!expanded)return standard
    val other=q.filterNot{it.free}.distinct().let{if(wide)it else (it.take(2)+it.last()).distinct()}
        .map{SourceQuery(true,it)}
    val cjk=title.any{it in '一'..'鿿'||it in 'ぁ'..'ヿ'}
    return (if(cjk)other.take(1)+standard.take(1) else standard.take(1)+other.take(1))+
        other.drop(1)+standard.drop(1)
}

internal suspend fun collectLyrics(title:String,artist:String,length:Long,wide:Boolean,expanded:Boolean,
                                  fetch:suspend (SourceQuery)->List<Hit>):List<Hit>{
    val hits=mutableListOf<Hit>()
    val unavailable=mutableSetOf<Boolean>()
    var error:Exception?=null
    val retried=mutableSetOf<Boolean>()
    var confirmation=false
    for(step in lyricPlan(title,artist,wide,expanded)){
        currentCoroutineContext().ensureActive()
        if(step.extra in unavailable)continue
        try{hits+=fetch(step)}
        catch(e:CancellationException){throw e}
        catch(e:Exception){
            if(confirmation)break
            if(e !is NetworkStatus || e.code!=404){
                if(e !is java.net.SocketTimeoutException || !retried.add(step.extra))unavailable+=step.extra
                if(error==null || e is NetworkStatus && e.code==429)error=e
            }
            continue
        }
        if(confirmation)break
        val exact=if(wide)emptyList() else hits.filter{it.synced && it.matchFor(title,artist,length).safe &&
            normalizedSong(it.song)==normalizedSong(title) &&
            (length<=0 || it.duration==0L || kotlin.math.abs(length-it.duration)<=3500)}
        if(exact.isNotEmpty()){
            if(!expanded || exact.any{it.coverage.bilingual} || exact.none{it.coverage.foreign>=2})break
            // One further query at most, respecting the selected sources and rate limits.
            confirmation=true
        }
    }
    if(hits.isEmpty() && error!=null)throw error
    return ranked(hits,title,artist,length)
}
