package app.lingxi

import java.util.Locale
import org.json.JSONObject

// Untimed bilingual text can only be paired when the entire sequence alternates.
internal fun pairedPlain(rows:List<Line>):List<Line>{
    if(rows.size<4 || rows.size%2!=0)return rows
    val pairs=rows.chunked(2)
    if(!pairs.all{(a,b)->languageOf(a.text)!=null && b.text.any{it in '一'..'鿿'} &&
        languageOf(b.text)==null && b.text!=a.text})return rows
    return pairs.map{(a,b)->a.copy(text=a.text+"\n"+b.text)}
}

internal fun JSONObject.lyricText(key:String):String{
    if(isNull(key))return ""
    return when(val value=opt(key)){
        is String->value.trim()
        is JSONObject->if(value.opt("lyric") is String)value.optString("lyric").trim() else ""
        else->""
    }
}

// Only merge a parallel track supplied in the same result. Original lines and word marks survive.
internal fun withTranslation(raw:String,row:JSONObject):String{
    val other=sequenceOf("tlyric","translatedLyrics","t_lrc","tlrc","translatedLyric","transLrc","translation")
        .map{row.lyricText(it)}.firstOrNull{it.length in 1..180000 && it!=raw}?:return raw
    if(raw.length !in 1..180000)return raw
    val lines=parseLrc(raw)
    if(lines.isEmpty())return raw
    return attachChinese(raw,lines,joinChinese(lines,parseSide(other)))
}

internal fun attachChinese(raw:String,lines:List<Line>,combined:List<Line>):String{
    if(lines==combined)return raw
    if(lines.first().ms<0){
        if(combined.size<2 || !combined.all{existingChinese(it)} || raw.lineSequence().any{it.trimStart().startsWith("[")})return raw
        val text=combined.joinToString("\n"){it.text}
        return if(parseLrc(text)==combined)text else raw
    }
    val offset=cueOffset(raw)
    val merged=buildString{
        append(raw.trimEnd())
        combined.forEachIndexed{i,line->
            if(lines[i].text!=line.text){
                val ms=(line.ms+offset).coerceAtLeast(0L)
                append(String.format(Locale.ROOT,"\n[%02d:%02d.%03d]",ms/60000,ms/1000%60,ms%1000))
                append(line.text.substringAfterLast('\n'))
            }
        }
    }
    return if(merged.length<=180000 && parseLrc(merged)==combined)merged else raw
}

internal fun completeRefrains(lines:List<Line>):List<Line>{
    val versions=lines.filter(::existingChinese).groupBy{it.text.substringBefore('\n')}
        .mapValues{(_,rows)->rows.map{it.text.substringAfter('\n')}.distinct().singleOrNull()}
    if(versions.isEmpty())return lines
    return lines.map{line->
        val zh=versions[line.text]
        if(zh==null)line else line.copy(text=line.text+"\n"+zh)
    }
}

internal data class LyricCoverage(val foreign:Int,val paired:Int){
    val bilingual get()=paired>0 && paired*2>=foreign
}
internal fun coverage(raw:String):LyricCoverage{
    val lines=parseLrc(raw)
    val jp=japaneseSong(lines)
    var foreign=0;var paired=0
    for(line in lines)if(languageOf(line.text,jp)!=null){
        foreign++
        if(existingChinese(line))paired++
    }
    return LyricCoverage(foreign,paired)
}
