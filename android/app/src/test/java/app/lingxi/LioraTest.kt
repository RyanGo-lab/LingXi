package app.lingxi

import org.junit.Assert.*
import org.junit.Test

class LioraTest {
    private val l=Lighting()
    private val plume=Liora()
    private fun frame(on:Boolean=true){
        plume.step(1f/60,l,on,false,500f,500f,1000f,0f,1000f,1000f)
        assertTrue(plume.count in 0..32)
        assertTrue(plume.points.all{it.isFinite()})
    }
    @Test fun existingSlotNowUsesLiora(){
        assertEquals(2,petKind(2,true,true))
        assertEquals(5,petKind(2,false,true))
        assertEquals(5,petKind(2,false,false))
    }
    @Test fun quietAndChorus(){
        repeat(160){frame()}
        assertEquals(0,plume.count)
        l.level=.21f
        repeat(60){frame()}
        assertEquals(1,plume.count)
        l.level=.97f;l.mid=.91f;l.bass=.87f;l.hit=.4f
        repeat(90){frame()}
        assertTrue(plume.count>=10)
        repeat(240){frame(false)}
        assertEquals(0,plume.count)
    }
    @Test fun bubblesWhenPaused(){
        plume.greet(false)
        repeat(30){frame(false)}
        assertEquals(4,plume.count)
        assertTrue((0..3).all{plume.points[it*4+3]<0f})
        repeat(180){frame(false)}
        assertEquals(0,plume.count)
    }
    @Test fun doubleTapPoolBounded(){
        repeat(1200){
            if(it%15==0)plume.greet(true)
            l.level=.9f;l.hit=.45f;frame()
        }
    }
}
