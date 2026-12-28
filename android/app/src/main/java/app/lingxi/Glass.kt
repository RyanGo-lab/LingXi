package app.lingxi

import android.net.Uri
import android.os.*
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import kotlin.math.*

import androidx.compose.ui.graphics.drawscope.Stroke

@Composable fun Frost(){
 Canvas(Modifier.fillMaxSize()){
    val w=size.width;val h=size.height
    fun mist(x:Float,y:Float,r:Float,c:Color){
        val p=Offset(w*x,h*y)
        drawCircle(Brush.radialGradient(listOf(c,c.copy(0f)),p,r),r,p)
    }
    mist(.68f,.08f,w*.68f,White.copy(.57f))
    mist(.92f,.4f,w*.75f,Color(0xffb4aafa).copy(.32f))
    mist(.07f,.9f,w*.85f,Color(0xffa7e7ff).copy(.44f))
    for(i in 0..5){
        val p=Path().apply{moveTo(0f,h*.4f+i*13*density);cubicTo(w*.43f,h*.21f+i*25*density,w*.75f,h*.68f-i*22*density,w,h*.28f+i*16*density)}
        drawPath(p,White.copy(.135f),style=Stroke(.7f*density))
    }
 }
}
fun Modifier.glass(radius:Int=22):Modifier{
 val shape=RoundedCornerShape(radius.dp)
 return this.clip(shape).background(Brush.linearGradient(listOf(if(Appearance.night)Snow.copy(.84f) else Color(0xaac4e3ef),if(Appearance.night)Snow.copy(.49f) else Color(0x88a6cfe0)))).border(1.dp,if(Appearance.night)Mist.copy(.21f) else Color(0x6198c8dc),shape)
}
@Composable fun Group(content:@Composable ColumnScope.()->Unit){
 Column(Modifier.fillMaxWidth().glass().padding(15.dp,8.dp),content=content)
}
@Composable fun Rule(){HorizontalDivider(Modifier.padding(vertical=3.dp),color=Mist.copy(.12f))}
@Composable fun GroupTitle(title:String){
 Text(title,Modifier.padding(start=7.dp,top=20.dp,bottom=8.dp),fontSize=13.sp,fontWeight=FontWeight.SemiBold,color=Mist,letterSpacing=1.2.sp)
}
@Composable fun Toggle(label:String,on:Boolean,click:(Boolean)->Unit){
 val interaction=remember{MutableInteractionSource()}
 Row(Modifier.fillMaxWidth().heightIn(min=48.dp)
     .clickable(interactionSource=interaction,indication=null){click(!on)},
     verticalAlignment=Alignment.CenterVertically){
    Label(label,15,Ink,false,Modifier.weight(1f))
    val offset by animateDpAsState(if(on)18.dp else 0.dp,spring(dampingRatio=0.78f,stiffness=520f),label="switch")
    val trackColor by animateColorAsState(if(on)Blue else Mist.copy(.24f),tween(180,easing=FastOutSlowInEasing),label="switchTrack")
    Box(Modifier.size(44.dp,26.dp).clip(CircleShape).background(trackColor).padding(3.dp)){
        Box(Modifier.offset{IntOffset(offset.roundToPx(),0)}.size(20.dp).shadow(2.dp,CircleShape).background(if(!Appearance.night)Color(0xffd5eef7) else if(on)Depth else Pearl,CircleShape))
    }
 }
}
@Composable fun Segments(labels:List<String>,selected:Int,action:(Int)->Unit){
    val shape=RoundedCornerShape(12.dp)
    BoxWithConstraints(Modifier.fillMaxWidth().clip(shape).background(Mist.copy(.105f)).padding(3.dp)){
        val width=maxWidth/labels.size
        val x by animateDpAsState(width*selected,spring(.91f,520f),label="choice")
        if(selected>=0)Box(Modifier.offset{IntOffset(x.roundToPx(),0)}.width(width).height(39.dp)
            .background(if(Appearance.night)Color(0xff244666) else Color(0xbb86c2dc),RoundedCornerShape(10.dp)))
        Row{
            labels.forEachIndexed{i,s->
                Box(Modifier.width(width).height(39.dp).clip(shape).clickable{action(i)},contentAlignment=Alignment.Center){
                    Label(s,if(width<60.dp)12 else 13,if(i==selected && !Appearance.night)Color(0xff0b4166) else if(i==selected)Blue else Mist,i==selected)
                }
            }
        }
    }
}
@Composable fun Mode(ui:Ui){Segments(listOf("音乐联动","独立循环"),if(ui.loop)1 else 0){ui.source(it==1)}}
@Composable fun PetImage(ui:Ui,i:Int,mod:Modifier,dolphin:Boolean=ui.dolphin){
 val variant=i==1 && dolphin
 val file=if(variant)"delfi-play.png" else listOf("lumi-play.webp","nami-play.webp","liora-play.png")[i]
 val bitmap by key(file){produceState(thumbs.get(file)){
    if(value==null)value=withContext(Dispatchers.IO){
        ui.app.assets.open(file).use{
            android.graphics.BitmapFactory.decodeStream(it,null,
                android.graphics.BitmapFactory.Options().apply{inSampleSize=if(variant || i==2)4 else 2})
                ?.asImageBitmap()?.also{thumbs.put(file,it)}
        }
    }
 }}
 Box(mod){bitmap?.let{Image(it,if(variant)"海豚" else listOf("水母","幼鲸","流光海马")[i],Modifier.fillMaxSize(),contentScale=ContentScale.Fit)}}
}
private val thumbs=android.util.LruCache<String,ImageBitmap>(4)
@Composable fun Extras(ui:Ui){
 Toggle("触摸回应与播放页游动",ui.playful){ui.playful=it;ui.prefs.edit().putBoolean("pet.playful",it).apply()}
 Toggle("两侧频谱",ui.sideBars){ui.sideBars=it;ui.prefs.edit().putBoolean("pet.bars",it).apply()}
 Toggle("漂浮音符",ui.seaNotes){ui.seaNotes=it;ui.prefs.edit().putBoolean("liora.notes",it).apply()}
 Toggle("环境光影",ui.ambient){ui.ambient=it;ui.prefs.edit().putBoolean("pet.ambient",it).apply()}
 Toggle("互动光点与气泡",ui.extras){ui.extras=it;ui.burst=0;ui.prefs.edit().putBoolean("pet.extras",it).apply()}
}
@Composable fun FoldRow(title:String,symbol:ImageVector,content:@Composable ColumnScope.()->Unit){
 var open by rememberSaveable{mutableStateOf(false)}
 FoldHeader(title,symbol,open){open=!open}
 if(open){
    Column(Modifier.fillMaxWidth().padding(start=5.dp,end=5.dp,bottom=12.dp),content=content)
 }
}

@Composable internal fun FoldHeader(title:String,symbol:ImageVector,open:Boolean,toggle:()->Unit){
 val angle by animateFloatAsState(if(open)90f else 0f,tween(210),label="section")
 Rule()
 Row(Modifier.fillMaxWidth().clickable(onClick=toggle).heightIn(min=52.dp),verticalAlignment=Alignment.CenterVertically){
    Icon(symbol,null,Modifier.size(21.dp),tint=Blue)
    Label(title,16,Ink,true,Modifier.weight(1f).padding(start=13.dp))
    Icon(I.ChevronRight,if(open)"收起" else "展开",Modifier.graphicsLayer{rotationZ=angle},tint=Mist)
 }
}
@Composable private fun Daylight(ui:Ui,dismiss:()->Unit={}){
 val slide by animateFloatAsState(Appearance.mode.toFloat(),tween(330),label="tides")
 BoxWithConstraints(Modifier.fillMaxWidth().padding(bottom=6.dp)){
    val item=maxWidth/3
    Row{
        listOf("初汐","浅海","深海").forEachIndexed{i,name->
            val selected=i==Appearance.mode
            val c=if(selected)Blue else Mist
            Row(Modifier.width(item).height(52.dp).clickable{
                Appearance.select(ui,i);dismiss()
            },horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically){
                Icon(when(i){0->I.Waves;1->I.WbSunny;else->I.DarkMode},null,Modifier.size(18.dp),tint=c)
                Label(name,14,c,selected,Modifier.padding(start=6.dp))
            }
        }
    }
    Box(Modifier.align(Alignment.BottomStart).offset{IntOffset((item.toPx()*(slide+.24f)).roundToInt(),0)}
        .width(item*.52f).height(2.dp).background(Brush.horizontalGradient(listOf(Color(0xff34d7e4),Blue,Color(0xff957dfa))),CircleShape))
 }
}
@Composable private fun PreferenceSection(name:String,content:@Composable ColumnScope.()->Unit){
 Column(Modifier.fillMaxWidth()){
    HorizontalDivider(Modifier.padding(top=5.dp),color=Mist.copy(.17f))
    Label(name,15,Mist,true,Modifier.padding(top=15.dp,bottom=10.dp))
    content()
    Spacer(Modifier.height(9.dp))
 }
}
@Composable fun Settings(ui:Ui){
 val p=ui.p;val t=ui.current
 val rules by ui.app.blocked.collectAsState()
 var timer by remember{mutableIntStateOf(if(Transport.stopAfter)3 else if(Transport.sleepUntil>0)-1 else 4)}
 Column(Modifier.fillMaxSize()){
    Column(Modifier.fillMaxWidth().verticalScroll(ui.position("coast-settings"))){
        Box(Modifier.fillMaxWidth().height(145.dp)){
          Column(Modifier.fillMaxSize().padding(horizontal=20.dp)){
          Label("设置",26,Ink,true,Modifier.padding(top=12.dp))
          Row(Modifier.fillMaxWidth().weight(1f).clickable{ui.navigate("partner")},verticalAlignment=Alignment.CenterVertically){
            Column(Modifier.weight(1f)){
                Label("音乐伙伴",17,Ink,true)
                Spacer(Modifier.height(6.dp))
                Label(listOf("水母 Lumi",if(ui.dolphin)"海豚 Delfi" else "幼鲸 Nami","流光海马 Liora")[ui.pet],14,Mist)
                
            }
            PetImage(ui,ui.pet,Modifier.size(104.dp))
            Icon(I.ChevronRight,null,tint=Mist)
          }
          }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal=21.dp)){
        Daylight(ui)
        FoldRow("互动与场景",I.GraphicEq){
            Mode(ui)
            Spacer(Modifier.height(6.dp))
            Extras(ui)
        }
        PreferenceSection("播放视图"){
            Segments(Scene.entries.map{it.title},ui.scene.ordinal){ui.show(Scene.entries[it])}
            Toggle("播放页常亮",ui.awake){ui.awake=it;ui.prefs.edit().putBoolean("awake",it).apply()}
            Toggle("沉浸时降低亮度",ui.dim){ui.dim=it;ui.prefs.edit().putBoolean("dim",it).apply()}
        }
        FoldRow("锁屏与通知",I.NotificationsNone){
            var media by remember{mutableStateOf(ui.prefs.getBoolean(SHOW_MEDIA,false))}
            var lock by remember{mutableStateOf(media && ui.prefs.getBoolean(SHOW_LOCK,false))}
            Toggle("通知显示歌曲与封面",media){on->
                media=on
                if(!on)lock=false
                ui.prefs.edit().putBoolean(SHOW_MEDIA,media).putBoolean(SHOW_LOCK,lock).apply()
            }
            Toggle("锁屏播放器",lock){on->
                lock=on
                if(on)media=true
                ui.prefs.edit().putBoolean(SHOW_MEDIA,media).putBoolean(SHOW_LOCK,lock).apply()
            }
            Text("关闭后隐藏当前歌曲资料，系统仍可能显示播放控制。锁屏卡片和胶囊样式由手机系统决定。",color=Mist,fontSize=12.sp,lineHeight=18.sp)
        }
        PreferenceSection("睡眠定时"){
            Spacer(Modifier.height(3.dp))
            Segments(listOf("15 分","30 分","60 分","本曲","关闭"),timer){i->
                val v=listOf(15,30,60,-1,0)[i]
                Transport.stopAfter=v<0;Transport.sleepUntil=if(v>0)SystemClock.elapsedRealtime()+60000L*v else 0L;timer=i
            }
            if(timer!=4)Text(if(timer<0)"定时中 · 结束前 10 秒渐弱" else "结束前 10 秒渐弱",color=Mist,fontSize=12.sp,modifier=Modifier.padding(top=6.dp))
        }
        PreferenceSection("歌词与译文"){
            Segments(listOf("霞鹜文楷","系统字体"),if(ui.pen)0 else 1){ui.pen=it==0;ui.prefs.edit().putBoolean("pen",ui.pen).apply()}
            Spacer(Modifier.height(8.dp))
            Toggle("缺少译文时使用本机翻译",ui.chinese){ui.chinese=it;ui.prefs.edit().putBoolean("chinese",it).apply()}
            Toggle("仅在 Wi-Fi 下下载译文模型",ui.wifiTranslation){ui.wifiTranslation=it;ui.prefs.edit().putBoolean("wifiTranslation",it).apply()}
        }
        PreferenceSection("曲库管理"){
        Option("导入音乐","选择音频、授权文件夹与扫描曲库",I.CreateNewFolder){ui.navigate("add")}
        Option("已屏蔽的文件夹",if(rules.isEmpty())"未屏蔽任何目录" else "共 "+rules.size+" 个，可随时恢复",I.FolderOff){ui.sheet="hidden"}
        Option("一键刮削","补齐封面与歌词，核对未匹配歌曲",I.ManageSearch){
            ui.scrapeIds=ui.all.map{it.id}.distinct();ui.scrapeKind="全部";ui.sheet="batchScrape"
        }
        Option("迁移与备份","歌单、收藏和常用设置",I.Sync){ui.sheet="portable"}
        LocalCheck(ui)
        }
        PreferenceSection("音频与同步"){
        Option("专业音频",if(Studio.active)"Float32 · 应用内处理" else "原音或待播放",I.Equalizer){ui.navigate("studio")}
            TideRail("画面延迟",ui.sync.toFloat(),-250f,500f,if(ui.sync>0)"+${ui.sync} ms" else "${ui.sync} ms",0f,
                {ui.sync=(it/25).roundToInt()*25},guard=true){ui.prefs.edit().putInt("sync",ui.sync).apply()}
            Rule()
            var volume by remember{mutableFloatStateOf(Transport.userVolume)}
            TideRail("播放器音量",volume,0f,1f,"${(volume*100).roundToInt()}%",null,
                {volume=it;Transport.userVolume=it;Transport.level(p,it)},guard=true){ui.prefs.edit().putFloat("volume",volume).apply()}
        Option("运行统计","帧预算与 PCM 分析",I.Speed){ui.sheet="stats"}
        }
        PreferenceSection("音频信号链"){
            val source=listOfNotNull(t?.file?.substringAfterLast('.')?.uppercase(),t?.sampleRate?.takeIf{it.isNotEmpty()}?.plus(" Hz"),t?.bits?.takeIf{it.isNotEmpty()}?.plus(" bit"),t?.rate?.takeIf{it>0}?.let{(it/1000).toString()+" kbps"}).joinToString(" · ")
            SignalStatus("源文件  "+source.ifEmpty{"未知"}+"\n")
        }
        TextButton(onClick={ui.sheet="printLookup"}){Text("高级 · 指纹补查",color=Mist,fontSize=13.sp)}
        Spacer(Modifier.height(28.dp))
        }
    }
 }
}

