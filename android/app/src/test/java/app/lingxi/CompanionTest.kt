package app.lingxi

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class CompanionTest{
    private val words="[00:10]甲\n[01:09]乙\n[02:13]丙\n[04:23]丁"
    private fun candidate(artist:String="阿肆",title:String="直到你降临")=
        extraLyric(title,artist,"",0.0,words)!!
    @Test fun sourceWithNoDurationChecksCueAgainstTrack(){
        val h=candidate()
        assertEquals(0L,h.duration)
        assertTrue(h.matchFor(h.song,h.artist,273000).safe)
        assertFalse(h.matchFor(h.song,h.artist,198000).safe)
        assertFalse(h.matchFor(h.song,h.artist,400000).safe)
        assertFalse(h.matchFor(h.song,h.artist,0).safe)
    }
    @Test fun rejectWrongVersionAndCover(){
        val list=ranked(listOf(candidate("其他"),candidate(title="直到你降临 (1.3倍速版)"),candidate()),
            "直到你降临","阿肆",273000)
        assertEquals(candidate(),list.first())
        assertFalse(candidate(title="直到你降临 (1.3倍速版)").matchFor("直到你降临","阿肆",273000).safe)
        assertFalse(candidate("其他").matchFor("直到你降临","阿肆",273000).safe)
    }
    @Test fun rejectEmptyAndErrorPages(){
        for(text in listOf("","[ti:空]","null","<!doctype html>","<html>error</html>"))
            assertNull(extraLyric("测试","","",0.0,text))
    }
    @Test fun fallbackAndLimitQueries()=runBlocking{
        val seen=mutableListOf<Boolean>()
        val hits=collectLyrics("直到你降临","阿肆",273000,false,true){
            seen+=it.extra
            if(it.extra)throw java.net.SocketTimeoutException()
            listOf(candidate().copy(source="LRCLIB",duration=273000))
        }
        assertEquals(listOf(true,false),seen)
        assertEquals(1,hits.size)
        assertTrue(lyricPlan("Test","Artist",false,false).none{it.extra})
    }
    @Test fun exactMatchShortCircuitsAndCancelStops()=runBlocking{
        var n=0
        collectLyrics("直到你降临","阿肆",273000,false,true){n++;listOf(candidate())}
        assertEquals(1,n)
        try{collectLyrics("歌曲","",260000,true,true){throw CancellationException()};fail()}
        catch(_:CancellationException){}
    }
    @Test fun partnerSlotsDoNotCollide(){
        assertEquals(listOf(0,1,2,3,4,5,6,7),listOf(true,false).flatMap{h->(0..2).map{petKind(it,h,false)}}+
            listOf(true,false).map{petKind(1,it,true)})
        assertEquals(5,petKind(2,false,true))
    }
    @Test fun immersionLocksOnlyPartner(){
        assertTrue(lockPartner(Scene.LIFE,true))
        assertFalse(lockPartner(Scene.LIFE,false))
        assertFalse(lockPartner(Scene.RECORD,true))
        assertFalse(lockPartner(Scene.WORDS,true))
        assertTrue(exitBand(10f,100f));assertTrue(exitBand(98f,100f))
        assertFalse(exitBand(50f,100f))
    }
    @Test fun slowEntryAndRest(){
        for(k in listOf(3,4,5,7)){
            val s=Swim(k,Random(17))
            repeat(30){s.step(1/60f,true,1f)}
            assertTrue(abs(s.dy)<.02f)
            var peak=0f
            repeat(4800){
                val y=s.dy
                s.step(1/60f,true,1f)
                peak=maxOf(peak,abs(s.dy))
                assertTrue(abs(y-s.dy)<.0055f && abs(s.dx)<.09f && abs(s.dy)<.14f)
            }
            assertTrue(peak>.02f)
            repeat(240){s.step(1/60f,true,0f)}
            assertTrue(abs(s.dy)<.001f)
            repeat(60){s.step(1/60f,false,1f)}
            assertEquals(0f,s.dx,.0001f)
        }
    }
    @Test fun boundedPulseAndWave(){
        assertEquals(0f,jacketPulse(0f,0f),0f)
        assertEquals(1f,jacketPulse(1f,1f),.0001f)
        assertEquals(0f,waveGain(-1f,124f,12f),0f)
        assertEquals(.9f,waveGain(62f,124f,12f),.0001f)
        assertEquals(1.8f,waveGain(140f,124f,12f),.0001f)
    }
}
