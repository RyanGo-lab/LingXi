package app.lingxi

import org.junit.Test
import org.junit.Assert.*
import java.nio.*
import java.security.MessageDigest
import kotlin.math.*

class PrecisionTest {
    // Fixed 24-bit PCM reference digests before lossless encoding (16600 samples/channel).
    // Signals include silence, sinusoids, correlated stereo and full-scale random transients.
    @Test fun flacVectors(){
        for(ch in 1..2){
            val src=ByteBuffer.wrap(javaClass.getResourceAsStream("/pcm$ch.bin")!!.use{it.readBytes()})
            val dst=ByteBuffer.allocate(16600*3*ch)
            val dec=Flac24(ch,if(ch==1)44100 else 96000)
            while(src.hasRemaining())dec.frame(src,dst)
            assertEquals(dst.capacity(),dst.position())
            val hash=MessageDigest.getInstance("SHA-256").digest(dst.array()).joinToString(""){"%02x".format(it)}
            assertEquals(if(ch==1)"f72184eb37c8403b846b54f7390281a04b292cbcdb70990245649c74931e747c"
                else "206320f5e4c492a3d7f0ee39be283dd88b2c2c66139db6b8e73dc35f30bc1d29",hash)
            src.rewind();dst.clear()
            src.put(17,(src.get(17).toInt() xor 1).toByte())
            assertTrue(runCatching{dec.frame(src,dst)}.isFailure)
            assertEquals(0,dst.position())
        }
    }
    @Test fun policy(){
        for(i in 0..127){
            fun bit(n:Int)=i and (1 shl n)!=0
            val expected=(bit(0)||bit(1))&&!bit(2)&&!bit(3)&&!bit(4)&&!bit(5)&&!bit(6)
            assertEquals(expected,OutputPolicy.useFloat(bit(0),bit(1),bit(2),if(bit(3))6 else 2,!bit(4),
                if(bit(5))Precision.SAFE else Precision.AUTO,bit(6)))
        }
    }
    @Test fun tpdf(){
        val noise=Quantizer()
        val buf=ByteBuffer.allocate(40000).order(ByteOrder.LITTLE_ENDIAN)
        repeat(10000){buf.putFloat(.25f)}
        buf.flip();noise.reduceInPlace(buf)
        assertEquals(20000,buf.remaining())
        val samples=List(10000){buf.short.toInt()}
        assertEquals(8192.0,samples.average(),.02)
        assertEquals(setOf(8191,8192,8193),samples.toSet())
        assertEquals(0,noise.encode(0f).toInt())
        assertEquals(0,noise.encode(Float.NaN).toInt())
    }
    @Test fun profileAndSides(){
        val eq=Eq(List(64){Band(3141.0,if(it==1)9.0 else 0.0,30.0,ShapeEQ.PK,2)})
        assertEquals(eq,Eq.decode(eq.encode()))
        assertEquals(0.0,eq.responseDb(3141.0,96000,1),.001)
        assertEquals(9.0,eq.responseDb(3141.0,96000,2),.001)
        assertTrue(eq.headroom(96000).preamp<=-10)
        val f=Filters(96000,2,eq,0.0)
        repeat(4096){assertEquals(.1f,f.linear(.1f,0),.00001f);assertEquals(0f,f.linear(0f,1),.00001f)}
    }
    @Test fun replayFallback(){
        assertEquals(-3.0,replayFor(2,-3.0,null,null),.0001)
        assertEquals(0.0,replayFor(1,8.0,null,1.0),.0001)
        assertEquals(0.0,replayFor(0,8.0,-1.0,1.0),.0001)
    }
    @Test fun professionalLayouts(){
        for(n in listOf(10,15,31)){
            val flat=Eq(isoBands(n))
            assertEquals(n,flat.bands.size)
            assertEquals(flat,Eq.decode(flat.encode()))
            assertTrue(flat.responsePlot(44100).all{abs(it)<1e-8})
        }
        val eq=Eq.auto("Filter 1: ON HPQ Fc 80 Hz Q 0.707")
        assertEquals(ShapeEQ.HP,eq.bands.single().shape)
        assertTrue(eq.responseDb(20.0,48000)<-20)
        assertTrue(eq.responseDb(2000.0,48000)>-.01)
    }
    @Test fun legacyPreset(){
        val eq=Eq.decode("-3.0,true,0;1000.0,2.0,1.0,PK")
        assertEquals(0,eq.bands.single().channel)
        assertEquals(-1.0,eq.responseDb(1000.0,48000,2),.00001)
    }
}
