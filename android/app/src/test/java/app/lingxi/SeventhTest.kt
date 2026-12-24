package app.lingxi

import org.junit.Test
import org.junit.Assert.*
import kotlin.math.*

class SeventhTest {
 @Test fun starterBank(){
    assertEquals(10,profiles.map{it.name}.distinct().size)
    profiles.forEach{p->
        if(p.name!="均衡")assertTrue(p.hint.length>10)
        assertEquals(10,p.gain.size)
        val eq=p.setting().withTone()
        assertTrue(eq.graphic())
        assertEquals(eq,Eq.decode(eq.encode()))
        assertTrue(eq.responsePlot().maxOrNull()!!<.05)
    }
 }
 @Test fun oldAndNew(){
    assertFalse(Eq.decode("-2,true,1;500.0,1,1,PK").compress)
    assertEquals(1,Eq.decode("-2,true,1;500.0,1,1,PK").replay)
    val eq=profiles.first().setting().withTone().adjust(10,6.0).adjust(11,-6.0)
    assertTrue(eq.responseDb(31.0,48000)>4)
    assertTrue(eq.responseDb(16000.0,48000)<-4)
 }
 @Test fun linked(){
    val f=Filters(48000,2,Eq(compress=true),0.0)
    repeat(4800){
        val left=f.process(.8f,0)
        val right=f.process(.2f,1)
        assertEquals(left,4*right,.0001f)
        if(it>4600)assertTrue(left in .51f.. .54f)
    }
 }
 @Test fun audibleFilters(){
    for(rate in listOf(44100,48000,96000)){
        val eq=profiles[1].setting().withTone()
        val f=Filters(rate,1,eq,0.0)
        var power=0.0
        repeat(rate){i->
            val out=f.process((.1*sin(i*2*PI*2000/rate)).toFloat(),0)
            if(i>=rate/2)power+=out*out
        }
        assertEquals(eq.responseDb(2000.0,rate),10*log10(power/(.0025*rate)),.01)
    }
 }
 @Test fun coverSources(){
    assertEquals("",safeImage("https://p1.music.126.net.other.org/a.jpg"))
    assertEquals("",safeImage("https://localhost/a.jpg"))
    assertEquals("https://p1.music.126.net/a.jpg",safeImage("http://p1.music.126.net/a.jpg"))
    assertEquals("https://api.lrc.cx/cover?title=A%20%26%20B&artist=Z",Match("A & B","Z","","",0,"").artLinks().single())
 }
 @Test fun reversibleDetails(){
    val song=Track(location="abc",file="a.flac",title="A",artist="B",lyrics="kept")
    val edited=song.copy(album="Album",year="2024",number="2",author="Composer")
    assertEquals(song,edited.applyChanges(diff(song,edited),undo=true))
 }
 @Test fun instrumental(){
    assertTrue(instrumentalTitle("Duvet（纯音乐）"))
    assertTrue(instrumentalTitle("theme (Instrumental)"))
    assertTrue(onlyNotice("纯音乐，请欣赏"))
    assertFalse(onlyNotice("听着纯音乐"))
    assertFalse(instrumentalTitle("Letter Song"))
 }
 private fun cycle(loop:Boolean){
    val l=Lighting()
    val palette=List(7){Theme("test",FloatArray(12){.5f})}
    val seen=List(3){mutableSetOf<Int>()}
    repeat(6000){i->
        val x=.5f+.48f*sin(i*.18f)
        l.step(1f/60,Spectrum(i*16L,x,.45f,1-x,.24f,4000*x,x),loop,0,palette,1f)
        repeat(3){k->
            val a=l.colors
            val r=a[k*3];val g=a[k*3+1];val b=a[k*3+2]
            assertTrue(g<=b+.45f*max(0f,r-b)+.00001f)
            if(maxOf(r,g,b)-minOf(r,g,b)>.32f){
                val h=atan2(sqrt(3.0)*(g-b),2.0*r-g-b)*180/PI
                seen[k]+=floor(((h+375)%360)/30).toInt()
            }
        }
    }
    seen.forEach{assertTrue(it.toString(),it.containsAll(listOf(0,1,6,7,8,9,10,11)))}
 }
 @Test fun allRegionsLoop()=cycle(true)
 @Test fun allRegionsMusic()=cycle(false)
}
