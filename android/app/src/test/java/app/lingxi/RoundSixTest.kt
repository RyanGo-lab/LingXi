package app.lingxi

import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.Assert.*
import kotlin.math.*
import kotlin.random.Random

class RoundSixTest {
    @Test fun noAccidentalDouble(){
        val s=TouchSequence()
        assertFalse(s.pair(0,0f,0f,64f))
        assertTrue(s.pair(210,10f,2f,64f))
        assertFalse(s.pair(405,0f,0f,64f))
        assertFalse(s.pair(600,72f,0f,64f))
        assertFalse(s.pair(1100,72f,0f,64f))
        s.clear()
        assertFalse(s.pair(1200,72f,0f,64f))
    }
    @Test fun tapVersusHold(){
        val a=PetContact(10f)
        a.move(115L,8f);assertTrue(a.tap())
        a.move(240L,8f);assertTrue(a.dragging);assertFalse(a.tap())
        val b=PetContact(10f)
        b.move(60,30f);b.move(300,45f)
        assertTrue(b.cancelled);assertFalse(b.dragging)
    }
    @Test fun driftIndependentOfDisplayRate(){
        fun left(hz:Int):Float{
            val d=Drift()
            d.hold(100f,-60f)
            repeat(hz/2){val old=d.x;d.release(1f/hz);assertTrue(d.x in 0f..old)}
            return d.x
        }
        assertEquals(left(30),left(120),.001f)
        assertTrue(left(60)<10f)
    }
    @Test fun silentContactAndSecondTapHaveDifferentTrajectories(){
        for(k in listOf(3,4,5,7)){
            val s=Swim(k,Random(99))
            s.respond(-.9f,0f,false)
            repeat(29){s.step(1f/60,true,0f)}
            assertTrue(s.pressX<-.06f && s.wink>.9 && s.zoom>1.08f)
            val initial=s.pressX
            s.respond(.2f,0f,true)
            s.step(1f/60,true,0f)
            assertTrue(abs(initial-s.pressX)<.005f)
            var lift=0f;var kick=0f
            repeat(240){
                s.step(1f/60,true,0f)
                lift=min(lift,s.pressY)
                kick=max(kick,abs(s.stroke))
            }
            assertTrue(lift<-.1f && kick>.65f)
            assertEquals(1f,s.zoom,.0001f);assertEquals(0f,s.dy,0f)
        }
    }
    @Test fun searchHandlesNoisyFile(){
        val t=Track(location="music",file="01 - 室内乐团 - 云【Hi-Res】.flac",
            title="02. 室内乐团 - 云【Hi-Res】.flac",artist="室内乐团")
        assertEquals("云" to "室内乐团",t.searchName())
        assertTrue(SourceQuery(true,LyricQuery("A + B","C/D")).address().endsWith("title=A%20%2B%20B&artist=C%2FD"))
    }
    @Test fun titleFallbackAfterEmptyAndOtherSourceFailure()=runBlocking{
        val hits=collectLyrics("星の舟","合唱团/独奏",180000,false,true){step->
            if(!step.extra)throw java.net.UnknownHostException()
            if(step.query.artist.isEmpty())listOf(Hit("星の舟","合唱团/独奏","",180000,"[00:12]曲",true)) else emptyList()
        }
        assertEquals(1,hits.size)
    }
    @Test fun noRetryOnRateLimit()=runBlocking{
        var calls=0
        try{
            collectLyrics("北海","水",200000,true,true){if(it.extra){calls++;throw NetworkStatus(429)};emptyList()}
            fail()
        }catch(e:NetworkStatus){assertEquals(429,e.code)}
        assertEquals(1,calls)
    }
    @Test fun lateScanPreservesCurrentEdits(){
        val a=Track(location="music",file="a",title="original")
        val b=a.copy(locked=true,title="manual",offset=500,lyrics="saved",played=1,count=1,favorite=true)
        val read=a.copy(lyrics="tag",title="tag",duration=200000)
        assertEquals(b.copy(duration=200000),read.afterScan(a,b))
        assertNull(read.afterScan(a,b.copy(location="other")))
    }
    @Test fun sideFilesKeepVersionAndPreferExact(){
        val m=mapOf("晚风.lrc" to "plain","晚风【hi-res】.lrc" to "exact")
        assertEquals("exact",sideLyric(m,"晚风【Hi-Res】.flac"))
        assertEquals("plain",sideLyric(m,"03. 晚风【Hi-Res】.flac"))
        assertNull(sideLyric(m,"03. 晚风 (Live)【Hi-Res】.flac"))
    }
    @Test fun directoryBoundary(){
        assertTrue(containsDir("primary:Music","primary:Music/New"))
        assertFalse(containsDir("primary:Music","primary:Music2"))
        assertFalse(containsDir("primary:Music","USB:Music/New"))
    }
    @Test fun shelfFormatsAndLegacyPresets(){
        val eq=Eq.auto("Filter 1: ON LSC Fc 200 Hz Gain 6 dB Q 0.707\nFilter 2: ON HSC Fc 4000 Hz Gain -4 dB Q 0.707")
        assertEquals(eq,Eq.decode(eq.encode()))
        assertEquals(ShapeEQ.PK,Eq.decode("0.0,true,0;1000.0,2.0,1.0").bands.single().shape)
        assertEquals(6.0,eq.responseDb(0.0,48000),.001)
        assertEquals(-4.0,eq.responseDb(24000.0,48000),.001)
        assertEquals(Eq(),Eq.decode("0.0,true,0;1000.0,NaN,0.0"))
    }
    @Test fun measuredEqTracksCurve(){
        for(shape in ShapeEQ.entries)for(freq in listOf(200,2000,12000)){
            val eq=Eq(listOf(Band(2000.0,6.0,.707,shape)))
            val dsp=Filters(48000,2,eq,0.0)
            var out=0.0;var src=0.0
            for(i in 0 until 9600){
                val x=.02*sin(2*PI*i*freq/48000)
                val y=dsp.process(x.toFloat(),0).toDouble()
                assertEquals(0f,dsp.process(0f,1),0f)
                if(i>=4800){out+=y*y;src+=x*x}
            }
            assertEquals(eq.responseDb(freq.toDouble(),48000),10*log10(out/src),.01)
        }
    }
}
