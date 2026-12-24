package app.lingxi

import org.junit.Test
import org.junit.Assert.*


class ThirdPass {
 @Test fun threeViewsAndLegacy(){
    assertEquals(3,Scene.entries.size)
    assertEquals(Scene.RECORD,Scene.restore(null,1))
    assertEquals(Scene.RECORD,Scene.restore(null,2))
    assertEquals(Scene.LIFE,Scene.restore("obsolete",3))
    Scene.entries.forEach{assertEquals(it,Scene.restore(it.name,0))}
 }
 @Test fun restoreInstanceBetweenNeighbours(){
    val ids=listOf("song/1","song/3","other/1")
    assertEquals(1,insertionIndex(ids,"song/3","song/1",12))
    assertEquals(2,insertionIndex(ids,"gone","song/3",0))
    assertEquals(0,insertionIndex(emptyList(),null,null,55))
    assertEquals(3,insertionIndex(ids,null,null,5))
 }
 @Test fun waveformLimits(){
    assertNull(seekTarget(0f,0,10))
    assertNull(seekTarget(100f,2,-1))
    assertEquals(0L,seekTarget(-1f,30,900))
    assertEquals(900L,seekTarget(32f,30,900))
    assertEquals(210L,seekTarget(7f,30,900))
 }
 @Test fun bilingualWordTiming(){
    val line=parseLrc("[offset:+90]\n[00:01.0]<00:01.00>潮<00:01.400>汐<00:02.000>\n[00:01.000]tide").single()
    assertEquals("潮汐\ntide",line.text)
    assertEquals(910L,line.ms)
    assertEquals(Syllable(910,1310,0,1),line.words[0])
    assertEquals(Syllable(1310,1910,1,2),line.words[1])
 }
 @Test fun chorusKeepsRelativeTiming(){
    val lines=parseLrc("[00:03.000][00:12.5]<00:03.000>星<00:03.250>河")
    assertEquals(12750L,lines[1].words.last().start)
    assertEquals(-1,lyricIndex(lines,2999))
    assertEquals(0,lyricIndex(lines,3000))
    assertEquals(1,lyricIndex(lines,12500))
 }
 @Test fun numericWordMarks(){
    val lines=parseLrc("[1240,700](1240,305,0)聆(1545,395,0)汐")
    assertEquals("逐字同步",lines.kind())
    assertEquals("聆汐",lines.single().text)
    assertEquals(1940L,lines.single().words.last().end)
 }
 @Test fun plainNoPretendClock(){
    val lines=parseLrc("[ti:标题]\n一行\n两行")
    assertEquals("纯文本",lines.kind())
    assertEquals(-1,lyricIndex(lines,5000))
    assertEquals("逐行同步",parseLrc("[00:01]一行").kind())
    assertEquals("未读到歌词",parseLrc("[ti:标题]\n[00:01]").kind())
 }
 @Test fun corruptOrUnknownContainerIsNotMissing(){
    assertTrue(Embedded().read("fLaC".byteInputStream()).incomplete)
    assertFalse(Embedded().read("RIFF0000WAVE".byteInputStream()).recognized)
 }
 @Test fun versionsAndDuplicates(){
    val near=Hit("海","涛","",193100,"近",false)
    val sync=near.copy(words="同步",synced=true)
    val live=sync.copy(song="海 Live",duration=291000,words="现场")
    val results=ranked(listOf(live,near,near,sync,near.copy(words=" ")),"海","涛",193000)
    assertEquals(listOf(sync,near,live),results)
 }
 @Test fun demonstrationTrack(){
    val x=requireNotNull(javaClass.getResourceAsStream("/tide-demo.flac")).use{Embedded().read(it)}
    assertTrue(x.recognized && !x.incomplete)
    assertTrue(x.art!!.size>10000)
    assertEquals(48000,x.rate)
    assertEquals(16,x.bits)
    val lines=parseLrc(x.lyrics)
    assertEquals(10,lines.size)
    assertEquals(60,lines.sumOf{it.words.size})
    assertTrue(lines.flatMap{it.words}.zipWithNext().all{it.first.end<=it.second.start})
    assertEquals(9,lyricIndex(lines,40000))
 }
}