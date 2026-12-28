package app.lingxi

import org.junit.Test
import org.junit.Assert.*
import java.nio.*
import kotlin.math.*

class UniversalAudioTest{
    private fun identify(name:String)=BluetoothProfiles.detect(name,Radio.CLASSIC)
    @Test fun conservativeDetection(){
        for(n in listOf("HK Aura Studio 4","天猫精灵方糖2","JBL CHARGE 5","Marshall Emberton II","小米蓝牙音箱","Bose SoundLink Mini II","SRS-XB33"))
            assertEquals(n,BluetoothUse.SPEAKER,identify(n))
        for(n in listOf("HUAWEI FreeBuds SE 2","Galaxy Buds 2 Pro","AirPods Pro","WH-1000XM5","蓝牙耳机"))
            assertEquals(n,BluetoothUse.HEADSET,identify(n))
        for(n in listOf("Car Audio","BMW 6614","BT_CAR","我的车载音响"))
            assertEquals(n,BluetoothUse.CAR,identify(n))
        for(n in listOf("JBL","Sony","耳机与音箱","Go 2","BT","Unknown",""))
            assertEquals(n,BluetoothUse.GENERAL,identify(n))
        assertEquals(BluetoothUse.AUTO,BluetoothProfiles.choice("future"))
    }
    @Test fun deviceTypeWinsAndUserCanOverride(){
        assertEquals(BluetoothUse.SPEAKER,BluetoothProfiles.detect("Buds",Radio.LE_SPEAKER))
        assertEquals(BluetoothUse.HEADSET,BluetoothProfiles.detect("Speaker",Radio.LE_HEADSET))
        assertEquals(BluetoothUse.GENERAL,BluetoothProfiles.detect("Buds",Radio.BROADCAST))
        val overridden=BluetoothProfiles.resolve("HK Aura Studio 4",Radio.CLASSIC,BluetoothUse.HEADSET)
        assertEquals(Cabinet.NONE,overridden.cabinet)
        assertTrue(overridden.allowMatch)
        assertEquals(Cabinet.AURA4,BluetoothProfiles.resolve("HK Aura Studio 4",Radio.CLASSIC,BluetoothUse.AUTO).cabinet)
    }
    private fun route(use:BluetoothUse):ListeningRoute{
        val p=BluetoothProfiles.resolve("test",Radio.CLASSIC,use)
        return ListeningRoute(OutputKind.BLUETOOTH,Level.LOUD,cabinet=p.cabinet,bluetooth=p)
    }
    @Test fun noSpeakerOrCarReceivesAutoEq(){
        val match=HeadphoneEq("dummy",listOf(Band(500.0,5.0)),-5.0)
        for(use in listOf(BluetoothUse.SPEAKER,BluetoothUse.CAR,BluetoothUse.GENERAL)){
            val r=route(use)
            assertFalse(r.headphoneCandidate)
            assertEquals(r.tailor(defaultSound),r.copy(correction=match).tailor(defaultSound))
        }
        for(use in listOf(BluetoothUse.AUTO,BluetoothUse.HEADSET))
            assertTrue(route(use).headphoneCandidate)
    }
    @Test fun safeBypassAndIndependentSliders(){
        val pure=styleBank.getValue("instrument").base()
        val manual=Eq(isoBands(22))
        val dj=styleBank.getValue("dj").base()
        for(use in BluetoothUse.entries){
            val r=route(use)
            assertSame(manual,r.tailor(manual))
            assertSame(pure,r.tailor(pure))
            assertEquals(.5,r.tailor(dj.adjust(1,3.0)).bands[1].gain-r.tailor(dj).bands[1].gain,1e-7)
        }
    }
    @Test fun bassResponseDependsOnRole(){
        fun power(use:BluetoothUse):Double{
            val dsp=AdaptiveBands(48000)
            dsp.configure("pop",route(use))
            var sum=0.0
            repeat(24000){i->
                val x=(.83*sin(2*PI*75*i/48000)).toFloat()
                dsp.process(x,x)
                if(i>=12000)sum+=dsp.left*dsp.left
            }
            return sum
        }
        val results=listOf(BluetoothUse.HEADSET,BluetoothUse.GENERAL,BluetoothUse.SPEAKER,BluetoothUse.CAR).map{power(it)}
        assertTrue(results.zipWithNext().all{(a,b)->a>b && b>0.0})
    }
    @Test fun allFlatLayouts(){
        for(n in 5..32){
            val eq=Eq(isoBands(n))
            assertEquals(n,eq.bands.size)
            assertEquals(eq,Eq.decode(eq.encode()))
            assertTrue(eq.bands.zipWithNext().all{(a,b)->a.hz<b.hz})
            assertTrue(eq.responsePlot(44100).all{abs(it)<1e-9})
        }
    }
    private fun be(v:Int)=ByteBuffer.allocate(4).putInt(v).array()
    private fun le(v:Int)=be(v).reversedArray()
    private fun atom(name:String,data:ByteArray)=be(data.size+8)+name.toByteArray()+data
    @Test fun mp3TagReachesGainControl(){
        val pair=byteArrayOf(0)+"replaygain_track_gain".toByteArray()+byteArrayOf(0)+"-4.5dB".toByteArray()
        val frame="TXXX".toByteArray()+be(pair.size)+byteArrayOf(0,0)+pair
        val bytes="ID3".toByteArray()+byteArrayOf(3,0,0)+be(frame.size)+frame
        assertEquals(-4.5f,replayLevels(Embedded().read(bytes.inputStream()).tags).track!!,.00001f)
    }
    @Test fun mp4AlbumPeak(){
        fun tag(name:String,value:String)=atom("----",atom("name",be(0)+name.toByteArray())+atom("data",be(1)+be(0)+value.toByteArray()))
        val tags=tag("replaygain_album_gain","+8 dB")+tag("replaygain_album_peak","0.8")
        val file=atom("ftyp",be(0))+atom("moov",atom("meta",be(0)+atom("ilst",tags)))
        val gain=replayLevels(Embedded().read(file.inputStream()).tags)
        assertEquals(1.9382f,gain.album!!,.0001f)
        assertNull(gain.track)
    }
    @Test fun oggOpusFixedPoint(){
        val tag="R128_TRACK_GAIN=-512".toByteArray()
        val packet="OpusTags".toByteArray()+le(0)+le(1)+le(tag.size)+tag
        val bytes="OggS".toByteArray()+ByteArray(22)+byteArrayOf(1,packet.size.toByte())+packet
        assertEquals(-2.0f,replayLevels(Embedded().read(bytes.inputStream()).tags).track!!,0f)
    }
    @Test fun oldSongsOnlyReadWhenRequired(){
        assertFalse(needsReplayRead("a.MP3",0,null,null))
        assertTrue(needsReplayRead("a.MP3",1,null,null))
        assertFalse(needsReplayRead("a.opus",1,-1f,null))
        assertTrue(needsReplayRead("a.m4a",2,-1f,null))
        assertFalse(needsReplayRead("a.ogg",2,null,-3f))
        assertFalse(needsReplayRead("a.wav",1,null,null))
    }
    @Test fun malformedTagsNeverBoost(){
        val x=replayLevels(mapOf("R128_TRACK_GAIN" to "32768","REPLAYGAIN_ALBUM_GAIN" to "NaN","REPLAYGAIN_TRACK_PEAK" to "-0.2"))
        assertEquals(ReplayLevels(null,null,null),x)
    }
}
