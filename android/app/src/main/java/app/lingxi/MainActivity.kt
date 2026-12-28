package app.lingxi

import android.net.Uri
import android.os.*
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.combine
import kotlin.math.*

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import androidx.activity.enableEdgeToEdge
import androidx.media3.session.SessionToken
import androidx.window.layout.*

class MainActivity:ComponentActivity(){
 internal var widgetRequest by mutableStateOf<String?>(null)
 override fun onNewIntent(intent:android.content.Intent){
    super.onNewIntent(intent)
    widgetRequest=intent.action
 }
 override fun onCreate(savedInstanceState:Bundle?){
    super.onCreate(savedInstanceState)
    if(savedInstanceState==null)widgetRequest=intent.action
    Appearance.mode=(application as Lingxi).prefs.getInt("appearance",0).coerceIn(0,2)
    enableEdgeToEdge()
    if(Build.VERSION.SDK_INT>=29){
        window.isStatusBarContrastEnforced=false
        window.isNavigationBarContrastEnforced=false
    }
    window.addOnFrameMetricsAvailableListener(Diagnostics.listener,Handler(Looper.getMainLooper()))
    var releaseController:()->Unit={}
    fun connect(attempt:Int){
        val future=MediaController.Builder(this,SessionToken(this,ComponentName(this,Playback::class.java))).buildAsync()
        releaseController={MediaController.releaseFuture(future)}
        future.addListener({
            if(isDestroyed || isFinishing)return@addListener
            val controller=try{future.get()}catch(e:Exception){
                if(attempt<2){
                    lifecycleScope.launch{delay(350L*(attempt+1));if(!isFinishing && !isDestroyed)connect(attempt+1)}
                }else{
                    setContent{
                        Box(Modifier.fillMaxSize().background(Ice),contentAlignment=Alignment.Center){
                            Button(onClick={recreate()}){Text("连接播放服务失败，点此重试")}
                        }
                    }
                }
                return@addListener
            }
            setContent {MaterialTheme(colorScheme=if(Appearance.night)darkColorScheme(primary=Blue,onPrimary=Depth,onSurface=Ink,background=Depth,surface=Snow,surfaceVariant=Color(0xff1d3856),secondaryContainer=Color(0xff203f60),onSecondaryContainer=Blue,outline=Mist.copy(.6f)) else lightColorScheme(primary=Blue,onSurface=Ink,secondaryContainer=Color(0xffcdddff),onSecondaryContainer=Blue,surface=Snow,surfaceVariant=Color(0xffdce5fc),outline=Mist.copy(.5f))){
                Root(application as Lingxi,controller)
            }}
        },mainExecutor)
    }
    connect(0)
    lifecycle.addObserver(object:androidx.lifecycle.DefaultLifecycleObserver{
        override fun onDestroy(owner:androidx.lifecycle.LifecycleOwner){window.removeOnFrameMetricsAvailableListener(Diagnostics.listener);releaseController()}
    })
 }
 override fun onStart(){super.onStart();Monitor.visible=true}
 override fun onStop(){Monitor.visible=false;super.onStop()}
}

internal object Appearance {
 var mode by mutableIntStateOf(0)
 val original get()=mode==0
 val night get()=mode==2
 fun select(ui:Ui,index:Int){
    mode=index.coerceIn(0,2)
    ui.prefs.edit().putInt("appearance",mode).apply()
 }
}
val Depth=Color(0xff081a30)
val Ink get()=if(Appearance.night)Color(0xffeff7ff) else Color(0xff112a50)
val Blue get()=if(Appearance.night)Color(0xff70dbff) else Color(0xff4263dd)
val Mist get()=if(Appearance.night)Color(0xffacc3da) else if(Appearance.mode==1)Color(0xff395778) else Color(0xff547093)
val Snow get()=if(Appearance.night)Color(0xff132b48) else Color(0xfff1f7ff)
private val dawn=Brush.verticalGradient(listOf(Color(0xffdaedfa),Color(0xfff4f7fe),Color(0xffe8eefb)))
private val dusk=Brush.verticalGradient(listOf(Color(0xff09192f),Color(0xff102d49),Color(0xff091b32)))
private val classicIce=Brush.linearGradient(listOf(Color(0xffb2eafe),Color(0xffe0efff),Color(0xffd8dafa),Color(0xffe1ecff)))
val Ice get()=when(Appearance.mode){0->classicIce;2->dusk;else->dawn}
val Sea=Brush.verticalGradient(listOf(Color(0xff113563),Color(0xff102654),Color(0xff0b1939),Color(0xff050f23)))
val I=Icons.Rounded
val round=RoundedCornerShape(22.dp)
val White=Color.White

class Ui(val app:Lingxi,val p:MediaController){
 val prefs=app.prefs
 var undone by mutableStateOf<String?>(null)
 var ambient by mutableStateOf(prefs.getBoolean("pet.ambient",true))
 var sideBars by mutableStateOf(prefs.getBoolean("pet.bars",true))
 var seaNotes by mutableStateOf(prefs.getBoolean("liora.notes",true))
 var playful by mutableStateOf(prefs.getBoolean("pet.playful",true))
 var extras by mutableStateOf(prefs.getBoolean("pet.extras",false))
 var burst by mutableLongStateOf(0L)
 val pages=PageMemory(prefs)
 var page by mutableStateOf("home")
 var sheet by mutableStateOf("")
 var scrapeIds=emptyList<String>()
 var scrapeKind="全部"
 var target by mutableStateOf<Track?>(null)
 var search by mutableStateOf("")
 var group by mutableStateOf(prefs.getString("library.group","全部").orEmpty().ifBlank{"全部"})
 val meter=SoundMeter()
 var eqPanel by mutableIntStateOf(0)
 var libraryFolder by mutableStateOf<String?>(prefs.getString("library.folder",null))
 var chosen by mutableStateOf(prefs.getString("library.chosen","").orEmpty())
 var revision by mutableIntStateOf(0)
 var pet by mutableIntStateOf(prefs.getInt("pet",0).coerceIn(0,2))
 var dolphin by mutableStateOf(prefs.getBoolean("pet.dolphin",false))
 fun selectPet(slot:Int,swap:Boolean=false){
    if(slot==1 && swap)dolphin=!dolphin
    pet=slot
    prefs.edit().putInt("pet",slot).putBoolean("pet.dolphin",dolphin).apply()
    react()
 }
 var loop by mutableStateOf(prefs.getBoolean("loop",false))
 var custom by mutableStateOf(prefs.getString("custom","").orEmpty().takeIf{ColorRules.theme(it)!=null}
    ?:"56DDFF 8974FF FF92DB FFE0AD")
 var palettes by mutableStateOf(app.themes+requireNotNull(ColorRules.theme(custom)))
 var coverMatch by mutableIntStateOf(0)
 var follow by mutableStateOf(prefs.getBoolean("follow"+loop,false))
 var theme by mutableIntStateOf(prefs.getInt("theme"+loop,0))
 var gain by mutableFloatStateOf(prefs.getFloat("gain"+loop,1f))
 var sync by mutableIntStateOf(prefs.getInt("sync",0))
 var scene by mutableStateOf(Scene.restore(prefs.getString("scene",null),prefs.getInt("view",0)))
    private set
 fun show(s:Scene){scene=s;prefs.edit().putString("scene",s.name).apply()}
 fun lyricTools(t:Track){target=t;sheet="lyricTools"}
 fun inspect(t:Track){target=t;sheet="inspect"}
 var awake by mutableStateOf(prefs.getBoolean("awake",false))
 var dim by mutableStateOf(prefs.getBoolean("dim",false))
 var pen by mutableStateOf(prefs.getBoolean("pen",true))
 var chinese by mutableStateOf(prefs.getBoolean("chinese",true))
 var wifiTranslation by mutableStateOf(prefs.getBoolean("wifiTranslation",true))
 var translationRetry by mutableIntStateOf(0)
 var languageNote by mutableStateOf("")
 var zen by mutableStateOf(false)

 var wide by mutableStateOf(false)
 var hinge by mutableFloatStateOf(0f)
 var gap by mutableFloatStateOf(20f)
 var stored by mutableStateOf<List<Track>>(emptyList())
 var recentRows by mutableStateOf<List<Track>>(emptyList())
 var all by mutableStateOf<List<Track>>(emptyList())
 var lists by mutableStateOf<List<Playlist>>(emptyList())
 val current:Track? by derivedStateOf{revision;val id=p.currentMediaItem?.mediaId?.substringBefore('/');stored.find{it.id==id}}
 val playing:Boolean get(){revision;return p.isPlaying}
 val lights=Lighting()
 var frame by mutableLongStateOf(0)
 var tap=0f
 var batch=emptyList<String>()
 var exportText=""
 var importLyrics=false
 var pick:()->Unit={}
 var tree:()->Unit={}
 var scan:()->Unit={}
 var back="home"
 var playerOrigin="home"
 fun navigate(to:String){
    if(to!=page){
        if(to=="play")playerOrigin=page
        back=page;page=to
    }
    sheet="";zen=false
 }
 fun exit(){when{
    sheet!=""->sheet=""
    zen->zen=false

    page=="equalizer" && eqPanel!=0->eqPanel=0
    page=="library" && group=="文件夹" && libraryFolder!=null->{libraryFolder=null;pages.selecting=false;pages.selected=emptySet()}
    page=="add"->page=if(back=="library")"library" else "settings"
    page=="studio"->page=if(back=="equalizer")"equalizer" else "settings"
    page=="partner"->page="settings"
    page=="play"->{page=playerOrigin;back="home"}
    page=="settings" && back=="play"->{page="play";back=playerOrigin}
    else->page="home"
 }}
 fun play(items:List<Track>,at:Int=0){
    if(items.isEmpty())return
    p.setMediaItems(items.map{it.item()},at,0);p.prepare();p.play()
 }
 fun toggle(){when{
    p.mediaItemCount==0->if(all.isEmpty())pick() else play(all)
    p.isPlaying->Transport.move(p){p.pause()}
    else->{if(p.playbackState==Player.STATE_ENDED)p.seekToDefaultPosition(0);p.prepare();p.play()}
 }}
 fun skip(next:Boolean)=Transport.move(p){if(next)p.seekToNextMediaItem() else if(p.hasPreviousMediaItem())p.seekToPreviousMediaItem() else p.seekTo(0)}
 fun source(on:Boolean){
    loop=on;prefs.edit().putBoolean("loop",on).apply()
    follow=prefs.getBoolean("follow"+on,false)
    gain=prefs.getFloat("gain"+on,1f);theme=prefs.getInt("theme"+on,0)
 }
 fun like(t:Track){react();app.scope.launch{app.db.like(t.id);Tide.update(app)}}
 fun more(t:Track){target=t;sheet="more"}
}

@Composable fun Root(app:Lingxi,p:MediaController){
 val ui=remember{Ui(app,p)}
 val scope=rememberCoroutineScope()
 val activity=LocalContext.current as MainActivity
 LaunchedEffect(activity.widgetRequest){
    when(activity.widgetRequest){
        Tide.QUEUE->{ui.zen=false;ui.sheet="queue"}
        Tide.OPEN->{
            val waiting=app.prefs.getString("queue","[]")?.let{it.length>2}==true
            if(waiting && ui.p.mediaItemCount==0)withTimeoutOrNull(3000){while(ui.p.mediaItemCount==0)delay(50)}
            ui.navigate(if(ui.p.mediaItemCount>0)"play" else "library")
        }
    }
    activity.widgetRequest=null
 }
 val density=LocalDensity.current
 val window=activity.window
 LaunchedEffect(window){if(Build.VERSION.SDK_INT>=30)window.attributes=window.attributes.apply{layoutInDisplayCutoutMode=android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS}}
 val dark=ui.page=="play"
 val select=rememberLauncherForActivityResult(MusicFiles()){uris->
    if(uris.isNotEmpty())scope.launch{
        val found=withContext(Dispatchers.IO){uris.mapNotNull{app.grant(it);runCatching{app.readTrack(it)}.getOrNull()}}
        if(found.isNotEmpty())ui.play(found.distinctBy{it.id}) else Transport.error.value="无法打开，请换一个本地文件"
    }
 }
 val folder=rememberLauncherForActivityResult(FolderGrantContract()){it?.let{u->
    app.grant(u);app.includeRoot(u.toString(),true);app.scanLibrary(u)
 }}
 val perm=rememberLauncherForActivityResult(RequestPermission()){if(it)app.scanLibrary(null) else Transport.error.value="未获媒体权限，仍可手选文件"}
 ui.pick={select.launch(arrayOf("audio/*","application/ogg","application/x-flac"))}
 ui.tree={folder.launch(null)}
 ui.scan={perm.launch(if(Build.VERSION.SDK_INT>=33)"android.permission.READ_MEDIA_AUDIO" else "android.permission.READ_EXTERNAL_STORAGE")}
 LaunchedEffect(app){
    app.fileIndex.await()
    if(!app.prefs.getBoolean("names5",false)){
        app.db.fixOldNames()
        app.prefs.edit().putBoolean("names5",true).apply()
    }
    app.repair(automatic=true)
    app.db.all().combine(app.blocked){rows,rules->rows to rows.filterNot{isBlocked(it.folder,rules)}}.collect{(rows,filtered)->ui.stored=rows;ui.all=filtered;ui.recentRows=withContext(Dispatchers.Default){filtered.sortedByDescending{it.played}}}
 }
 LaunchedEffect(app){app.db.lists().collect{ui.lists=it}}
 LaunchedEffect(activity,density){
    WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity).collect{info->
        val fold=info.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull()
        ui.hinge=if(fold!=null && fold.orientation==FoldingFeature.Orientation.HORIZONTAL && fold.state==FoldingFeature.State.HALF_OPENED)fold.bounds.centerY()/density.density else 0f
        ui.gap=max(20f,(fold?.bounds?.width()?:0)/density.density.takeIf{fold?.orientation==FoldingFeature.Orientation.VERTICAL}.let{it?:Float.MAX_VALUE})
    }
 }
 DisposableEffect(p){
    val listener=object:Player.Listener{override fun onEvents(player:Player,events:Player.Events){ui.revision++}}
    p.addListener(listener);onDispose{p.removeListener(listener)}
 }
 DisposableEffect(dark,Appearance.mode,ui.zen,ui.awake,ui.dim){
    val bars=androidx.core.view.WindowCompat.getInsetsController(window,window.decorView)
    bars.isAppearanceLightStatusBars=!Appearance.night;bars.isAppearanceLightNavigationBars=!Appearance.night
    val mask=androidx.core.view.WindowInsetsCompat.Type.systemBars()
    bars.systemBarsBehavior=androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    if(dark && ui.zen)bars.hide(mask) else bars.show(mask)
    if(dark && ui.awake)window.addFlags(128) else window.clearFlags(128)
    window.attributes=window.attributes.apply{screenBrightness=if(ui.zen && ui.dim).15f else -1f}
    onDispose{}
 }
 val cover=ui.current?.cover.orEmpty()
 LaunchedEffect(cover,ui.follow){
    ui.coverMatch=0
    if(ui.follow && cover.isNotBlank())ui.coverMatch=withContext(Dispatchers.IO){
        val bmp=android.graphics.BitmapFactory.decodeFile(cover+"160.jpg")?:return@withContext 0
        val px=IntArray(bmp.width*bmp.height)
        bmp.getPixels(px,0,bmp.width,0,0,bmp.width,bmp.height)
        ColorRules.nearest(px,app.themes)
    }
 }
 LaunchedEffect(ui.page){
    if(ui.page in listOf("play","home","partner")){
        var before=0L;var last=-1;var sampled=0L
        val cadence=MotionClock()
        var nextCheck=0L
        while(isActive)withFrameNanos{now->
            if(!Monitor.visible)return@withFrameNanos
            if(now>=nextCheck){
                cadence.refresh(window.decorView.display?.refreshRate?:60f,Diagnostics.emergency)
                nextCheck=now+1_000_000_000L
            }
            if(cadence.ready(now)){
                Diagnostics.motion(now,before,cadence.period)
                val dt=((now-before)/1e9f).coerceAtMost(.05f);before=now
                if(last!=Monitor.generation){last=Monitor.generation;if(!ui.loop)ui.lights.clear()}
                val data=if(p.isPlaying && !ui.loop)Monitor.live(p.currentPosition-ui.sync) else null
                ui.lights.step(dt,data,ui.loop,if(ui.follow)ui.coverMatch else ui.theme,ui.palettes,ui.gain)
                if(p.isPlaying && !ui.loop){
                    Diagnostics.attempts++
                    if(data!=null){Diagnostics.last=data;Diagnostics.matched++}
                }
                if(now-sampled>500000000){
                    sampled=now
                    Diagnostics.level=ui.lights.level
                    Diagnostics.peak=(0..95).maxOf{ui.lights.bar(it/95f)}
                    Diagnostics.theme=(if(ui.loop)"独立 · " else "音频 · ")+ui.palettes[if(ui.follow)ui.coverMatch else ui.theme].name
                    Diagnostics.spec=(0..2).joinToString("  "){i->
                        fun c(j:Int)=(ui.lights.colors[3*i+j]*255).roundToInt().coerceIn(0,255)
                        "#%02X%02X%02X".format(c(0),c(1),c(2))
                    }
                }
                ui.tap*=exp(-dt*5)
                ui.frame=now
            }
        }
    }
 }
 BackHandler(ui.page!="home" || ui.sheet!=""){ui.exit()}
 Box(Modifier.fillMaxSize().background(if(dark)Sea else Ice)){
 if(dark)Water(ui) else if(ui.page!="home")OceanBackdrop(ui)
 BoxWithConstraints(Modifier.fillMaxSize().then(if(dark)Modifier else Modifier.windowInsetsPadding(WindowInsets.safeDrawing))){
    val wide=maxWidth>=600.dp && ui.hinge==0f
    SideEffect{ui.wide=wide}
    when(ui.page){
        "play"->PlayerPage(ui,wide)
        "partner"->Partner(ui)
        "studio"->StudioPage(ui)
        else->Column(Modifier.fillMaxSize().imePadding()){
            Box(Modifier.weight(1f)){
                when(ui.page){
                    "home"->Home(ui,wide)
                    "settings"->Settings(ui)
                    "add"->Add(ui)
                    "equalizer"->EqualizerPage(ui)
                    else->Collection(ui)
                }
            }
            if(ui.page!="home" && ui.current!=null)Mini(ui)
            Dock(ui)
        }
    }
    QueueOverlay(ui)
    Dialogs(ui)
    ui.undone?.let{rule->
        LaunchedEffect(rule){delay(8500);ui.undone=null}
        Snackbar(Modifier.align(Alignment.BottomCenter).padding(horizontal=12.dp,vertical=18.dp),action={
            TextButton(onClick={app.setHidden(rule,false);ui.undone=null}){Text("撤销",color=Color(0xff95e8ff))}
        },containerColor=Depth,shape=round){Text("已屏蔽文件夹 · 文件已保留",color=White)}
    }
    val error=Transport.error.value
    if(error.isNotEmpty())Text(error,Modifier.align(Alignment.TopCenter).padding(12.dp).clip(round).background(Depth).clickable{Transport.error.value=""}.padding(16.dp),color=White)
 }
 }
}

@Composable fun Btn(icon:ImageVector,label:String,color:Color=Ink,action:()->Unit){
 IconButton(onClick=action){Icon(icon,label,tint=color,modifier=Modifier.size(23.dp))}
}
@Composable fun Label(s:String,size:Int=15,color:Color=Ink,bold:Boolean=false,mod:Modifier=Modifier){
 Text(s,mod,color,size.sp,fontWeight=if(bold)FontWeight.Bold else FontWeight.Normal,maxLines=1,overflow=TextOverflow.Ellipsis)
}
@Composable fun Heading(title:String,ui:Ui,extra:@Composable RowScope.()->Unit={}){
 Row(Modifier.fillMaxWidth().height(56.dp),verticalAlignment=Alignment.CenterVertically){
    Btn(I.ArrowBack,"返回"){ui.exit()};Label(title,21,Ink,true,Modifier.weight(1f));extra()
 }
}
