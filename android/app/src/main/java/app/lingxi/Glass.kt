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
import android.media.AudioManager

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
 return this.clip(shape).background(Brush.linearGradient(listOf(White.copy(.75f),White.copy(.39f)))).border(1.dp,White.copy(.68f),shape)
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
        Box(Modifier.offset{IntOffset(offset.roundToPx(),0)}.size(20.dp).shadow(2.dp,CircleShape).background(White,CircleShape))
    }
 }
}
@Composable fun Segments(labels:List<String>,selected:Int,action:(Int)->Unit){
 BoxWithConstraints(Modifier.fillMaxWidth().clip(CircleShape).background(Blue.copy(.075f)).padding(3.dp)){
    val width=maxWidth/labels.size
    val x by animateDpAsState(width*selected,tween(270),label="selection")
    if(selected>=0)Box(Modifier.offset{IntOffset(x.roundToPx(),0)}.width(width).height(37.dp).shadow(3.dp,CircleShape).background(White,CircleShape))
    Row{
        labels.forEachIndexed{i,s->Box(Modifier.width(width).height(37.dp).clip(CircleShape).clickable{action(i)},contentAlignment=Alignment.Center){
            Label(s,13,if(selected==i)Blue else Mist,selected==i)
        }}
    }
 }
}
@Composable fun Mode(ui:Ui){Segments(listOf("音乐联动","独立循环"),if(ui.loop)1 else 0){ui.source(it==1)}}
@Composable fun PetImage(ui:Ui,i:Int,mod:Modifier){
 val variant=i==1 && ui.dolphin
 val file=if(variant)"delfi-play.png" else listOf("lumi-play.webp","nami-play.webp","liora-play.png")[i]
 val bitmap=remember(file){ui.app.assets.open(file).use{android.graphics.BitmapFactory.decodeStream(it,null,
     android.graphics.BitmapFactory.Options().apply{if(variant || i==2)inSampleSize=2})!!.asImageBitmap()}}
 Image(bitmap,if(variant)"海豚" else listOf("水母","幼鲸","流光海马")[i],mod,contentScale=ContentScale.Fit)
}
@Composable fun Extras(ui:Ui){
 Toggle("游动与触摸回应",ui.playful){ui.playful=it;ui.prefs.edit().putBoolean("pet.playful",it).apply()}
 if(ui.pet==2)Toggle("随乐吐音符",ui.seaNotes){ui.seaNotes=it;ui.prefs.edit().putBoolean("liora.notes",it).apply()}
 Toggle("互动光点与气泡",ui.extras){ui.extras=it;ui.burst=0;ui.prefs.edit().putBoolean("pet.extras",it).apply()}
}
@Composable fun Settings(ui:Ui){
 val p=ui.p;val t=ui.current
 val rules by ui.app.blocked.collectAsState()
 var timer by remember{mutableIntStateOf(if(Transport.stopAfter)3 else if(Transport.sleepUntil>0)-1 else 4)}
 val manager=ui.app.getSystemService(AudioManager::class.java)
 val route=remember{manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map{it.productName.toString()}.distinct().joinToString()}
 Column(Modifier.fillMaxSize()){
    Heading("设置",ui)
    Column(Modifier.fillMaxWidth().padding(horizontal=17.dp).verticalScroll(ui.position("settings"))){
        Row(Modifier.fillMaxWidth().glass(25).clickable{ui.navigate("partner")}.background(Brush.horizontalGradient(listOf(Color(0x44b7f0ff),Color(0x559f9bf8)))).padding(start=18.dp,end=8.dp),verticalAlignment=Alignment.CenterVertically){
            Column(Modifier.weight(1f)){
                Label("音乐伙伴",19,Ink,true)
                Spacer(Modifier.height(6.dp))
                Label(listOf("水母 Lumi",if(ui.dolphin)"海豚 Delfi" else "幼鲸 Nami","流光海马 Liora")[ui.pet],14,Mist)
                Label(if(ui.follow)"封面匹配" else if(ui.theme==0)"自由配色" else ui.palettes[ui.theme].name,12,Blue)
            }
            PetImage(ui,ui.pet,Modifier.size(111.dp).padding(6.dp))
            Icon(I.ChevronRight,null,tint=Mist)
        }
        GroupTitle("律动与显示")
        Group{
            Spacer(Modifier.height(4.dp));Mode(ui)
            Extras(ui);Rule()
            Label("播放视图",15,Ink,false,Modifier.padding(vertical=9.dp))
            Segments(Scene.entries.map{it.title},ui.scene.ordinal){ui.show(Scene.entries[it])}
            Toggle("播放页常亮",ui.awake){ui.awake=it;ui.prefs.edit().putBoolean("awake",it).apply()}
            Rule();Toggle("沉浸时降低亮度",ui.dim){ui.dim=it;ui.prefs.edit().putBoolean("dim",it).apply()}
        }
        GroupTitle("歌词与译文")
        Group{
            Segments(listOf("霞鹜文楷","系统字体"),if(ui.pen)0 else 1){ui.pen=it==0;ui.prefs.edit().putBoolean("pen",ui.pen).apply()}
            Spacer(Modifier.height(8.dp))
            Toggle("自动补充中文译文",ui.chinese){ui.chinese=it;ui.prefs.edit().putBoolean("chinese",it).apply()}
            Rule()
            Toggle("仅用 Wi-Fi 下载翻译模型",ui.wifiTranslation){ui.wifiTranslation=it;ui.prefs.edit().putBoolean("wifiTranslation",it).apply()}
        }
        GroupTitle("睡眠定时")
        Group{
            Spacer(Modifier.height(3.dp))
            Segments(listOf("15 分","30 分","60 分","本曲","关闭"),timer){i->
                val v=listOf(15,30,60,-1,0)[i]
                Transport.stopAfter=v<0;Transport.sleepUntil=if(v>0)SystemClock.elapsedRealtime()+60000L*v else 0L;timer=i
            }
            if(timer!=4)Text("结束前 10 秒渐弱",color=Mist,fontSize=12.sp,modifier=Modifier.padding(top=6.dp))
        }
        GroupTitle("曲库管理")
        Option("导入音乐","选择音频、授权文件夹与扫描曲库",I.CreateNewFolder){ui.navigate("add")}
        Option("已屏蔽的文件夹",if(rules.isEmpty())"未屏蔽任何目录" else "共 "+rules.size+" 个，可随时恢复",I.FolderOff){ui.sheet="hidden"}
        Option("歌词与封面刮削","查看缺歌词的歌曲，逐首诊断或搜索",I.ManageSearch){ui.group="缺歌词";ui.search="";ui.navigate("library")}
        LocalCheck(ui)
        GroupTitle("音频与同步")
        Option("专业音频",if(Studio.active)"Float32 · 应用内处理" else "原音或待播放",I.Equalizer){ui.navigate("studio")}
        Group{
            TideRail("画面延迟",ui.sync.toFloat(),-250f,500f,if(ui.sync>0)"+${ui.sync} ms" else "${ui.sync} ms",0f,
                {ui.sync=(it/25).roundToInt()*25}){ui.prefs.edit().putInt("sync",ui.sync).apply()}
            Rule()
            var volume by remember{mutableFloatStateOf(Transport.userVolume)}
            TideRail("播放器音量",volume,0f,1f,"${(volume*100).roundToInt()}%",null,
                {volume=it;Transport.userVolume=it;p.volume=it}){ui.prefs.edit().putFloat("volume",volume).apply()}
        }
        Option("运行统计","帧预算与 PCM 分析",I.Speed){ui.sheet="stats"}
        GroupTitle("音频信号链")
        Group{
            val source=listOfNotNull(t?.file?.substringAfterLast('.')?.uppercase(),t?.sampleRate?.takeIf{it.isNotEmpty()}?.plus(" Hz"),t?.bits?.takeIf{it.isNotEmpty()}?.plus(" bit"),t?.rate?.takeIf{it>0}?.let{(it/1000).toString()+" kbps"}).joinToString(" · ")
            Text("源文件  "+source.ifEmpty{"未知"}+"\n解码端  "+Monitor.format+"\n系统混音 · 实际精度与重采样未知\n可用设备  "+route+"\nUSB 独占直出未启用",color=Mist,fontSize=13.sp,lineHeight=23.sp,modifier=Modifier.padding(vertical=6.dp))
        }
        Spacer(Modifier.height(18.dp))
    }
 }
}
