package app.lingxi

import java.io.File
import java.io.IOException
import java.io.OutputStream
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random
import kotlin.math.abs

class ReefTest {
    @Test fun previewHeadroom(){
        for((w,h) in listOf(320f to 215f,400f to 421f,720f to 184f,290f to 660f)){
            for(i in -10..10){
                val p=Pose()
                p.angle=i*.07f;p.side=1.4f*h;p.dx=i*100f;p.dy=-i*180f
                p.keepInView(w,h,minOf(w,h))
                val extent=p.side*(.422f+.072f*abs(kotlin.math.sin(p.angle)))
                assertTrue(abs(p.dx)+extent<=w*.5f+.001f)
                assertTrue(abs(p.dy)+extent<=h*.5f+.001f)
            }
        }
    }
    @Test fun dolphinWinksAndFlicksTail(){
        for(kind in listOf(6,7)){
            val pet=Swim(kind,Random(12))
            pet.respond(.4f,-.1f,true)
            val trace=List(120){pet.step(.016f,true,0f);pet.wink to pet.stroke}
            assertTrue(trace.maxOf{it.first}>.6f)
            assertTrue(trace.maxOf{abs(it.second)}>.1f)
            assertEquals(0f,trace.last().first,.001f)
        }
    }

    @Test fun homeAnchorDoesNotTrackSwimOrGesture(){
        for(kind in listOf(0,1,2,6)){
            val pet=Swim(kind,Random(8))
            val pose=Pose()
            for(h in listOf(170f,281f,560f)){
                pet.respond(.7f,-.3f,true)
                val side=h*1.12f
                var reacted=false
                repeat(165){
                    pet.step(.02f,false,1f)
                    pose.dx=pet.pressX;pose.dy=pet.pressY
                    pose.side=side*pet.zoom;pose.angle=pet.tilt
                    pose.pin(h,side)
                    assertEquals(0f,pose.dx,0f)
                    assertEquals(0f,pose.angle,0f)
                    assertEquals(side,pose.side,0f)
                    assertEquals(h*.756f,h*.5f+pose.dy+side*84f/640f,.0001f)
                    reacted=reacted || abs(pet.stroke)+abs(pet.bend)+pet.wink>.02f
                }
                assertTrue(reacted)
            }
        }
    }
    @Test fun underwaterLightSeparatesAudioAndTouch(){
        val response=ReefLight()
        repeat(20){response.step(.05f,0f,0f,0f,0f,0f)}
        assertEquals(0f,response.phase,0f)
        response.touch(.16f,.72f)
        assertEquals(.16f,response.touchX,0f)
        assertEquals(.72f,response.touchY,0f)
        assertEquals(1f,response.flash,0f)
        repeat(40){response.step(.05f,0f,0f,0f,0f,0f)}
        assertEquals(0f,response.flash,0f)
        val phase=response.phase
        repeat(20){response.step(.05f,0f,.9f,0f,0f,0f)}
        assertTrue(response.phase>phase && response.bloom>.6f && response.glint==0f)
        val ended=response.phase
        repeat(120){response.step(.05f,0f,0f,0f,0f,0f)}
        assertEquals(ended,response.phase,0f)
        assertTrue(response.bloom<.001f)
    }

    @Test fun fourDistinctResponsesAndReturnToIdle(){
        for(double in listOf(false,true)){
            val paths=listOf(0,1,6,2).map{kind->
                val a=Swim(kind,Random(9))
                a.respond(.55f,-.19f,double)
                val trace=List(60){a.step(.02f,true,0f);a.pressY+a.tilt+a.stroke}
                repeat(180){a.step(.02f,true,0f)}
                assertEquals(0f,a.pressY,0f)
                assertEquals(1f,a.zoom,0f)
                trace
            }
            assertEquals(4,paths.distinct().size)
        }
    }
    @Test fun transientAndRelease(){
        val a=ReefLight()
        a.step(.05f,1f,0f,0f,1f,0f)
        assertTrue(a.impact>a.bloom && a.wave<.05f)
        repeat(20){a.step(.05f,0f,0f,1f,0f,0f)}
        assertTrue(a.glint>.95f && a.impact<.01f)
        repeat(100){a.step(.05f,0f,0f,0f,0f,0f)}
        assertTrue(a.bloom<.001f && a.glint<.001f && a.wave==1f)
    }
    @Test fun verifiedCommitRollbackAndConflict(){
        val dir=java.nio.file.Files.createTempDirectory("reef").toFile()
        val a=File(dir,"before");val b=File(dir,"after");val dest=File(dir,"target")
        try{
            a.writeText("original");b.writeText("updated");dest.writeText("changed")
            var calls=0
            fun checkWrite(out:()->OutputStream)=replaceVerified(a,b,{dest.inputStream()},out)
            assertTrue(runCatching{checkWrite{calls++;dest.outputStream()}}.isFailure)
            assertEquals(0,calls)
            dest.writeText("original")
            val failure=runCatching{checkWrite{
                if(++calls==1){dest.writeText("partial");throw IOException()}
                dest.outputStream()
            }}
            assertTrue(failure.isFailure)
            assertEquals("original",dest.readText())
            checkWrite{dest.outputStream()}
            assertEquals("updated",dest.readText())
            dest.writeText("original")
            assertTrue(runCatching{checkWrite{dest.writeText("partial");throw IOException()}}.exceptionOrNull() is RestoreNeeded)
            assertEquals("original",a.readText())
        }finally{listOf(a,b,dest,dir).forEach{it.delete()}}
    }
}
