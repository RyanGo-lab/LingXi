package app.lingxi

import kotlin.math.*
import org.junit.Test
import org.junit.Assert.*

class ComfortTest{
    @Test fun gatesRestsAndNeverBoosts(){
        val m=Comfort(48000,2)
        repeat(48000){i->
            val v=.025*sin(2*PI*440*i/48000)
            assertEquals(v,m.process(v,0,true),1e-10)
            m.process(v,1,true)
        }
        repeat(48000*4){i->
            val v=.86*sin(2*PI*1000*i/48000)
            val l=m.process(v,0,true)
            val r=m.process(-v,1,true)
            assertEquals(l,-r,1e-10)
            assertTrue(abs(l)<=abs(v))
        }
        assertTrue(m.db in -7.01..-6.7)
        repeat(48000*3){m.process(0.0,0,true);m.process(0.0,1,true)}
        assertTrue(m.db in -7.01..-6.7)
        repeat(48000*20){m.process(0.0,0,false);m.process(0.0,1,false)}
        assertEquals(0.0,m.db,.005)
    }
    @Test fun silenceAndCrest(){
        for(rate in listOf(8000,44100,48000,96000,192000)){
            val m=Comfort(rate,1)
            repeat(rate){m.process(if(it==30)1.0 else 0.0,0,true)}
            assertEquals(0.0,m.db,1e-9)
        }
    }
    @Test fun fadeCurveHasNoOvershoot(){
        assertEquals(0f,FadeWindow.incoming(-5,2000),0f)
        assertEquals(.5f,FadeWindow.incoming(1000,2000),.0001f)
        assertEquals(1f,FadeWindow.incoming(3000,2000),0f)
        assertTrue((0L..2000L).all{FadeWindow.incoming(it,2000)<=FadeWindow.incoming(it+1,2000)})
        assertFalse(FadeWindow.permitted(7000,2000,60000))
        assertFalse(FadeWindow.permitted(12000,2000,5000))
        assertFalse(FadeWindow.permitted(12000,50,60000))
        assertTrue(FadeWindow.permitted(12000,2000,60000))
    }
    @Test fun unknownHeadsetDoesNotPretendToMatch(){
        for(name in listOf("Galaxy Buds2","FreeBuds4","Huawei FreeBuds SE 2","HUAWEI Free Buds SE 2","AirPods3","TWS", "Soundcore Liberty 4")){
            val t=BluetoothProfiles.resolve(name,Radio.CLASSIC,BluetoothUse.AUTO)
            assertEquals(name,BluetoothUse.HEADSET,t.use)
            assertNull(HeadphoneEq.lookup("Huawei FreeBuds Pro 2\t-6\tPK,70,2,0.7".byteInputStream(),name))
        }
    }
    @Test fun meterDoesNotChangeSettingsAndOriginalStillBypasses(){
        assertEquals(1,defaultSound.replay)
        assertEquals(0,defaultSound.selectSound(Eq()).replay)
        val untouched=Eq()
        assertSame(untouched,ListeningRoute(OutputKind.BLUETOOTH).tailor(untouched))
    }
}
