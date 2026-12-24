package app.lingxi

import org.junit.Test
import org.junit.Assert.*
import java.io.File

class SecondPass {
 fun load(name:String)=javaClass.getResourceAsStream("/"+name)!!.use{Embedded().read(it)}
 private fun verify(ext:String){
    val data=load("embedded."+ext)
    assertEquals(ext,2,parseLrc(data.lyrics).size)
    assertTrue(ext,data.lyrics.contains("聆汐 · 潮声"))
    assertArrayEquals(ext,File("src/test/resources/fixture-cover.png").readBytes(),data.art)
 }
 @Test fun id3v23(){verify("mp3")}
 @Test fun id3v24AndSync(){
    for(name in listOf("v24.id3","timed.id3")){
        val lyrics=parseLrc(load(name).lyrics)
        assertEquals(Line(100,"聆汐 · 潮声"),lyrics.first());assertEquals(Line(200,"第二行"),lyrics.last())
    }
 }
 @Test fun mp4(){verify("m4a")}
 @Test fun flac(){
    verify("flac")
    val f=load("embedded.flac");assertEquals(24,f.bits);assertEquals(96000,f.rate)
 }
 @Test fun opus(){verify("opus")}
 @Test fun vorbis(){verify("ogg")}
 @Test fun imageScale(){assertEquals(1,imageSample(300,300));assertEquals(2,imageSample(2400,3400));assertEquals(4,imageSample(7000,4800))}
 @Test fun folders(){
    val entries=listOf("Record","Record/phone","Recordings","primary:Record","/storage/emulated/0/Record/phone/","")
    assertEquals(listOf(true,true,false,true,true,false),entries.map{isBlocked(it,setOf("+Record"))})
    assertEquals(listOf(true,false,false,true,false,false),entries.map{isBlocked(it,setOf("=Record"))})
    assertFalse(isBlocked("Record",emptySet()))
 }
 @Test fun badges(){
    assertEquals("FLAC",audioBadge("a.flac","16","96000"))
    assertEquals("Hi-Res  ·  FLAC",audioBadge("b.flac","24","96000"))
    assertEquals("FLAC",audioBadge("Hi-res.flac","",""))
    assertEquals("MP3",audioBadge("hires.mp3","24","96000"))
 }
 @Test fun corrupt(){
    for(name in listOf("embedded.mp3","embedded.flac","embedded.ogg","embedded.m4a")){
        val data=javaClass.getResourceAsStream("/"+name)!!.use{it.readBytes()}
        assertNull(Embedded().read(data.copyOf(34).inputStream()).art)
    }
 }
 @Test fun localFiles(){
    val index=mapOf("歌名.lrc" to 1,"歌名.png" to 2,"folder.jpg" to 3,"cover.jpg" to 4)
    assertEquals(1,sideLyric(index,"歌名.FLAC"));assertEquals(2,sideArt(index,"歌名.mp3"));assertEquals(4,sideArt(index,"其他.flac"))
    assertEquals("歌词",decodeText("歌词".toByteArray(Charsets.UTF_16)))
 }
 @Test fun audioDriven(){
    val l=Lighting()
    val themes=List(7){Theme("test",FloatArray(12){.5f})}
    repeat(600){i->
        val x=i/600f;val s=Spectrum(0,1-x,x*.7f,x,.3f,x*11000f,x*.6f)
        l.step(.02f,s,false,0,themes,1f)
        assertTrue(l.colors.all{v->v in 0f..1f})
    }
    val c=l.colors.copyOf()
    repeat(300){l.step(.02f,null,false,0,themes,1f)}
    assertArrayEquals(c,l.colors,.02f)
 }
}