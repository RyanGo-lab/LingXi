package app.lingxi

// An external bilingual edition can have a different intro, offset or word timing.
// Use the original text as the anchor. Never transplant its timestamps into this file.
internal fun translatedEdition(raw:String,edition:String):String {
    if(raw==edition || raw.length !in 1..180000 || edition.length !in 1..180000)return raw
    val source=parseLrc(raw)
    val other=parseLrc(edition)
    if(source.isEmpty() || other.none(::existingChinese))return raw
    val jp=japaneseSong(source)
    fun key(line:Line)=normalizedSong(line.text.substringBefore('\n'))
    val keys=source.filter{languageOf(it.text,jp)!=null}.map(::key).filter{it.isNotEmpty()}
    val byKey=other.groupBy(::key)
    val shared=keys.distinct().filter{it in byKey}
    if(shared.size<2 || shared.size*3<keys.distinct().size*2)return raw
    // Homonymous repeated lines with conflicting translations are ambiguous.
    val translations=byKey.mapValues{(_,rows)->rows.filter(::existingChinese).mapNotNull{
        it.text.lines().drop(1).firstOrNull{s->existingChinese(Line(0,"x\n"+s))}
    }.distinct().singleOrNull()}
    val merged=source.map{line->
        val cn=translations[key(line)]
        if(cn.isNullOrBlank() || translationLanguage(line,jp)==null || cn in line.text.lines())line
        else line.copy(text=line.text+"\n"+cn)
    }
    return attachChinese(raw,source,merged)
}

internal fun parallelChinese(raw:String,side:String):String{
    if(raw.length !in 1..180000 || side.length !in 1..180000)return raw
    val lines=parseLrc(raw)
    val alt=parseSide(side)
    if(alt.any(::existingChinese))return translatedEdition(raw,side)
    return attachChinese(raw,lines,joinChinese(lines,alt))
}

internal fun needsChinese(raw:String):Boolean {
    if(raw.length !in 1..180000)return false
    val lines=completeRefrains(parseLrc(raw))
    val jp=japaneseSong(lines)
    return lines.count{translationLanguage(it,jp)!=null}>=2
}

internal fun chooseLyrics(current:String,alternative:String):String{
    if(current.isBlank())return alternative
    if(current==alternative || alternative.isBlank())return current
    val a=parseLrc(current)
    val b=parseLrc(alternative)
    if(b.any(::existingChinese))return translatedEdition(current,alternative)
    // Only select a timed edition when the original text agrees.
    if(a.firstOrNull()?.ms==-1L && b.firstOrNull()?.ms?.let{it>=0}==true &&
        a.map{it.text}==b.map{it.text})return alternative
    return current
}

internal fun <T> translatedSide(files:Map<String,T>,file:String):T? {
    val suffixes=listOf(".zh.lrc",".zh-cn.lrc",".zh-hans.lrc",".chs.lrc",".cn.lrc",".translated.lrc",
        ".zh-hant.lrc",".zh-tw.lrc",".cht.lrc",".翻译.lrc",".译文.lrc",".zh.txt")
    return sideStems(file).firstNotNullOfOrNull{stem->suffixes.firstNotNullOfOrNull{files[stem+it]}}
}
