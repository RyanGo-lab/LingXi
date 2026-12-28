package app.lingxi

import org.junit.Assert.*
import org.junit.Test
import java.nio.*
import kotlin.math.*

class CabinetTest{
    private val box=ListeningRoute(OutputKind.BLUETOOTH,cabinet=Cabinet.AURA4)
    @Test fun modelOnly(){
        for(name in listOf("HK Aura Studio 4","Harman/Kardon Aura Studio 4","HK AURA STUDIO4"))
            assertEquals(Cabinet.AURA4,cabinetFor(name))
        for(name in listOf("HK Aura Studio 3","HK Aura Studio 40","FreeBuds SE 2","Aura",""))
            assertEquals(Cabinet.NONE,cabinetFor(name))
        assertEquals(Cabinet.BLUETOOTH,cabinetFor("Bluetooth",true))
        val hp=HeadphoneEq("dummy",listOf(Band(230.0,8.0)),-5.0)
        assertEquals(box.tailor(defaultSound),box.copy(correction=hp).tailor(defaultSound))
        assertFalse(box.headphoneCandidate)
    }
    @Test fun noChatter(){
        assertEquals(Level.LOUD,listeningLevel(.81f))
        assertEquals(Level.LOUD,listeningLevel(.77f,Level.LOUD))
        assertEquals(Level.NORMAL,listeningLevel(.73f,Level.LOUD))
        assertEquals(Level.SOFT,listeningLevel(.35f,Level.SOFT))
        assertEquals(Level.NORMAL,listeningLevel(.39f,Level.SOFT))
    }
    @Test fun fineAdjustmentSurvives(){
        for(s in musicStyles){
            val initial=s.base()
            val edited=initial.adjust(1,3.75).copy(room=.19,width=1.23,replay=2).forEditor()
            val saved=Eq.decode(edited.encode())
            assertEquals(edited,saved)
            assertNull(saved.stockStyle)
            assertEquals(s,saved.musicStyle)
            assertEquals(s,initial.selectSound(saved).stockStyle)
            assertEquals(2,initial.selectSound(saved).replay)
            assertNull(edited.copy(bands=isoBands(31)).forEditor().musicStyle)
            assertEquals(Eq(),Eq().selectSound(saved))
        }
    }
    @Test fun slidersRemainAdditive(){
        for(s in musicStyles)for(level in Level.entries)for(route in listOf(box,ListeningRoute(OutputKind.SPEAKER),ListeningRoute(OutputKind.HEADPHONES))){
            val r=route.copy(level=level)
            val a=s.base()
            val out=r.tailor(a)
            for(i in a.bands.indices){
                val edit=r.tailor(a.adjust(i,a.bands[i].gain+.7))
                assertEquals(.7,edit.bands[i].gain-out.bands[i].gain,1e-8)
            }
            assertEquals(.1,r.tailor(a.copy(width=a.width+.1)).width-out.width,1e-8)
        }
    }
    @Test fun renderedHeadroom(){
        val hp=HeadphoneEq("test",listOf(Band(1040.0,10.0,20.0)),-3.0)
        val r=ListeningRoute(OutputKind.HEADPHONES,correction=hp)
        val e=r.withHeadroom(defaultSound,48000)
        assertEquals(defaultSound.bands,e.bands)
        assertTrue(r.tailor(e).responseDb(1040.0,48000)<=-.99)
        assertEquals(e.preamp,r.withHeadroom(e,48000).preamp,.0001)
        assertSame(Eq().musicStyle,e.copy(style="").musicStyle)
    }
    @Test fun sustainedBassNotKick(){
        fun level(r:ListeningRoute,amp:Double,ms:Int,hz:Double):Double{
            val c=AdaptiveBands(48000)
            c.configure("pop",r)
            var power=0.0
            repeat(48*ms){i->
                val x=(amp*sin(2*PI*hz*i/48000)).toFloat()
                c.process(x,x)
                if(i>24*ms)power+=c.left*c.left
                assertEquals(c.left,c.right,1e-6f)
            }
            return 10*log10(power)
        }
        fun diff(r:ListeningRoute,a:Double,ms:Int,hz:Double=75.0)=
            level(r,a,ms,hz)-level(r.copy(cabinet=Cabinet.NONE),a,ms,hz)
        val loud=box.copy(level=Level.LOUD)
        val sustained=diff(loud,.84,600)
        val kick=diff(loud,.84,20)
        println("additional bass dB, sustained=$sustained kick=$kick")
        assertTrue(sustained in -2.0..-.35)
        assertEquals(0.0,kick,.05)
        assertEquals(0.0,diff(loud,.075,600),.001)
        assertEquals(0.0,diff(loud,.84,600,1200.0),.001)
        assertEquals(0.0,diff(box.copy(level=Level.SOFT),.84,600),.001)
    }
    @Test fun manualBoostProtection(){
        val cfg=Eq(listOf(Band(400.0,5.0)))
        fun run(e:Eq):Float{
            val buf=ByteBuffer.allocate(4096).order(ByteOrder.nativeOrder())
            repeat(512){buf.putFloat(.987f);buf.putFloat(-.4935f)}
            buf.flip()
            StereoStage(48000,2).render(buf,e)
            assertEquals(-.5f,buf.getFloat(4)/buf.getFloat(0),1e-5f)
            return buf.getFloat(0)
        }
        assertTrue(run(cfg)<=.891f)
        assertEquals(.987f,run(cfg.copy(limit=false)),0f)
        assertEquals(.987f,run(Eq()),0f)
    }
    @Test fun lowBitsSurviveFilterInput(){
        val f=Filters(48000,1,Eq(),0.0)
        val x=1073741825/2147483648.0
        assertEquals(.5f,x.toFloat(),0f)
        assertEquals(x,f.linear(x,0),0.0)
    }
}
