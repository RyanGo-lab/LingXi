package app.lingxi

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class FourthPass {
 @Test fun thresholdsRejectTapsAndDiagonals(){
    assertNull(flick(8f,-15f))
    assertNull(flick(60f,65f))
    assertEquals(Flick.LEFT,flick(-100f,30f))
    assertEquals(Flick.RIGHT,flick(80f,5f))
    assertEquals(Flick.UP,flick(10f,-66f))
    assertEquals(Flick.DOWN,flick(-8f,85f))
 }
 @Test fun swipingScenesDoesNotAddModes(){
    assertEquals(Scene.WORDS,Scene.LIFE.nextBy(Flick.LEFT))
    assertEquals(Scene.RECORD,Scene.WORDS.nextBy(Flick.LEFT))
    assertEquals(Scene.LIFE,Scene.RECORD.nextBy(Flick.LEFT))
    assertEquals(Scene.RECORD,Scene.LIFE.nextBy(Flick.RIGHT))
    for(s in Scene.entries)assertEquals(s,s.nextBy(Flick.UP))
 }
 @Test fun seekAndResume(){
    assertEquals(2000L,FOLLOW_DELAY)
    assertEquals(1200L,jumpTime(1700,500,8000))
    assertEquals(0L,jumpTime(300,500,8000))
    assertEquals(8000L,jumpTime(7990,-500,8000))
    assertEquals(1000L,jumpTime(1000,0,0))
 }
 @Test fun bilingualWordMarkersStayIntact(){
    val source=parseLrc("[00:01.0]<00:01.00>海<00:01.40>の音\n[00:03.0]Moon light")
    val second=parseLrc("[00:01.10]潮声\n[00:03.0]月光")
    val lines=joinChinese(source,second)
    assertEquals("海の音\n潮声",lines.first().text)
    assertEquals("Moon light\n月光",lines.last().text)
    assertEquals(source.first().words,lines.first().words)
    assertNull(translationLanguage(lines.first(),true))
 }
 @Test fun protectOriginalAndTranslation(){
    val original=parseLrc("[00:00]Light\n[00:00]微光\n[00:02]夜色渐深")
    assertEquals(original,joinChinese(original,parseLrc("[00:00]新译文\n[00:02]错误替换")))
    assertNull(languageOf("月光和海浪"))
    assertNull(languageOf("Lyrics: Ada"))
    assertNull(languageOf("123 …"))
 }
 @Test fun sideFileCannotDrift(){
    val original=parseLrc("[00:04.00]Blue")
    assertEquals(original,joinChinese(original,parseLrc("[00:04.40]蓝")))
    assertEquals(original,joinChinese(original,parseLrc("蓝\n海")))
    assertEquals("Blue\n蓝",joinChinese(original,parseLrc("蓝")).single().text)
 }
 @Test fun mixedJapaneseAndEnglish(){
    val list=parseLrc("海に\n星空\nWe are here\n夜の光")
    val jp=japaneseSong(list)
    assertTrue(jp)
    assertEquals(listOf("ja","ja","en","ja"),list.map{translationLanguage(it,jp)})
    assertEquals("ja",languageOf("ホーリーナイト"))
    assertEquals("en",languageOf("Wake up"))
 }
 @Test fun searchAliases(){
    val q=lyricQueries("星の舟 （Live）","歌手Ａ／歌手Ｂ")
    assertEquals("歌手Ａ／歌手Ｂ",q.first().artist)
    assertTrue(q.contains(LyricQuery("星の舟","歌手A")))
    assertTrue(q.contains(LyricQuery("星の舟")))
    assertTrue(q.last().free)
    assertTrue(q.size<=5)
    assertTrue(lyricQueries(" ","Test").isEmpty())
 }
 @Test fun widthAndKanaEquivalence(){
    assertEquals(normalizedSong("ﾎｼ １２"),normalizedSong("ほし12"))
    assertEquals(normalizedSong("STAR!"),normalizedSong("Star"))
 }
 @Test fun headphonesCanRoundTrip(){
    val eq=Eq(listOf(Band(777.0,2.1,.73),Band(1024.0,-5.2,2.0)),-1.2,false,2)
    assertEquals(eq,Eq.decode(eq.encode()))
    assertEquals(181,eq.responsePlot().size)
    assertTrue(eq.responsePlot().all{it.isFinite()})
 }
 @Test fun theoreticalPeakAndHeadroom(){
    val eq=Eq(listOf(Band(1000.0,6.0,2.0)),-3.0)
    assertEquals(3.0,eq.responseDb(1000.0,48000),.00001)
    assertEquals(-3.0,eq.responseDb(0.0,48000),.00001)
    assertEquals(-3.0,eq.responseDb(24000.0,48000),.00001)
 }
 @Test fun measuredAgainstDsp(){
    val eq=Eq(listOf(Band(120.0,2.0,.82),Band(2000.0,4.0,1.6)),-2.0,false)
    for(f in listOf(120.0,500.0,2000.0,6000.0)){
        val filters=Filters(48000,1,eq,0.0)
        var energy=0.0
        var reference=0.0
        repeat(24000){n->
            val v=.08*sin(2*PI*f*n/48000)
            val filtered=filters.process(v.toFloat(),0)
            if(n>=12000){energy+=filtered*filtered;reference+=v*v}
        }
        assertEquals(eq.responseDb(f,48000),10*log10(energy/reference),.012)
    }
 }
}