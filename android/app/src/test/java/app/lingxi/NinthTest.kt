package app.lingxi

import org.junit.Assert.*
import org.junit.Test
import java.nio.*
import kotlin.math.*

class NinthTest{
    @Test fun oldAndNewProfiles(){
        val e=Eq.decode("-3.0,true,1,false;120.0,1.0,0.7,LSC")
        assertEquals(1.0,e.width,0.0)
        assertEquals(0.0,e.room,0.0)
        assertEquals(1,e.replay)
        val preset=profiles[1].setting().withTone().copy(room=.25,pan=-.3,width=1.4)
        assertEquals(preset,Eq.decode(preset.encode()))
        assertEquals(Eq(),Eq.decode(preset.copy(room=Double.NaN).encode()))
        assertEquals(Eq(),Eq.decode(preset.copy(pan=2.0).encode()))
    }
    private fun block(n:Int=9600,l:Float=.5f,r:Float=-.25f):ByteBuffer{
        val b=ByteBuffer.allocateDirect(n*8).order(ByteOrder.nativeOrder())
        repeat(n){b.putFloat(l);b.putFloat(r)}
        b.flip()
        return b
    }
    @Test fun dryAndPan(){
        val fx=StereoStage(48000,2)
        val b=block()
        fx.render(b,Eq())
        assertEquals(0,b.position())
        assertEquals(.5f,b.getFloat(0),0f)
        assertEquals(-.25f,b.getFloat(4),0f)
        fx.render(b,Eq(pan=-1.0))
        assertEquals(.5f,b.getFloat(b.limit()-8),.001f)
        assertEquals(0f,b.getFloat(b.limit()-4),.001f)
    }
    @Test fun monoAndWidth(){
        val b=block()
        StereoStage(48000,2).render(b,Eq(width=0.0))
        assertEquals(.125f,b.getFloat(b.limit()-8),.001f)
        assertEquals(.125f,b.getFloat(b.limit()-4),.001f)
        val mono=block(1024,.5f,.5f)
        StereoStage(48000,1).render(mono,Eq(width=1.6,pan=-1.0))
        assertEquals(.5f,mono.getFloat(mono.limit()-4),0f)
    }
    @Test fun wetImpulseAndDecay(){
        val fx=StereoStage(48000,2)
        val b=block(96000,0f,0f)
        b.putFloat(0,.96f)
        fx.render(b,Eq(room=1.0,width=1.2))
        fun peak(a:Int,z:Int)=(a until z).maxOf{abs(b.getFloat(it*4))}
        assertEquals(0f,peak(2,2200),0f)
        assertTrue(peak(2200,7000)>.03f)
        assertTrue(peak(180000,192000)<.001f)
        assertTrue(peak(0,192000)<=1f)
    }
    private fun tone(hz:Int)=Analyzer().analyze(FloatArray(2048){i->(.35*sin(2*PI*i*hz/48000)).toFloat()},48000,100)
    @Test fun bandsAndPause(){
        for((hz,band) in listOf(125 to 2,1000 to 5,8000 to 8)){
            val m=SoundMeter()
            val s=tone(hz)
            repeat(25){m.step(s,.03f)}
            assertEquals(band,m.bands.indices.maxBy{m.bands[it]})
            val phase=m.phase
            repeat(50){m.step(s,.03f)}
            assertEquals(phase,m.phase,.001f)
            repeat(75){m.step(null,.03f)}
            assertEquals(0f,m.level,0f)
            assertTrue(m.bands.all{it==0f})
            assertEquals(0f,m.impact,0f)
        }
    }
    @Test fun hundredTrackChanges(){
        val m=SoundMeter()
        val s=tone(250)
        repeat(100){
            m.step(s.copy(ms=it.toLong()),.03f)
            assertTrue(m.level>0f)
            m.clear()
            assertTrue(m.bands.all{v->v==0f})
            assertEquals(0f,m.phase,0f)
        }
    }
}