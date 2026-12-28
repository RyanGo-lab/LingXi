package app.lingxi

import java.text.Normalizer
import java.util.Locale
import kotlin.math.*

enum class Flick { LEFT, RIGHT, UP, DOWN }
fun flick(x:Float,y:Float,threshold:Float=42f):Flick?{
    if(max(abs(x),abs(y))<threshold)return null
    if(abs(x)>1.28f*abs(y))return if(x<0)Flick.LEFT else Flick.RIGHT
    if(abs(y)>1.28f*abs(x))return if(y<0)Flick.UP else Flick.DOWN
    return null
}
fun Scene.nextBy(direction:Flick)=when(direction){
    Flick.LEFT->Scene.entries[(ordinal+1)%3]
    Flick.RIGHT->Scene.entries[(ordinal+2)%3]
    else->this
}
const val FOLLOW_DELAY=2000L
fun jumpTime(ms:Long,offset:Int,duration:Long)=
    (ms-offset).coerceIn(0,if(duration>0)duration else Long.MAX_VALUE)

private fun Char.kana()=this in '\u3041'..'\u3096' || this in '\u30a1'..'\u30fa' || this in '\uff66'..'\uff9d'
private fun Char.han()=this in '\u3400'..'\u9fff'
private val credits=Regex("""(?i)^(?:作[词詞曲]|歌[词詞]|編曲|编曲|翻译|演唱|歌手|制作|专辑|lyrics?|music|written|vocal|composer|arrang(?:er|ed))\s*[:：]|https?://""")
fun languageOf(text:String,japanese:Boolean=false):String?{
    val s=text.substringBefore('\n').trim()
    if(s.isEmpty() || credits.containsMatchIn(s))return null
    if(s.any{it.kana()})return "ja"
    if(s.any{it in '가'..'힣'})return "ko"
    if(s.any{it.han()})return if(japanese)"ja" else null
    if(s.count{it.lowercaseChar() in 'a'..'z'}>=1)return "en"
    return null
}
fun japaneseSong(lines:List<Line>):Boolean{
    val first=lines.map{it.text.substringBefore('\n')}
    val count=first.count{it.any{c->c.kana()}}
    return count>0 && count*3>=first.count{it.any{c->c.han()||c.kana()}}
}
fun existingChinese(line:Line)=line.text.substringAfter('\n',"").lineSequence().any{s->s.any{it.han()} && s.none{it.kana()}}
fun translationLanguage(line:Line,isJapanese:Boolean):String?{
    if(existingChinese(line))return null
    return languageOf(line.text,isJapanese)
}
fun joinChinese(source:List<Line>,chinese:List<Line>):List<Line>{
    if(source.isEmpty() || chinese.isEmpty())return source
    val timed=source.first().ms>=0 && chinese.first().ms>=0
    if(!timed && source.size!=chinese.size)return source
    val jp=japaneseSong(source)
    val used=mutableSetOf<Int>()
    return source.mapIndexed{i,l->
        if(translationLanguage(l,jp)==null)return@mapIndexed l
        val j=if(timed){
            val pos=lyricIndex(chinese,l.ms)
            listOf(pos,pos+1).filter{it in chinese.indices && it !in used}.minByOrNull{abs(chinese[it].ms-l.ms)}?:return@mapIndexed l
        }else i
        val translated=chinese[j].text.substringBefore('\n').trim()
        if(timed && abs(chinese[j].ms-l.ms)>330 || translated.isBlank() || translated in l.text.lines() ||
            translated.none{it.han()} || translated.any{it.kana()})l
        else{used+=j;l.copy(text=l.text+"\n"+translated)}
    }
}
data class LyricQuery(val song:String,val artist:String="",val free:Boolean=false)
fun lyricQueries(title:String,artist:String):List<LyricQuery>{
    fun normalize(s:String)=Normalizer.normalize(s,Normalizer.Form.NFKC).replace(Regex("""\s+""")," ").trim()
    val song=normalize(title)
    val who=normalize(artist)
    if(song.isBlank())return emptyList()
    val solo=who.split(Regex("""(?i)\s*(?:[/、,;&×]|feat\.?|ft\.)\s*""")).first().trim()
    val plain=song.replace(Regex("""\s*[\(【\[].*?[\)】\]]""")," ").replace(Regex("""(?i)\s+[-–—]\s+(?:live|tv|remix|instrumental|off vocal|feat\.).*$"""),"").trim().ifBlank{song}
    return listOf(LyricQuery(title.trim(),artist.trim()),LyricQuery(song,solo),LyricQuery(plain,solo),
        LyricQuery(plain),LyricQuery(plain,"",true)).distinct()
}
fun normalizedSong(s:String)=Normalizer.normalize(s,Normalizer.Form.NFKC).lowercase(Locale.ROOT)
    .map{if(it in 'ァ'..'ヶ')it-96 else it}.filter{it.isLetterOrDigit()}.joinToString("")
fun parseSide(text:String)=parseLrc(text.removePrefix("\uFEFF"))
