package app.lingxi

private val junk=Regex("""(?i)【[^】\n]*(?:hi[\s-]*res|录音棚|無損|无损|杜比|4k|1080p|高音质|超清|高解析|试听|bilibili|环绕声|黑胶|母带)[^】\n]*(?:】|$)|(?:在)?百万(?:级|豪装)?录音棚(?:带来今天最后一首歌曲|大声听|试听)?|(?:Hi-?res)?版本！《[^》]+》主题曲！?$""")
private val contextWords=Regex("""(?i)主题曲|主題曲|原声|插曲|黑神话|专属曲|第[一二三四五六七八九十0-9]+幕|战斗|很美|总决|片头|片尾|出场|开场|游戏|电影|动画|动漫|第.+季|谢谢|大声听|录音棚|翻唱自|推荐|演绎|试听|[！!？?｜|：:]|(?:^|[^a-z])(?:OP|ED|BGM|OST)\s*\d*(?![a-z])""")
private val versionWords=Regex("""(?i)(?:\b(?:live|remix|instrumental|cover|demo|acoustic|karaoke)\b|现场|翻唱|混音|合唱|伴奏|钢琴版|纯音乐|女声版|男声版|加速版|慢速版|粤语版|DJ版|重制版)""")
private val credit=Regex("""(?i)^(?:演唱|原唱|歌手名|演奏|by\s+|歌手(?=[:：]))\s*[:：]?\s*""")
private fun performerPart(text:String):String{
    val part=text.trim(' ','-','—','–','_','｜','|','·').replace(credit,"").trim()
    return part.takeIf{it.length in 1..72 && !contextWords.containsMatchIn(it) && !descriptiveArtist(it) &&
        !versionWords.containsMatchIn(it) && it.none{c->c in "[]()【】《》（）"} && it.any(Char::isLetter)}.orEmpty()
}

internal fun videoName(text:String):Pair<String,String>?{
    val quoted=Regex("《([^《》]+)》").findAll(text).toList()
    if(quoted.isEmpty())return null
    val first=quoted.first()
    val mark=if(quoted.size>1 && first.range.first==0 && text.substring(first.range.last+1,quoted.last().range.first).let{it.isBlank() || contextWords.containsMatchIn(it)})quoted.last() else first
    val prefix=text.take(mark.range.first)
    val suffix=text.drop(mark.range.last+1)
    val name=mark.groupValues[1].trim()
    if(prefix.isNotBlank() && (prefix.trim().endsWith("游戏") || prefix.trim().endsWith("电影")) &&
        prefix.trim().first().code<128)return null
    if(prefix.isBlank() && name.any{it in '一'..'鿿'}){
        val creditLine=suffix.trim().split(Regex("""\s+-\s+"""),limit=2)
        if(creditLine.size==2 && creditLine[0].firstOrNull()?.isLetter()==true && creditLine[0].first().code<128 &&
            performerPart(creditLine[1]).isNotBlank())return creditLine[0] to performerPart(creditLine[1])
    }
    val theme=Regex("""(?i)^\s*(?:[-—:：]\s*)?(?:片头曲|片尾曲|主题曲|OP|ED|OST|BGM)\s*(?:\d+)?\s*[-—:：]?\s*(.+)$""").find(suffix)
    if(prefix.isBlank() && suffix.trim().matches(Regex("""(?i)(?:OP|ED|主题曲|片头曲|片尾曲)\s*\d*""")))return text to ""
    if(prefix.isBlank() && theme!=null){
        val body=theme.groupValues[1].substringBefore("——").substringBefore('【').trim()
        if(body.isNotBlank() && body.any(Char::isLetter)){
            val parts=body.split(Regex("""\s+[-–—]\s+"""),limit=2)
            return parts.first() to performerPart(parts.getOrNull(1).orEmpty())
        }
    }
    if(prefix.isBlank() && suffix.trim().matches(Regex("""(?i).+\b(?:theme|ost|soundtrack)""")))
        return suffix.trim() to ""
    val explicit=Regex("""^\s*[—–-]+\s*([^《【]+)《""").find(suffix)?.groupValues?.get(1).orEmpty()
    if(performerPart(explicit).isNotBlank() && prefix.endsWith("听"))return name to performerPart(explicit)
    val who=performerPart(prefix.substringAfterLast('】').replace(Regex("""(?i)^.*(?:主题曲|片头曲|片尾曲|(?<![a-z])(?:OP|ED)(?![a-z]))\s*\d*\s*[-—:：]?\s*"""),""))
    val bracket=Regex("""【([^【】]+)】""").findAll(prefix).lastOrNull()?.groupValues?.get(1).orEmpty()
    val credited=when{
        '｜' in bracket || '|' in bracket->performerPart(bracket.substringAfterLast('｜').substringAfterLast('|'))
        bracket.startsWith("演唱") || bracket.startsWith("原唱")->performerPart(bracket)
        else->""
    }
    val right=if(prefix.isBlank() || prefix.endsWith("】") || suffix.startsWith("——") || suffix.trimStart().startsWith("-"))
        performerPart(suffix.substringAfterLast("——").substringBefore('【')) else ""
    if(prefix.isBlank() && suffix.contains("——") && right.isNotEmpty()){
        val song=suffix.substringBefore("——").trim()
        if(song.isNotBlank() && !contextWords.containsMatchIn(song))return song to right
    }
    val variant=Regex("""[\[【(（][^】\])）]{1,45}[\]】)）]""").findAll(suffix)
        .map{it.value}.firstOrNull{versionWords.containsMatchIn(it)}
        ?:versionWords.find(suffix.substringBefore('《'))?.value?.let{"($it)"}.orEmpty()
    if(prefix.isBlank() && suffix.trim().matches(Regex("""[A-Za-z][a-zA-Z0-9 '’.,-]{9,}""")) &&
        name.any{it in '一'..'鿿'} && suffix.trim().count{it==' '}>=3)return suffix.trim() to ""
    return (name+" "+variant).trim() to who.ifBlank{right}.ifBlank{credited}
}
internal fun trimVideoTags(value:String)=value.replace(junk," ")
    .replace('「','《').replace('」','》').replace('『','《').replace('』','》')
    .replace(Regex("(?i)《(?:杜比全景声|高音质|Hi-?Res|无损音质)》$"),"").trim()

internal fun Track.folderAlbum():Boolean = !locked && album.isNotBlank() &&
    album.trim().equals(folder.trimEnd('/').substringAfterLast('/').substringAfterLast(':').trim(),true)

internal fun usableAlbum(value:String):Boolean=value.isNotBlank() &&
    !Regex("""(?i)^(?:<unknown>|unknown(?: album)?|未知专辑|无专辑|音乐|music|download|downloads|bilibili|audio|歌曲|我的音乐)(?:[ ._-]*\d+)*$""").matches(value.trim())

internal fun Track.localIdentity(tags:Map<String,String>,correct:Boolean):Track {
    if(locked)return this
    val (name,who)=identify(file)
    val lyricHeader=Regex("""(?im)^\s*\[(ti|ar|al):\s*([^\]\r\n]{1,180})]""")
        .findAll(lyrics.take(4096)).associate{it.groupValues[1].lowercase() to it.groupValues[2].trim()}
    val titleHint=tags["TITLE"].orEmpty().takeUnless{placeholderTitle(it)}.orEmpty()
    val fromLyric=lyricHeader["ti"].orEmpty()
    val trustLyric=fromLyric.isNotBlank() && (placeholderTitle(title) && placeholderTitle(name) ||
        likeness(fromLyric,title)==1.0 || likeness(fromLyric,name)==1.0)
    val singer=tags["ARTIST"].orEmpty().takeUnless{descriptiveArtist(it)}.orEmpty()
    val derived=placeholderTitle(title) || title==file || title==file.substringBeforeLast('.') ||
        trimVideoTags(title).contains('《') || title==cleanTitle(file.substringBeforeLast('.'))
    val priorLabel='《' in file && who.isNotBlank() &&
        normalizedSong(trackStem(title)) in setOf(normalizedSong(name+who),normalizedSong(who+name))
    val oldSplit=tags["ARTIST"].isNullOrBlank() && tags["TITLE"].isNullOrBlank() &&
        ('「' in file || '『' in file) && (artist.contains('「') || artist.contains('『') || title.contains('「') || title.contains('『'))
    val newName=when{
        correct && oldSplit->name
        !correct->title
        priorLabel->name
        derived && trustLyric && placeholderTitle(name)->fromLyric
        derived->titleHint.takeIf{it.isNotBlank() && '《' !in trimVideoTags(it) && it!=file.substringBeforeLast('.')}?:name
        trimVideoTags(title)!=title->trackStem(title)
        else->title
    }
    val by=if(newName.contains("《"))"" else who.takeIf{likeness(newName,name)>=.9}.orEmpty()
    val lyricArtist=lyricHeader["ar"].orEmpty().takeIf{trustLyric && !descriptiveArtist(it)}.orEmpty()
    return copy(title=newName.ifBlank{title},
        artist=if(correct && oldSplit)who else if(correct && (artist.isBlank() || descriptiveArtist(artist) || artist=="未知"))singer.ifBlank{by}.ifBlank{lyricArtist}.ifBlank{artist} else artist,
        album=if(usableAlbum(album))album else tags["ALBUM"]?.takeIf(::usableAlbum)?:lyricHeader["al"]?.takeIf{trustLyric && usableAlbum(it)}?:album,
        year=year.ifBlank{(tags["DATE"]?:tags["YEAR"]).orEmpty().take(4).takeIf{it.toIntOrNull() in 1000..2999}.orEmpty()},
        number=number.ifBlank{tags["TRACKNUMBER"].orEmpty()},author=author.ifBlank{tags["COMPOSER"].orEmpty()})
}
