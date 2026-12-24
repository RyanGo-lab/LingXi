package app.lingxi

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class DiscTest {
    @Test fun labelIsVisibleFromCoverScreenToLandscape() {
        for (w in 150..1300 step 5) {
            val l = discLayout(w.toFloat(), 500f)
            val a = Math.toRadians(4.45)
            val x = l.recordX - l.jacketX
            val y = l.recordY - l.jacketY
            val dx = max(0.0,abs(x*cos(a)-y*sin(a))-l.sleeve/2)
            val dy = max(0.0,abs(x*sin(a)+y*cos(a))-l.sleeve/2)
            assertTrue("width $w",hypot(dx,dy) > .19*l.diameter)
        }
    }
    @Test fun stageBoundsIncludeReflectionAndRotatedCover() {
        for(w in listOf(280,320,375,420,650,850,1400)) for(h in listOf(140,300,580,770,1200)){
            val l=discLayout(w.toFloat(),h.toFloat())
            assertTrue(abs(l.jacketX)+l.sleeve*.54f<=w/2f)
            assertTrue(abs(l.jacketY)+l.sleeve*.54f+l.diameter*.014f<=h/2f)
            assertTrue(abs(l.recordX)+l.diameter*.5f<=w/2f)
            assertTrue(abs(l.recordY)+l.diameter*.5f<=h/2f)
            assertTrue(l.water+l.diameter*.14f<=h/2f)
        }
    }
    @Test fun brakeThenHoldAndRestart() {
        val m=DiscMotor()
        repeat(90){m.step(1/60f,true)}
        val before=m.angle
        m.step(.016f,false)
        assertTrue(m.angle>before && m.speed<1f)
        repeat(120){m.step(1/60f,false)}
        val still=m.angle
        repeat(60){m.step(1/60f,false)}
        assertEquals(still,m.angle,0f)
        m.step(.016f,true)
        assertTrue(m.angle>still && m.speed<.2f)
    }
    @Test fun rotationIndependentOfRefreshRate() {
        fun angleAt(rate:Int):Float {
            val m=DiscMotor()
            repeat(rate*6){m.step(1f/rate,true)}
            return m.angle
        }
        assertEquals(angleAt(60),angleAt(120),.06f)
    }
}
