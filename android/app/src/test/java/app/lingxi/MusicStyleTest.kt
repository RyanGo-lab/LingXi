package app.lingxi

import kotlin.math.*
import java.nio.*
import org.junit.Test
import org.junit.Assert.*

class MusicStyleTest{
    @Test fun storedAndManual(){
        assertEquals("华语人声",defaultSound.musicStyle!!.title)
        assertEquals("动感 DJ",musicStyles[1].title)
        assertEquals(6,styleBank.size)
        for(s in musicStyles){
            val base=s.base()
            assertTrue(base.graphic())
            assertEquals(base,Eq.decode(base.encode()))
            assertFalse(base.compress)
            assertEquals(s.ambience,base.room,0.0)
            assertTrue(base.room in 0.0..0.04)
            assertEquals(0.0,base.pan,0.0)
            assertEquals(s.bass,base.bands[10].gain,0.0)
            assertEquals(s.treble,base.bands[11].gain,0.0)
        }
        val eq=Eq.decode("0.0,true,0,false,0.0,0.0,1.0;1000.0,1.0,0.7,PK,0")
        assertNull(eq.musicStyle)
        assertSame(eq,ListeningRoute(OutputKind.SPEAKER,Level.LOUD).tailor(eq))
    }
    @Test fun presetControlsMatchAudio(){
        assertEquals(6,musicStyles.map{it.base().bands.takeLast(2)}.distinct().size)
        assertTrue(musicStyles[1].base().bands[10].gain>defaultSound.bands[10].gain)
        assertEquals(0.0,musicStyles[1].base().room,0.0)
        assertEquals(0.0,musicStyles.last().base().room,0.0)
        for(s in musicStyles.dropLast(1)){
            val tone=s.base()
            val flat=tone.adjust(10,0.0).adjust(11,0.0)
            assertTrue(abs(tone.responseDb(31.0,48000)-flat.responseDb(31.0,48000))>.2)
            assertTrue(abs(tone.responseDb(16000.0,48000)-flat.responseDb(16000.0,48000))>.2)
        }
    }
    @Test fun toneAndRoutes(){
        val onEar=ListeningRoute(OutputKind.HEADPHONES)
        val phone=ListeningRoute(OutputKind.SPEAKER)
        val dj=musicStyles[1].base()
        assertTrue(onEar.tailor(dj).responseDb(62.0,48000)>onEar.tailor(dj).responseDb(500.0,48000)+4)
        assertTrue(phone.tailor(dj).responseDb(31.0,48000)< -14)
        assertTrue(phone.tailor(dj).responseDb(125.0,48000)>phone.tailor(dj).responseDb(500.0,48000)+3)
        assertTrue(onEar.tailor(defaultSound).responseDb(2000.0,48000)>onEar.tailor(defaultSound).responseDb(500.0,48000)+2)
        assertTrue(onEar.copy(level=Level.LOUD).tailor(dj).responseDb(62.0,48000)<onEar.tailor(dj).responseDb(62.0,48000))
        val neutral=musicStyles.last().base()
        assertSame(neutral,phone.tailor(neutral))
    }
    @Test fun deEssSelectivity(){
        fun measure(rate:Int,hz:Int):Double{
            val ess=Sibilance(rate)
            var ref=0.0;var out=0.0
            repeat(rate/4){i->
                val x=(.3*sin(2*PI*i*hz/rate)).toFloat()
                ess.process(x,-x,.3f)
                assertEquals(-ess.left,ess.right,1e-6f)
                if(i>rate/8){ref+=x*x;out+=ess.left*ess.left}
            }
            return 10*log10(out/ref)
        }
        for(rate in listOf(44100,48000,96000,192000)){
            assertEquals(0.0,measure(rate,1000),.02)
            assertTrue(measure(rate,6800) in -3.25..-2.9)
        }
    }
    @Test fun fullScaleStress(){
        for(rate in listOf(44100,48000,96000,192000)){
            val plan=ListeningPlan()
            val bank=FilterBank(rate,2)
            val stage=StereoStage(rate,2)
            val block=ByteBuffer.allocate(4096*8).order(ByteOrder.LITTLE_ENDIAN)
            for(style in musicStyles)for(kind in OutputKind.entries)for(level in Level.entries){
                val eq=plan.resolve(style.base(),ListeningRoute(kind,level))
                bank.configure(eq,0.0)
                block.clear()
                repeat(4096){i->
                    val x=if(i%500==0)1f else sin(2*PI*i*(if(style.id=="dj")90 else 2200)/rate).toFloat()
                    block.putFloat(bank.process(x,0));block.putFloat(bank.process(x,1))
                }
                block.flip();stage.render(block,eq)
                while(block.hasRemaining()){
                    val l=block.float;val r=block.float
                    assertEquals(l,r,.00001f)
                    assertTrue(l.isFinite() && abs(l)<=.9441f)
                }
            }
        }
    }
}