package app.lingxi

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.core.view.descendants
import kotlinx.coroutines.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaController
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Lingxi::class,qualifiers="zh-rCN-w393dp-h852dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class ConsoleFixture{
    protected fun exercise(prefix:String){
        org.robolectric.shadows.ShadowChoreographer.setPaused(true)
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
        val host=Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity=host.get()
        val player=ExoPlayer.Builder(activity).build()
        val session=MediaSession.Builder(activity,player).build()
        val control=MediaController.Builder(activity,session.token).buildAsync()
        val clock=shadowOf(Looper.getMainLooper())
        try{
            repeat(20){if(!control.isDone)clock.idleFor(20,TimeUnit.MILLISECONDS)}
            val ui=Ui(activity.application as Lingxi,control.get(3,TimeUnit.SECONDS))
            val art=ui.app.picture("screen",ui.app.assets.open("liora-play.png").use{it.readBytes()})
            val track=Track(duration=219000L,cover=art,location="file:///demo.flac",file="tide-demo.flac",title="潮声入梦",artist="聆汐")
            ui.stored=listOf(track)
            control.get().setMediaItem(track.item(),83000L)
            clock.idleFor(200,TimeUnit.MILLISECONDS)
            val setup=profiles[6].setting().withTone().copy(room=.24,compress=true).adjust(10,1.2).adjust(11,.8)
            Studio.eq=setup
            Studio.enabled=true
            ui.prefs.edit().putString("graphic.name","自定义").apply()
            ui.navigate("equalizer")
            if(prefix=="lyrics-"){
                runBlocking(Dispatchers.IO){ui.app.db.save(track)}
                ui.sheet="findLyrics"
            }
            val options=List(8){n->Hit(track.title,track.artist,"版本 "+(n+1),219000L,
                "[00:02.00]试听 "+(n+1)+"\\n[00:07.00]潮声",true,"测试")}
            if(prefix=="canvas-"){
                ui.ambient=false
                ui.sideBars=false
                ui.seaNotes=false
                ui.pet=1
                ui.dolphin=true
                activity.setContent{
                    Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black)){
                        Stage(ui,mod=Modifier.fillMaxSize()){}
                    }
                }
                val view=activity.window.decorView
                repeat(45){
                    ui.frame+=20_000_000L
                    androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                    clock.idleFor(20,TimeUnit.MILLISECONDS)
                    Thread.sleep(8)
                }
                assertFalse((view as android.view.ViewGroup).descendants.any{it is android.view.TextureView})
                val image=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
                view.draw(Canvas(image))
                var visible=0
                for(y in image.height/3 until image.height*2/3 step 8)
                    for(x in image.width/4 until image.width*3/4 step 8)
                        if(image.getPixel(x,y) and 0xffffff != 0)visible++
                assertTrue("Companion drawn without GL",visible>100)
                return
            }
            activity.setContent{MaterialTheme{
                Box(Modifier.fillMaxSize().background(Ice)){
                    Frost()
                    if(prefix=="lyrics-"){
                        val scroll=rememberScrollState()
                        Column(Modifier.padding(18.dp).verticalScroll(scroll)){
                            FindLyrics(ui,track,scroll){_,_,_,_->options}
                        }
                    }else if(ui.page=="studio")StudioPage(ui) else if(ui.page=="partner")Partner(ui) else Column{
                        Box(Modifier.weight(1f)){
                            when(ui.page){
                                "settings"->Settings(ui)
                                "equalizer"->EqualizerPage(ui)
                                "library"->Collection(ui)
                                else->Column{Group{CoastGallery(ui);Rule();WaveGain(ui)}}
                            }
                        }
                        if(ui.current!=null)Mini(ui)
                        Dock(ui)
                    }
                }
            }}
            fun frame(name:String){
                repeat(40){
                    androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                    clock.idleFor(20,TimeUnit.MILLISECONDS)
                    Thread.sleep(4)
                }
                val view=activity.window.decorView
                val image=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
                view.draw(Canvas(image))
                assertTrue(image.width>0 && image.height>0)
                val file=File("build/frames/$prefix$name.png")
                file.parentFile!!.mkdirs()
                file.outputStream().use{assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,it))}
                image.recycle()
            }
            if(prefix=="themes-" || prefix=="lyrics-"){
                val decor=activity.window.decorView as android.view.ViewGroup
                fun tap(label:String,n:Int=0){
                    val root=decor.descendants.filterIsInstance<RootForTest>().first().semanticsOwner.unmergedRootSemanticsNode
                    fun flatten(node:SemanticsNode):List<SemanticsNode> = listOf(node)+node.children.flatMap{flatten(it)}
                    val point=flatten(root).filter{node->node.config.getOrNull(SemanticsProperties.Text)?.any{it.text==label}==true}[n].boundsInWindow.center
                    val time=android.os.SystemClock.uptimeMillis()
                    for(action in 0..1){
                        val event=android.view.MotionEvent.obtain(time,time+action*24L,action,point.x,point.y,0)
                        decor.dispatchTouchEvent(event)
                        event.recycle()
                        clock.idleFor(24,TimeUnit.MILLISECONDS)
                    }
                }
                if(prefix=="themes-"){
                    ui.navigate("settings")
                    assertTrue(Appearance.original)
                    frame("initial")
                    Appearance.select(ui,1)
                    frame("shallow")
                    tap("深海");frame("deep")
                    assertTrue(Appearance.night)
                    assertEquals(2,ui.prefs.getInt("appearance",-1))
                    val beforeAwake=ui.awake
                    tap("播放页常亮");frame("awake")
                    assertEquals(!beforeAwake,ui.awake)
                    tap("互动与场景");frame("opened")
                    val bars=ui.sideBars
                    val notes=ui.seaNotes
                    tap("两侧频谱");frame("bars")
                    assertEquals(!bars,ui.sideBars)
                    assertEquals(notes,ui.seaNotes)
                    tap("互动与场景");frame("closed")
                    tap("浅海");frame("day")
                    assertFalse(Appearance.night)
                    tap("初汐");frame("restored")
                    assertTrue(Appearance.original)
                    assertEquals(0,ui.prefs.getInt("appearance",-1))
                    assertEquals(track.id,ui.stored.single().id)
                    return
                }
                frame("form")
                tap("搜索歌词")
                frame("results")
                tap(track.title,1)
                frame("preview")
                tap("返回列表")
                frame("return")
                tap("应用",1)
                frame("saved")
                assertEquals("",ui.sheet)
                assertEquals(options[1].words,runBlocking(Dispatchers.IO){ui.app.db.find(track.id)?.lyrics})
                ui.pages.setOrder(ui.prefs,2,false,0L)
                ui.pages.cycleOrder(ui.prefs)
                assertTrue(PageMemory(ui.prefs).reverse)
                ui.pages.cycleOrder(ui.prefs)
                assertTrue(PageMemory(ui.prefs).shuffleSeed!=0L)
                ui.pages.cycleOrder(ui.prefs)
                assertEquals(0L,PageMemory(ui.prefs).shuffleSeed)
                assertFalse(PageMemory(ui.prefs).reverse)
                return
            }
            frame("sound")
            val pcm=File("build/demo-input.pcm")
            if(prefix.isNotBlank()){
                ui.eqPanel=1;frame("profiles")
                if(prefix=="compact-" || prefix=="short-"){
                    ui.navigate("studio")
                    frame("studio")
                    val offset=ui.pages.offsets.getValue("console")
                    if(prefix=="short-")assertTrue("presets auto-reveal",offset>0)
                    else assertEquals("full console fits",0,offset)
                    ui.navigate("equalizer")
                    frame("return")
                }
                ui.eqPanel=2;frame("space")
                val snapshots=listOf("sound","profiles","space").map{File("build/frames/$prefix$it.png").readBytes().contentHashCode()}
                assertEquals("three different views",3,snapshots.distinct().size)
                ui.exit()
                assertEquals(0,ui.eqPanel)
                return
            }
            if(pcm.isFile){
                val data=java.nio.ByteBuffer.wrap(pcm.readBytes()).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                val fft=Analyzer()
                val view=activity.window.decorView
                val image=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
                val canvas=Canvas(image)
                val movie=File("build/preview").apply{mkdirs()}
                ui.all=listOf(track)
                for(n in 0 until 240){
                    when(n){
                        0->ui.navigate("equalizer")
                        23->ui.eqPanel=1
                        88->ui.eqPanel=0
                        125->ui.eqPanel=2
                        157->ui.eqPanel=0
                        170->ui.navigate("studio")
                        216->ui.navigate("equalizer")
                    }
                    val input=FloatArray(2048){j->data[n*1920+j]/32768f}
                    ui.meter.step(fft.analyze(input,48000,n*40L),.04f)
                    androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                    clock.idleFor(40,TimeUnit.MILLISECONDS)
                    view.draw(canvas)
                    File(movie,"$n.jpg").outputStream().use{image.compress(Bitmap.CompressFormat.JPEG,95,it)}
                }
                image.recycle()
                frame("after")
            }
            fun gesture(x:Float,y:Float,end:Float=y,endX:Float=x,settle:Long=450L){
                val v=activity.window.decorView
                val start=android.os.SystemClock.uptimeMillis()
                fun send(type:Int,at:Float,px:Float=x){
                    val event=android.view.MotionEvent.obtain(start,android.os.SystemClock.uptimeMillis(),type,px,at,0)
                    try{v.dispatchTouchEvent(event)}finally{event.recycle()}
                    clock.idleFor(25,TimeUnit.MILLISECONDS)
                }
                send(0,y)
                if(end!=y || endX!=x)for(i in 1..8)send(2,y+(end-y)*i/8,x+(endX-x)*i/8)
                send(1,end,endX)
                clock.idleFor(settle,TimeUnit.MILLISECONDS)
            }
            val before=Studio.eq.bands[1].gain
            gesture(203f,457f,407f)
            assertTrue("drag second band",Studio.eq.bands[1].gain>before)
            val held=Studio.eq.bands[1].gain
            gesture(130f,1140f)
            assertEquals(1,ui.eqPanel)
            frame("chooser")
            assertEquals(held,Studio.eq.bands[1].gain,0.0)
            gesture(325f,1252f)
            assertEquals("selected DJ preset",musicStyles[1].base(),Studio.eq)
            frame("selected")
            ui.exit()
            frame("collapsed")
            gesture(308f,1537f,endX=527f)
            frame("seek")
            assertTrue("mini seek: player=${player.currentPosition} controller=${control.get().currentPosition} page=${ui.page}",player.currentPosition>110000)

            gesture(668f,1635f)
            assertEquals("settings",ui.page)
            gesture(480f,1635f)
            assertEquals("equalizer",ui.page)
            val raw=Analyzer().analyze(FloatArray(2048){i->(.35*kotlin.math.sin(i*2*kotlin.math.PI*125/48000)).toFloat()},48000,0)
            ui.meter.step(raw,.05f)
            frame("pulse")
            ui.eqPanel=1
            frame("profiles")
            ui.eqPanel=2
            frame("manual")
            ui.exit()
            assertEquals(0,ui.eqPanel)
            Studio.eq=setup
            ui.navigate("studio")
            frame("studio")
            gesture(350f,1310f,425f)
            frame("bands")
            ui.exit()
            ui.navigate("library")
            ui.group="文件夹"
            ui.all=List(25){Track(location="file:///$it",file="$it.flac",title="Track $it",folder="primary:A音乐/"+listOf("CMusic2025","Piano","Soundtrack")[it%3])}
            frame("folders")
            ui.libraryFolder="A音乐/CMusic2025"
            frame("inside")
            ui.exit()
            assertNull(ui.libraryFolder)
            frame("folders")
            // Robolectric leaves the native null-handle sentinels unset. No EGL surface is rendered here.
            val egl=android.opengl.EGL14::class.java
            for(name in listOf("DISPLAY","CONTEXT","SURFACE")){
                val field=egl.getField("EGL_NO_"+name)
                if(field.get(null)==null){
                    val ctor=field.type.getDeclaredConstructor(java.lang.Long.TYPE).apply{isAccessible=true}
                    org.robolectric.util.ReflectionHelpers.setStaticField(field,ctor.newInstance(0L))
                }
            }
            ui.navigate("partner")
            ui.theme=2
            repeat(100){ui.lights.step(.03f,null,false,2,ui.palettes,1f)}
            frame("palette")
            ui.frame=2200000000L
            frame("palette2")
            val window=activity.window.decorView as android.view.ViewGroup
            fun labels(text:String):List<SemanticsNode>{
                val root=window.descendants.filterIsInstance<RootForTest>().first().semanticsOwner.unmergedRootSemanticsNode
                fun flatten(node:SemanticsNode):List<SemanticsNode> = listOf(node)+node.children.flatMap{flatten(it)}
                return flatten(root).filter{node->node.config.getOrNull(SemanticsProperties.Text)?.any{it.text==text}==true}
            }
            val anchor=labels("互动与场景").single().boundsInWindow.center
            repeat(3){
                gesture(anchor.x,window.height*.92f,anchor.y+64f,settle=0L)
                gesture(window.width*.74f,anchor.y,settle=100L)
                assertTrue("open immediately after swipe",labels("触摸回应与播放页游动").isNotEmpty())
                gesture(anchor.x,window.height*.92f,anchor.y+64f,settle=0L)
                assertEquals(anchor,labels("互动与场景").single().boundsInWindow.center)
                gesture(window.width*.85f,anchor.y,settle=100L)
                assertTrue("close during fling",labels("触摸回应与播放页游动").isEmpty())
            }
            assertTrue((ui.pages.offsets["filters"]?:0)>0)
        }finally{
            Studio.enabled=false;Studio.eq=Eq()
            host.pause().stop().destroy()
            MediaController.releaseFuture(control)
            session.release()
            player.release()
        }
    }
}

@org.robolectric.annotation.Implements(android.view.TextureView::class)
class NoGpuPreview:org.robolectric.shadows.ShadowView() {
    @org.robolectric.annotation.Implementation
    override fun draw(canvas:Canvas) = Unit
}

@Config(shadows=[NoGpuPreview::class])
class ScreenCheck:ConsoleFixture(){
    @Test fun screens()=exercise("")
}
class CanvasScreenCheck:ConsoleFixture(){
    @Test fun companionWithoutGpu()=exercise("canvas-")
}
class CompactScreenCheck:ConsoleFixture(){
    @Test @Config(qualifiers="zh-rCN-w320dp-h700dp-xhdpi")
    fun compact()=exercise("compact-")
}
class ShortScreenCheck:ConsoleFixture(){
    @Test @Config(qualifiers="zh-rCN-w320dp-h640dp-xhdpi")
    fun shortWindow()=exercise("short-")
}
class WideScreenCheck:ConsoleFixture(){
    @Test @Config(qualifiers="zh-rCN-w780dp-h820dp-xhdpi")
    fun expanded()=exercise("wide-")
}

class LyricsScreenCheck:ConsoleFixture(){
    @Test fun applySecond()=exercise("lyrics-")
}


class ThemesScreenCheck:ConsoleFixture(){
    @Test fun switchAndRestore()=exercise("themes-")
}
