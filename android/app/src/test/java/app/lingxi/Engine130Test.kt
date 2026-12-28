package app.lingxi

import org.junit.Test
import org.junit.Assert.*
import java.nio.*
import kotlin.math.*

class Engine130Test {
    @Test fun referenceStereo(){
        for(rate in listOf(44100,48000,96000,192000)){
            val m=IntegratedLevel(rate,2)
            repeat(rate*2){i->
                val v=.1*sin(i*2*PI*1000/rate)
                m.sample(v,0);m.sample(v,1)
            }
            val result=requireNotNull(m.finish())
            assertEquals(-20.0,result.lufs,.10)
            assertEquals(3.0,result.db,.00001)
        }
    }
    @Test fun gatesAndPeakMargin(){
        val m=IntegratedLevel(48000,1)
        repeat(48000){m.sample(0.0,0)}
        assertNull(m.finish())
        repeat(48000*4){m.sample(.5*sin(2*PI*1000*it/48000),0)}
        val v=m.finish()!!
        assertEquals(-9.03,v.lufs,.27)
        assertTrue(v.db in -7.3..-6.5)
        assertEquals(-1.0,Measured(-25.0,1.0).db,.00001)
        assertTrue(runCatching{m.sample(Double.NaN,0)}.isFailure)
    }
    @Test fun accurateToOutputBoundary(){
        val bank=FilterBank(48000,2)
        bank.configure(Eq(),0.0)
        val signal=.5+1.0/2147483648
        val buf=ByteBuffer.allocate(32).order(ByteOrder.nativeOrder())
        repeat(4){buf.putDouble(bank.precise(if(it%2==0)signal else -signal,it%2))}
        buf.flip()
        StereoStage(48000,2).render(buf,Eq(),wide=true)
        assertEquals(signal,buf.getDouble(0),0.0)
        Quantizer().output(buf,true)
        assertEquals(16,buf.remaining())
        assertEquals(.5f,buf.float,0f)
        assertEquals(-.5f,buf.float,0f)
    }
    @Test fun wideResample(){
        val src=SpeakerRate(96000,2,true)
        val data=ByteBuffer.allocate(9600*16).order(ByteOrder.nativeOrder())
        repeat(9600){data.putDouble(.25);data.putDouble(-.20)}
        data.flip()
        val got=src.run(data)
        val n=got.remaining()/16
        assertEquals(.25,got.getDouble(3200),1e-10)
        assertEquals(-.20,got.getDouble(3208),1e-10)
        assertEquals(4800,n+src.run(null,true).remaining()/16)
    }
    @Test fun channelGuard(){
        val p=StereoSafety(48000)
        repeat(48000){p.width(.4,.03,1.12)}
        assertEquals(1.12,p.width(.4,.03,1.12),.001)
        repeat(48000){p.width(.01,.5,1.12)}
        assertEquals(1.0,p.width(.01,.5,1.12),.001)
    }
    @Test fun bufferHysteresis(){
        val b=BufferBudget(false)
        assertFalse(b.allow(14000000,10,1f))
        assertFalse(b.allow(9000000,20,1f))
        b.starved(100)
        assertTrue(b.allow(9000000,200,1f))
        assertFalse(b.allow(14000000,60200,1f))
        assertFalse(BufferBudget(true).allow(8000000,1,1f))
    }
    @Test fun aiffWithPaddingAndSoundOffset(){
        fun int(i:Int)=ByteBuffer.allocate(4).putInt(i).array()
        fun box(name:String,b:ByteArray)=name.toByteArray()+int(b.size)+b+ByteArray(b.size%2)
        val comm=ByteBuffer.allocate(18).putShort(2).putInt(2).putShort(24).putShort(0x400e)
            .putInt(48000 shl 16).putInt(0).array()
        val raw=box("FORM","AIFF".toByteArray()+box("NAME",byteArrayOf(1))+box("COMM",comm)+
            box("SSND",int(2)+int(0)+byteArrayOf(9,9)+ByteArray(12){it.toByte()}))
        val h=AiffPcm.read(raw.inputStream())
        assertEquals(48000,h.hz);assertEquals(12L,h.bytes)
        val pcm=raw.copyOfRange(h.start.toInt(),raw.size)
        h.native(pcm,pcm.size)
        assertArrayEquals(byteArrayOf(2,1,0,5,4,3,8,7,6,11,10,9),pcm)
        assertTrue(runCatching{AiffPcm.read(raw.take(25).toByteArray().inputStream())}.isFailure)
    }
}
