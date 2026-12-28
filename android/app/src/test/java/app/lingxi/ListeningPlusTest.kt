package app.lingxi

import org.junit.Test
import org.junit.Assert.*
import kotlin.math.*
import java.io.File
import java.nio.*

class ListeningPlusTest {
    private fun buffer(n:Int)=ByteBuffer.allocate(n*4).order(ByteOrder.LITTLE_ENDIAN)
    private fun convert(rate:Int,hz:Int,chunk:Int):FloatArray{
        val converter=SpeakerRate(rate,1)
        val result=buffer(5200)
        var frame=0
        while(frame<rate/10){
            val n=min(chunk,rate/10-frame)
            val x=buffer(n)
            repeat(n){x.putFloat(sin(2*PI*hz*frame++/rate).toFloat())}
            x.flip()
            result.put(converter.run(x))
        }
        result.put(converter.run(null,true))
        result.flip()
        assertEquals(4800,result.remaining()/4)
        return FloatArray(4800){result.float}
    }
    @Test fun resamplingIsStableAcrossDecoderChunks(){
        for(rate in listOf(44100,88200,96000,176400,192000)){
            val tone=convert(rate,1000,37)
            assertArrayEquals(tone,convert(rate,1000,2048),0f)
            val error=(100..4699).maxOf{abs(tone[it]-sin(2*PI*it/48))}
            assertTrue("rate=$rate error=$error",error<.0002)
            if(rate>=88200){
                val high=convert(rate,30000,113)
                assertTrue("alias at $rate",(100..4699).maxOf{abs(high[it])}<.0001)
            }
        }
    }
    @Test fun antiPhaseBassIsNarrowedButCentreIsUnaffected(){
        fun measure(hz:Int,sign:Float):Double{
            val a=AdaptiveBands(48000)
            a.configure("pop",ListeningRoute(OutputKind.SPEAKER))
            var total=0.0
            repeat(12000){
                val x=.03f*sin(2*PI*hz*it/48000).toFloat()
                a.process(x,sign*x)
                if(it>6000)total+=a.left*a.left
            }
            return total
        }
        assertTrue(measure(65,-1f)<.4*measure(65,1f))
        assertEquals(measure(1800,1f),measure(1800,-1f),.04)
    }
    @Test fun bassProtectionOnlyWhenNeeded(){
        fun gain(level:Level,amplitude:Float,hz:Int):Double{
            val a=AdaptiveBands(48000)
            a.configure("dj",ListeningRoute(OutputKind.SPEAKER,level))
            var input=0.0;var output=0.0
            repeat(12000){
                val x=amplitude*sin(2*PI*hz*it/48000).toFloat()
                a.process(x,x)
                if(it>6000){input+=x*x;output+=a.left*a.left}
            }
            return sqrt(output/input)
        }
        assertEquals(1.0,gain(Level.LOUD,.03f,70),.001)
        assertTrue(gain(Level.LOUD,.9f,70)<gain(Level.SOFT,.9f,70)-.1)
        assertTrue(gain(Level.LOUD,.9f,1800)>gain(Level.LOUD,.9f,70))
    }
    @Test fun reconstructedPeaksAreDetected(){
        val b=buffer(8192)
        // Four samples per period, worst peak halfway between neighbouring samples.
        repeat(4096){val x=if(it%4<2).82f else -.82f;b.putFloat(x);b.putFloat(-x*.25f)}
        b.flip()
        assertTrue(PeakGuard(48000,2).apply(b)>.15f)
        for(i in 0 until 4096){
            val x=b.getFloat(i*8)
            assertEquals(-x*.25f,b.getFloat(i*8+4),1e-6f)
            assertTrue(abs(x)*sqrt(2f)<.98f)
        }
    }
    @Test fun exactHeadphoneModelOrNothing(){
        val file=File("src/main/res/raw/headphone_eq.tsv")
        fun lookup(name:String)=HeadphoneEq.lookup(file.inputStream(),name)
        val match=lookup("WH-1000XM4")!!
        assertEquals("Sony WH-1000XM4",match.model)
        assertNull(lookup("WH-1000XM"))
        assertNull(lookup("WH-1000XM4+"))
        assertNull(lookup("unknown headset"))
        assertNotNull(lookup("Galaxy Buds2 Pro"))
        val route=ListeningRoute(OutputKind.BLUETOOTH,Level.NORMAL,match)
        val tuned=route.tailor(defaultSound)
        assertTrue(tuned.bands.size>defaultSound.bands.size && tuned.preamp<defaultSound.preamp)
        val manual=defaultSound.copy(style="")
        assertSame(manual,route.tailor(manual))
        assertEquals(ListeningRoute(OutputKind.SPEAKER).tailor(defaultSound),route.copy(kind=OutputKind.SPEAKER).tailor(defaultSound))
    }
    @Test fun allFiltersValid(){
        val file=File("src/main/res/raw/headphone_eq.tsv")
        var count=0
        file.forEachLine{line->
            val entry=HeadphoneEq.lookup((line+"\n").byteInputStream(),line.substringBefore('\t'))
            if(entry!=null){
                count++
                assertTrue(entry.trim.isFinite() && entry.trim<=0)
                assertTrue(entry.filters.all{it.gain in -5.0..4.0 && it.q>0 && it.hz>0})
            }
        }
        assertTrue(count>5800)
    }
    @Test fun stereoRateTailAndSeek(){
        for(rate in listOf(44100,96000,192000)){
            val converter=SpeakerRate(rate,2)
            val n=rate/100
            val x=buffer(n*2)
            repeat(n){x.putFloat(if(it==n-1).8f else 0f);x.putFloat(0f)}
            x.flip()
            val size=converter.run(x).remaining()
            val tail=converter.run(null,true)
            assertEquals(480*8,size+tail.remaining())
            var peak=0f
            while(tail.hasRemaining()){
                peak=max(peak,abs(tail.float))
                assertEquals(0f,tail.float,0f)
            }
            assertTrue(peak>.01f)
            converter.clear()
            val silence=converter.run(buffer(n*2))
            while(silence.hasRemaining())assertEquals(0f,silence.float,0f)
        }
    }
    @Test fun stableAtRouteAndPresetChanges(){
        val stage=StereoStage(48000,2)
        val bank=FilterBank(48000,2)
        val buffer=buffer(2048)
        val random=java.util.Random(12345)
        repeat(300){n->
            val route=ListeningRoute(OutputKind.entries[n%5],Level.entries[n%3])
            val setting=route.tailor(musicStyles[n%6].base())
            bank.configure(setting,0.0)
            buffer.clear()
            repeat(1024){repeat(2){channel->buffer.putFloat(bank.process(random.nextFloat()*2-1,channel))}}
            buffer.flip()
            stage.render(buffer,setting,route)
            while(buffer.hasRemaining())assertTrue(abs(buffer.float)<=.8901f)
        }
    }
}
