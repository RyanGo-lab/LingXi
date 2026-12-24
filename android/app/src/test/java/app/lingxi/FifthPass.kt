package app.lingxi

import org.junit.Test
import org.junit.Assert.*

class FifthPass {
    @Test fun hundredthSongAfterAnotherPage(){
        val rows=List(420){"song/$it"}
        val mark=PageMark(103,37,rows[103])
        assertEquals(103,mark.locate(rows))
        assertEquals(96,mark.locate(rows.drop(7)))
        assertEquals(37,mark.offset)
        val moved=listOf(rows[103])+rows.filterNot{it==rows[103]}
        assertEquals(103,mark.locate(moved))
        assertEquals(29,mark.locate(rows.take(30)))
        assertEquals(0,mark.locate(emptyList()))
    }
    @Test fun pagesAreIndependent(){
        val memory=PageMemory()
        val names=listOf("home","queue","list:全部","list:收藏","list:歌单1","list:歌单2","studio","list:缺封面")
        names.forEachIndexed{i,k->memory.marks[k]=PageMark(101+i,i,"$i")}
        names.reversed().forEach{k->assertEquals(101+names.indexOf(k),memory.marks[k]?.index)}
        val keys=occurrenceKeys(listOf("a","a","b","a"))
        assertEquals(4,keys.toSet().size)
        assertEquals(1,PageMark(0,0,"a#1").locate(keys))
    }
    @Test fun originalNameRetained(){
        val file="房东的猫 《云烟成雨》 【Hi-res】 .mp3"
        val t=Track(location="mock",file=file,title="云烟成雨 【】",artist="房东的猫")
        assertEquals("云烟成雨" to "房东的猫",identify(file))
        assertEquals(identify(file),t.searchName())
        assertEquals("MP3 · Hi-Res 标注",t.badge())
        assertEquals(file,t.file)
        assertEquals("Hi-Res  ·  FLAC",t.copy(file="云烟成雨.flac",bits="24",sampleRate="96000").badge())
    }
    @Test fun tagsAndVersions(){
        for(tag in listOf("【HIRES】","【Hi-Res】","（HI RES）","[Hi_Res]","【】","【Hi-Res 24bit 96kHz】")){
            assertEquals("晨光",cleanTitle("晨光 "+tag))
        }
        assertEquals("晨光 (Live)",cleanTitle("晨光 (Live) 【HIRES】"))
        assertEquals("Breathe",cleanTitle("Breathe"))
    }
    @Test fun durationAndArtistMatter(){
        val a=Hit("晴天","周杰伦","",269000,"a",true)
        val wrong=a.copy(artist="翻唱者",words="b")
        val long=a.copy(duration=309000,words="c")
        val live=a.copy(song="晴天 (Live)",words="d")
        assertEquals(a,ranked(listOf(wrong,long,live,a),"晴天","周杰伦",269200).first())
        assertFalse(live.matchFor("晴天","周杰伦",269200).safe)
        assertFalse(wrong.matchFor("晴天","周杰伦",269200).safe)
        assertFalse(long.matchFor("晴天","周杰伦",269200).safe)
        assertTrue(a.matchFor("晴天高清版","周杰伦",269200).safe)
    }
    @Test fun strongestRecordingFirst(){
        val exact=Match("稻香","周杰倫","", "",220100,"")
        val different=exact.copy(length=256000)
        assertEquals(exact,candidates(listOf(different,exact),"稻香","周杰伦",220000).first())
        assertFalse(exact.matchFor("稻香","",0).safe)
        assertTrue(exact.matchFor("稻香","Jay Chou",220000).safe)
    }
    @Test fun correctedAndMissingCharacters(){
        assertTrue(fit("云烟成","房东的猫",205000,"云烟成雨","房东的猫",205500).safe)
        assertTrue(fit("云烟成语","房东的猫",205000,"云烟成雨","房东的猫",205500).safe)
        assertFalse(fit("云烟成雨","其他",205000,"云烟成雨","房东的猫",205500).safe)
        assertFalse(fit("云烟成雨","房东的猫",205000,"云烟成雨 (伴奏)","房东的猫",205500).safe)
    }
    @Test fun undoPreservesListeningChanges(){
        val t=Track(location="local",file="a.mp3",title="Title")
        val updated=t.copy(lyrics="text",title="Better",artist="Performer",cover="art",locked=true)
        val other=t.copy(played=33,favorite=true,offset=1000)
        val change=diff(t,updated)
        val modified=other.applyChanges(change)!!
        assertEquals("text",modified.lyrics)
        assertEquals(other,modified.applyChanges(change,true))
        assertNull(modified.copy(lyrics="manual").applyChanges(change,true))
        assertNull(t.copy(cover="manual").applyChanges(change))
    }
    @Test fun interpolationAtSegmentBoundaries(){
        val marks=listOf(1000L,null,4000L,null,null,10000L)
        assertEquals(listOf(1000L,2500L,4000L,6000L,8000L,10000L),fillMarks(marks))
        val lines=parseLrc("晨\n光\n沾\n满\n海\n面")
        val text=stampLines(lines,marks)!!
        assertEquals(lines.map{it.text},parseLrc(text).map{it.text})
        assertEquals(fillMarks(marks),parseLrc(text).map{it.ms})
    }
    @Test fun incompleteOrReversed(){
        assertNull(fillMarks(listOf(null,200L)))
        assertNull(fillMarks(listOf(300L,300L)))
        assertNull(fillMarks(listOf(300L,null,301L)))
        assertNull(fillMarks(listOf(400L,300L)))
        assertEquals(listOf(500L),fillMarks(listOf(500L)))
    }
    @Test fun sweepBackAndForth(){
        val l=Line(1000,"风吹海面")
        assertEquals(0f,sweep(l,800,5000,4))
        assertEquals(2f,sweep(l,3000,5000,4))
        assertEquals(4f,sweep(l,5100,5000,4))
        assertEquals(1f,sweep(l,2000,5000,4))
        assertEquals(0f,sweep(Line(-1,"plain"),800,5000,5))
    }
    @Test fun heldWordsAndBreathingGap(){
        val l=parseLrc("[1000,5000](1000,2000,0)风(4000,2000,0)来").single()
        assertEquals(.5f,sweep(l,2000,6000,2))
        assertEquals(1f,sweep(l,3200,6000,2))
        assertEquals(1.5f,sweep(l,5000,6000,2))
        assertEquals(2f,sweep(l,6000,6000,2))
    }
}