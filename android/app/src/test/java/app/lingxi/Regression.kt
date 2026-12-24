package app.lingxi

import java.io.File
import java.nio.*
import kotlin.math.*
import org.junit.Test
import org.junit.Assert.*

class Regression {
 private val fft=Analyzer()
 private val themes=Regex("#([A-Fa-f0-9]{6})").findAll(File("../../motion/palettes.json").readText()).map{it.groupValues[1].toInt(16)}.toList().chunked(4).map{row->
    Theme("",FloatArray(12){(row[it/3] shr (16-8*(it%3)) and 255)/255f})
 }
 private fun signal(hz:Int,amp:Float=.55f,rate:Int=48000,at:Int=0)=fft.analyze(FloatArray(2048){(amp*sin(2*PI*hz*(it+at*1024)/rate)).toFloat()},rate,at*1024000L/rate)
 private fun report(label:String,s:Spectrum,l:Lighting){
    println("$label ms="+s.ms+" bands="+listOf(s.bass,s.mid,s.high)+" rms="+s.rms+" luminanceDrive="+l.level+" maxBar="+(0..95).maxOf{l.bar(it/95f)}+" rgb="+l.colors.toList())
 }
 @Test fun selectBand(){
    for(rate in listOf(48000,96000))for((i,freq) in listOf(90,880,6000).withIndex()){
        val s=signal(freq,rate=rate);val a=listOf(s.bass,s.mid,s.high)
        assertEquals(i,a.indexOf(a.max()));assertTrue(a.max()>.6f)
        val l=Lighting();repeat(180){l.step(1f/60,s,false,0,themes,1f)};report("$rate-$freq",s,l)
    }
 }
 @Test fun files(){
    for(rate in listOf(48000,96000,44100)){
        val samples=FloatArray(2048)
        ByteBuffer.wrap(javaClass.getResourceAsStream("/$rate.pcm")!!.readBytes()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(samples)
        val s=fft.analyze(samples,rate,1000)
        assertEquals(880f,s.centroid,4f);assertTrue(s.mid>max(s.bass,s.high)*5)
        println("fixture $rate centroid="+s.centroid)
    }
 }
 @Test fun longTone(){
    val l=Lighting();var phase=0f;var color=FloatArray(12);var bar=0f
    repeat(3600){i->
        val s=signal(880,at=i)
        l.step(1024f/48000,s,false,0,themes,1f)
        if(i==600){phase=l.phase;color=l.colors.copyOf();bar=l.bar(.54f)}
        if(i>600){assertEquals(phase,l.phase,.035f);assertArrayEquals(color,l.colors,.015f);assertEquals(bar,l.bar(.54f),.012f)}
        if(i==3599)report("long",s,l)
    }
 }
 @Test fun amplitudeSilenceReset(){
    val l=Lighting()
    repeat(100){l.step(.02f,signal(880,.04f),false,3,themes,1f)}
    val a=l.level
    repeat(100){l.step(.02f,signal(880,.6f),false,3,themes,1f)}
    assertTrue(l.level>a*2)
    val phase=l.phase
    repeat(150){l.step(.02f,null,false,3,themes,1f)}
    assertTrue(l.level<.00001f && l.bar(.54f)<.00001f);assertEquals(phase,l.phase,0f)
    assertEquals(0f,signal(0).rms,0f)
    l.clear();assertEquals(0f,l.phase,0f);assertEquals(0f,l.bar(.3f),0f)
 }
 @Test fun rhythms(){
    fun count(period:Int):Int{
        val l=Lighting();fft.reset()
        var total=0
        repeat(300){i->val s=signal(90,if(i%period<4).6f else 0f);l.step(.02f,s,false,0,themes,1f);if(s.hit>.2f)total++}
        return total
    }
    assertTrue(count(15)>count(30))
 }
 @Test fun loopAndAllPresets(){
    assertEquals(7,themes.size)
    for(i in 0..6){
        val l=Lighting()
        repeat(7300){
            l.step(.01f,null,true,i,themes,1f)
            assertTrue(l.colors.all{v->v in 0f..1f})
            if(i!=0)assertArrayEquals(themes[i].rgb,l.colors,.001f)
        }
        assertTrue(l.level>.1f);assertTrue(l.clock in .8f..1.2f)
    }
 }
 @Test fun tags(){
    assertEquals("晴天" to "周杰伦",identify("【百万录音棚】周杰伦《晴天》Hi-Res 24bit 96kHz.flac"))
    assertEquals("音频01" to "",identify("音频01.flac"))
    for(s in listOf("Live","翻唱","混剪"))assertTrue(identify("歌手 - 歌名 ($s).mp3").first.contains(s))
 }
 @Test fun flacCopy(){
    val f=File.createTempFile("tag",".flac")
    try{
        javaClass.getResourceAsStream("/tone.flac")!!.use{Flac.copyChecked(it,f,mapOf("TITLE" to "聆汐", "LYRICS" to "[00:01]词","PRIVATE" to "hello"))}
        val before=f.readBytes()
        Flac.copyChecked(before.inputStream(),f,mapOf("TITLE" to "海水"))
        val tags=f.inputStream().use{Flac.header(it).tags}
        assertEquals("海水",tags["TITLE"]);assertEquals("hello",tags["PRIVATE"])
        assertTrue(runCatching{Flac.copyChecked(before.copyOf(15).inputStream(),f,emptyMap())}.isFailure)
    }finally{f.delete()}
 }
 @Test fun floatFilters(){
    val bypass=Filters(48000,2,Eq(limit=false),0.0)
    assertEquals(1f/8388608,bypass.process(1f/8388608,0),0f)
    val eq=Eq.auto("Preamp: 0 dB\nFilter 1: ON PK Fc 1000 Hz Gain 6 dB Q 1.4")
    assertEquals(eq,Eq.decode(eq.encode()))
    val chain=Filters(48000,2,eq,0.0)
    var peak=0f
    repeat(4800){i->
        val out=chain.process(.1f*sin(2f*PI.toFloat()*i/48),0)
        if(i>2400)peak=max(peak,abs(out))
        assertEquals(0f,chain.process(0f,1),0f)
    }
    assertEquals(.199526f,peak,.0001f)
    assertTrue(abs(chain.process(10f,0))<=1f)
 }
 @Test fun sampleConversion(){
    val b=ByteBuffer.wrap(byteArrayOf(1,0,0,0,0,-128,-1,-1,127)).order(ByteOrder.LITTLE_ENDIAN)
    repeat(3){i->assertEquals(listOf(1f/8388608,-1f,8388607f/8388608)[i],pcmSample(b,androidx.media3.common.C.ENCODING_PCM_24BIT),0f)}
 }
 @Test fun customColors(){
    assertNotNull(ColorRules.theme("56DDFF 8974FF FF92DB FFE0AD"))
    assertNull(ColorRules.theme("00FF00 FFFF00 FF92DB FFE0AD"))
    assertNull(ColorRules.theme("FFFF00 FFFF00 FF92DB FFE0AD"))
    assertNull(ColorRules.theme("FFFF00 8974FF FF92DB FFE0AD"))
    assertNotNull(ColorRules.theme("56DDFF 8974FF FF92DB 00FF00"))
    assertEquals(0,ColorRules.nearest(intArrayOf(0xffffff),themes))
 }
 @Test fun sizes(){
    for((w,h) in listOf(360f to 838f,546f to 1268f,760f to 912f)){
        val g=geometry(w,h-124f)
        println("layout $w x $h: $g")
        assertEquals(w==760f,g.wide)
        assertTrue(g.panel>268 && g.ledge>180 && g.stage*.244f>=min(53f,g.stage*.176f))
    }
    assertFalse(geometry(760f,788f,408f).wide)
 }
 @Test fun ring(){
    Monitor.clear()
    val b=ByteBuffer.allocate(8192).order(ByteOrder.LITTLE_ENDIAN)
    repeat(4096){b.putShort((sin(it*2*PI*880/48000)*12000).toInt().toShort())}
    Monitor.offer(b,0,8192,2000000L,48000,1,androidx.media3.common.C.ENCODING_PCM_16BIT)
    for(i in 0..100){if(Monitor.at(2050)!=null)break;Thread.sleep(5)}
    assertTrue(Monitor.at(2050)!!.mid>.5)
    assertNull(Monitor.at(0));assertNull(Monitor.at(2500))
    Monitor.clear();assertNull(Monitor.at(2050))
 }
 @Test fun words(){
    val raw="[00:01.2][01:00.050]潮声\n[00:01.20]Waves"
    for(charset in listOf(Charsets.UTF_8,charset("GBK"))){
        val lines=parseLrc(decodeText(raw.toByteArray(charset)))
        assertEquals(listOf(Line(1200,"潮声\nWaves"),Line(60050,"潮声")),lines)
    }
 }
}