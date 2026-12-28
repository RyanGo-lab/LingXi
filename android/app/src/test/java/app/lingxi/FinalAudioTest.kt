package app.lingxi

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class FinalAudioTest {
    private fun buffer(n:Int)=ByteBuffer.allocate(n).order(ByteOrder.nativeOrder())

    @Test fun quietBlocksAreBitIdenticalBeforeAndAfterPeaks(){
        val slow=PeakGuard(48000,2)
        val fast=PeakGuard(48000,2)
        val rnd=java.util.Random(130)
        for(i in 0..160){
            val frames=listOf(1,5,12,97,511,2048)[i%6]
            val a=buffer(frames*16)
            val peak=if(i%33==15)1.6 else .22
            repeat(frames*2){a.putDouble(peak*(2*rnd.nextDouble()-1))}
            a.flip()
            val b=buffer(a.capacity()).put(a.array())
            b.flip()
            assertEquals(slow.apply(a,true),fast.apply(b,true,peak),0.0)
            assertArrayEquals(a.array(),b.array())
        }
    }
    private fun convert(rate:Int,freq:Int,block:Int):DoubleArray{
        val unit=SpeakerRate(rate,1,true)
        val dst=DoubleArray(4800)
        var count=0
        fun take(b:ByteBuffer){while(b.hasRemaining())dst[count++]=b.double}
        val n=rate/10
        for(i in 0 until n step block){
            val size=min(block,n-i)
            val data=buffer(size*8)
            repeat(size){data.putDouble(.8*sin(2*PI*freq*(it+i)/rate))}
            data.flip();take(unit.run(data))
        }
        take(unit.run(null,true))
        assertEquals(0,unit.run(null,true).remaining())
        assertEquals(4800,count)
        unit.clear()
        assertEquals(0L,unit.delayUs)
        return dst
    }
    @Test fun noSampleLossOrBlockBoundaryArtifacts(){
        for(rate in listOf(44100,88200,96000,176400,192000)){
            val one=convert(rate,1000,25000)
            assertArrayEquals(one,convert(rate,1000,73),0.0)
            for(k in 130..4669)assertEquals(.8*sin(2*PI*1000*k/48000),one[k],.00001)
        }
    }
    @Test fun highBandAndFoldback(){
        for(rate in listOf(44100,88200,96000,176400,192000)){
            fun amplitude(hz:Int):Double{
                val x=convert(rate,hz,509)
                return sqrt((240 until 4560).sumOf{x[it]*x[it]}*2/4320)
            }
            assertEquals(.8,amplitude(20000),.001)
            if(rate>48000)assertTrue(amplitude(25000)<.00008)
        }
    }
    @Test fun nameVariantsAreConservative(){
        val file=File("src/main/res/raw/headphone_eq.tsv")
        val index=HeadphoneEq.Companion.Index(file.inputStream())
        fun lookup(name:String)=index.find(name){file.inputStream()}?.model
        assertEquals("Sony WF-1000XM4",lookup("LE_WF-1000XM4"))
        assertEquals("Samsung Galaxy Buds2 Pro",lookup("Galaxy Buds2 Pro (A25C)"))
        assertEquals("Edifier NeoBuds Pro 2",lookup("漫步者 NeoBuds Pro 2"))
        assertEquals("Sony WF-1000XM4",lookup("索尼 ＷＦ－１０００ＸＭ４"))
        for(x in listOf("FreeBuds SE 2","WF-1000XM4 Plus","Galaxy Buds2 Pro (Other)","Galaxy Buds2 Pro XL"))
            assertNull(lookup(x))
        assertNull(HeadphoneEq.lookup("Sony WH-555\t-2\tPK,120,1,0.7\nSony WH555\t-3\tPK,120,2,0.7".byteInputStream(),"WH-555"))
    }
    @Test fun transportRules(){
        for(x in listOf("小米蓝牙音箱","JBL Charge 5"))assertEquals(BluetoothUse.SPEAKER,BluetoothProfiles.detect(x,Radio.CLASSIC))
        for(x in listOf("漫步者 NeoBuds Pro 2","LE_WH-1000XM4","OPPO Enco X2"))
            assertEquals(BluetoothUse.HEADSET,BluetoothProfiles.detect(x,Radio.CLASSIC))
        assertEquals(BluetoothUse.CAR,BluetoothProfiles.detect("比亚迪车机",Radio.CLASSIC))
        assertTrue(BluetoothProfiles.convertTo48(96000,intArrayOf(48000),48000,false))
        assertFalse(BluetoothProfiles.convertTo48(44100,intArrayOf(48000),48000,true))
        assertFalse(BluetoothProfiles.convertTo48(96000,intArrayOf(44100,48000),48000,true))
        assertFalse(BluetoothProfiles.convertTo48(96000,intArrayOf(48000),44100,false))
        assertFalse(BluetoothProfiles.convertTo48(96000,intArrayOf(),48000,false))
    }
    @Test fun auPcmAndFloatAreBounded(){
        fun au(bytes:Int,code:Int)=ByteBuffer.allocate(24).apply{
            putInt(0x2e736e64);putInt(24);putInt(bytes);putInt(code);putInt(48000);putInt(1)
        }.array()
        val h=AiffPcm.read(au(8,6).inputStream())
        assertTrue(h.floating)
        val b=ByteBuffer.allocate(8).putFloat(Float.NaN).putFloat(-.375f).array()
        h.native(b,b.size)
        val data=ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0f,data.float,0f);assertEquals(-.375f,data.float,0f)
        assertEquals(24,AiffPcm.read(au(9,4).inputStream()).bits)
        for(x in listOf(au(7,6),au(0,3),au(-1,5),au(6,18)))assertTrue(runCatching{AiffPcm.read(x.inputStream())}.isFailure)
    }
    @Test fun extraFlacDepthsAndFrameBounds(){
        for(bits in listOf(12,20)){
            // Constant mono frame, 16 samples at -0.5 FS, with CRC-8 and CRC-16.
            fun crc(a:ByteArray,width:Int,poly:Int):Int{
                var r=0
                for(b in a){
                    r=r xor ((b.toInt() and 255) shl (width-8))
                    repeat(8){r=(r shl 1) xor (if(r and (1 shl (width-1))!=0)poly else 0)}
                    r=r and ((1 shl width)-1)
                }
                return r
            }
            val h=byteArrayOf(-1,-8,0x60,if(bits==12)4 else 10,0,15)
            val frame=h+crc(h,8,7).toByte()+byteArrayOf(0,0xc0.toByte())+ByteArray(if(bits==12)1 else 2)
            val check=crc(frame,16,0x8005)
            val all=frame+byteArrayOf((check shr 8).toByte(),check.toByte())
            val out=buffer(48)
            assertEquals(16,Flac24(1,44100,bits,16).frame(ByteBuffer.wrap(all),out))
            for(i in 0..15)assertEquals(0xc0,out.get(i*3+2).toInt() and 255)
            assertTrue(runCatching{Flac24(1,44100,bits,15).frame(ByteBuffer.wrap(all),out.clear() as ByteBuffer)}.isFailure)
        }
    }
}
