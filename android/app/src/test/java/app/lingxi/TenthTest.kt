package app.lingxi

import org.junit.Assert.*
import org.junit.Test
import java.nio.*
import kotlin.math.*

class TenthTest{
    private fun pcm(vararg values:Float)=ByteBuffer.allocateDirect(values.size*4).order(ByteOrder.nativeOrder()).apply{
        values.forEach{putFloat(it)};flip()
    }
    @Test fun neutralIsTransparent(){
        val config=profiles.first().setting().withTone()
        for(rate in listOf(44100,48000,96000,192000)){
            val bank=FilterBank(rate,2)
            bank.configure(config,0.0)
            val values=FloatArray(4096){i->if(i==0)1f else if(i==1)1f/8388608 else sin(i*.029).toFloat()}
            val data=pcm(*FloatArray(values.size){bank.process(values[it],it%2)})
            StereoStage(rate,2).render(data,config)
            values.forEachIndexed{i,x->assertEquals(x.toRawBits(),data.getFloat(i*4).toRawBits())}
        }
    }
    @Test fun linkedPeaksAndRecovery(){
        val stage=StereoStage(48000,2)
        val sample=pcm(2f,-.5f,.5f,-.125f)
        stage.render(sample,Eq())
        assertEquals(.9999f,sample.getFloat(0),.00001f)
        assertEquals(-.25f,sample.getFloat(4)/sample.getFloat(0),.00001f)
        assertTrue(sample.getFloat(8) in 0.249f..0.251f)
        val decay=pcm(*FloatArray(96000){.5f})
        stage.render(decay,Eq())
        assertEquals(.5f,decay.getFloat(decay.limit()-4),.0002f)
    }
    @Test fun attenuationPrecedesCeiling(){
        val config=Eq(preamp=6.020599913,pan=.75)
        val bank=FilterBank(48000,2)
        bank.configure(config,0.0)
        val data=pcm(*FloatArray(96000){bank.process(if(it%2==0).9f else 0f,it%2)})
        assertEquals(1.8f,data.getFloat(0),.00001f)
        StereoStage(48000,2).render(data,config)
        assertEquals(.45f,data.getFloat(data.limit()-8),.001f)
    }
    @Test fun rampSpansShortBuffers(){
        val f=FilterBank(48000,2)
        f.configure(Eq(),0.0)
        var prev=.5f
        repeat(32){
            f.configure(Eq(preamp=-6.020599913),0.0)
            repeat(24){
                val v=f.process(.5f,0)
                assertEquals(v,f.process(.5f,1),0f)
                assertTrue(abs(v-prev)<.0005f)
                prev=v
            }
        }
        assertEquals(.25f,prev,.00001f)
    }
    @Test fun stereoEditsKeepFilterTail(){
        val eq=Eq(listOf(Band(120.0,5.0)))
        val a=FilterBank(48000,1);val b=FilterBank(48000,1)
        a.configure(eq,0.0);b.configure(eq,0.0)
        repeat(2048){i->
            if(i%32==0)a.configure(eq.copy(room=i/2048.0),0.0)
            val x=sin(i*.017).toFloat()
            assertEquals(b.process(x,0),a.process(x,0),0f)
        }
    }
    @Test fun invalidInputDoesNotPoisonFilter(){
        val f=FilterBank(48000,1)
        f.configure(Eq(listOf(Band(500.0,3.0))),0.0)
        assertEquals(0f,f.process(Float.NaN,0),0f)
        assertTrue(f.process(.1f,0).isFinite())
    }
    @Test fun consistentAtHighRefresh(){
        for(hz in listOf(60,90,120)){
            val clock=MotionClock()
            clock.refresh(hz.toFloat())
            val frames=(0 until hz*10).filter{clock.ready(1000000000L+(it*1e9/hz).toLong() + if(it%3==1)300000L else 0L)}
            val stride=if(hz==120)2 else 1
            assertEquals(hz*10/stride,frames.size)
            assertTrue(frames.zipWithNext().all{(a,b)->b-a==stride})
        }
    }
    @Test fun surfaceSizeAndFold(){
        assertEquals(1f,layerScale(904,2316),0f)
        assertEquals(1f,layerScale(1080,2140),0f)
        val inner=layerScale(1812,2176)
        assertEquals(inner,layerScale(2176,1812),0f)
        assertEquals(1f,inner,0f)
        assertTrue(layerScale(3200,2560).let{it<1f && it*it*3200*2560<=4200001})
        assertEquals(1f,layerScale(0,0),0f)
        assertEquals(1f,layerScale(720,1600,true),0f)
        val low=layerScale(1440,3200,true)
        assertTrue(low>0f && low*low*1440*3200<=1_600_001f)
        assertEquals(low,layerScale(3200,1440,true),0f)
        assertTrue(layerScale(500,5000)*5000<=4096f)
    }
    @Test fun pressureIsStaged(){
        val state=FrameLoad()
        state.sample(22)
        assertTrue(state.pressure)
        assertFalse(state.emergency)
        repeat(2){state.sample(40)}
        assertFalse(state.emergency)
        state.sample(40)
        assertTrue(state.emergency)
        repeat(2){state.sample(1)}
        assertTrue(state.emergency)
        state.sample(0)
        assertFalse(state.pressure)
        assertFalse(state.emergency)
        for(hz in listOf(60f,90f,120f)){
            val timer=MotionClock()
            timer.refresh(hz,true)
            assertEquals(33333333L,timer.period)
        }
    }

    @Test fun transparentCellsAndEdgePadding(){
        val img=IntArray(96*96)
        assertEquals(0,meshIndices(img,96,96).size)
        img[0]=0x01000000
        assertEquals(4*6,meshIndices(img,96,96).size)
        img[49*96+49]=-1
        assertEquals((4+9)*6,meshIndices(img,96,96).size)
        img.fill(-1)
        val all=meshIndices(img,96,96)
        assertEquals(96*96*6,all.size)
        assertEquals(97*97-1,all.max().toInt())
    }
    @Test fun animationBudgetIndependentOfWindow(){
        Diagnostics.reset()
        repeat(480){Diagnostics.motion(18_000_001L,1L,16_666_667L)}
        assertFalse(Diagnostics.emergency)
        repeat(360){Diagnostics.motion(34_000_001L,1L,16_666_667L)}
        assertTrue(Diagnostics.emergency)
        repeat(360){Diagnostics.motion(33_000_001L,1L,33_333_333L)}
        assertFalse(Diagnostics.emergency)
        Diagnostics.reset()
    }
}
