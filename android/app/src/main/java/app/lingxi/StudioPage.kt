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
import kotlin.math.*

@Composable fun StudioPage(ui:Ui){
 var pro by remember{mutableStateOf(Studio.enabled)}
 var eq by remember{mutableStateOf(Studio.eq)}
 var note by remember{mutableStateOf("")}
 val scope=rememberCoroutineScope()
 val importer=rememberLauncherForActivityResult(OpenDocument()){uri->
    if(uri!=null)scope.launch{
        runCatching{withContext(Dispatchers.IO){
            Eq.auto(ui.app.contentResolver.openInputStream(uri)!!.use{decodeText(it.bounded(256*1024))})
        }}.onSuccess{eq=it;pro=true;note="已读取参数，点击应用生效"}.onFailure{note="支持 1–24 个 PK、LSC 或 HSC 频段，需提供频率、增益与 Q 值"}
    }
 }
 val presets=listOf("平直" to Eq(),"人声" to Eq(listOf(Band(260.0,-1.8),Band(2400.0,2.8,.82)),-3.0),"低音" to Eq(listOf(Band(80.0,4.0,.75),Band(260.0,-1.0)),-4.0))
 Column(Modifier.fillMaxSize().padding(horizontal=16.dp)){
    Heading("专业音频",ui)
    Segments(listOf("原音","浮点处理"),if(pro)1 else 0){pro=it==1}

    LazyColumn(Modifier.weight(1f),state=ui.pageList("studio:"+pro,List(if(pro)eq.bands.size+2 else 0){it.toString()})){
        if(!pro)item{
            Spacer(Modifier.height(12.dp))
            Group{
                Label("原声输出",16,Ink,true)
                Curve(List(61){0.0},Modifier.fillMaxWidth().height(78.dp))
                Text("保留原曲动态，跳过均衡、压缩与声场处理。",fontSize=13.sp,color=Mist)
                Rule()
                Label("解码  ·  "+Monitor.format,13,Mist)
                Text("系统混音与硬件精度由当前输出设备决定。",fontSize=12.sp,color=Mist)
            }
        }else{
            item{
                EqualizerView(ui,eq){eq=it}
                Spacer(Modifier.height(9.dp))
                Group{
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Label("基础音色",14,Ink,true,Modifier.weight(1f))
                        TextButton(onClick={importer.launch(arrayOf("text/*","application/octet-stream"))}){Text("导入 AutoEQ")}
                    }
                    Segments(presets.map{it.first},presets.indexOfFirst{it.second==eq}){eq=presets[it].second}
                    TideRail("前级",eq.preamp.toFloat(),-30f,12f,"%+.1f dB".format(eq.preamp),0f,
                        {eq=eq.copy(preamp=round(it*10.0)/10)}){}
                    Rule()
                    Toggle("柔性限幅",eq.limit){eq=eq.copy(limit=it)}
                    Rule()
                    Label("ReplayGain",14,Ink,true,Modifier.padding(vertical=8.dp))
                    Segments(listOf("关闭","曲目","专辑"),eq.replay){eq=eq.copy(replay=it)}
                    if(eq.replay!=0)Label("缺少增益标签时保持原始电平",12,Mist,false,Modifier.padding(top=7.dp))
                }
            }
            itemsIndexed(eq.bands){i,band->
                fun set(next:Band){eq=eq.copy(bands=eq.bands.toMutableList().apply{set(i,next)})}
                Column(Modifier.padding(vertical=5.dp).glass(21).padding(horizontal=14.dp)){
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Label("%.0f Hz    %+.1f dB    Q %.2f".format(band.hz,band.gain,band.q),14,Ink,true,Modifier.weight(1f))
                        Btn(I.Delete,"删除频段"){eq=eq.copy(bands=eq.bands.toMutableList().apply{removeAt(i)})}
                    }
                    Segments(ShapeEQ.entries.map{it.label},band.shape.ordinal){set(band.copy(shape=ShapeEQ.entries[it]))}
                    TideRail("中心频率",ln(band.hz).toFloat(),ln(10f),ln(22000f),"%.0f Hz".format(band.hz),null,
                        {set(band.copy(hz=exp(it.toDouble()).coerceIn(10.0,22000.0)))}){}
                    TideRail("增益",band.gain.toFloat(),-24f,24f,"%+.1f dB".format(band.gain),0f,
                        {set(band.copy(gain=round(it*10.0)/10))}){}
                    TideRail("带宽 · Q",ln(band.q).toFloat(),ln(.1f),ln(30f),"%.2f".format(band.q),0f,
                        {set(band.copy(q=exp(it.toDouble()).coerceIn(.1,30.0)))}){}
                }
            }
            if(eq.bands.size<24)item{Option("添加频段",icon=I.Add){eq=eq.copy(bands=eq.bands+Band(1000.0,0.0))}}
        }
    }
    if(note.isNotEmpty())Text(note,color=Ink)
    Box(Modifier.padding(vertical=8.dp).fillMaxWidth().height(46.dp).clip(CircleShape).background(currentInk).clickable{
        ui.applyAudio(eq,pro)
        ui.prefs.edit().putBoolean("pro",pro).putString("eq",eq.encode()).apply()
        if(eq.graphic())ui.prefs.edit().putString("graphic",eq.encode()).putString("graphic.name","自定义").apply()
        ui.exit()
    },contentAlignment=Alignment.Center){Label("应用",15,White,true)}
 }
}

@Composable private fun EqualizerView(ui:Ui,eq:Eq,apply:(Eq)->Unit){
 val points=remember(eq){eq.responsePlot()}
 val peak=points.maxOrNull()?:0.0
 val prefix="user.eq."
 var names by remember{mutableStateOf(ui.prefs.all.keys.filter{it.startsWith(prefix)}.map{it.removePrefix(prefix)}.sorted())}
 var input by rememberSaveable{mutableStateOf("")}
 var naming by remember{mutableStateOf(false)}
 var removing by remember{mutableStateOf("")}
 Column(Modifier.padding(top=12.dp).fillMaxWidth().glass(23).padding(14.dp)){
    Row(verticalAlignment=Alignment.CenterVertically){
        Label("频响预览",16,Ink,true,Modifier.weight(1f))
        Label("峰值  %+.1f dB".format(peak),13,if(peak>.05)Color(0xffb05a55) else Blue,true)
    }
    Curve(points,Modifier.padding(vertical=12.dp).fillMaxWidth().height(92.dp))
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
        listOf("20 Hz","200 Hz","2 kHz","20 kHz").forEach{Label(it,11,Mist)}
    }
    Rule()
    Row(verticalAlignment=Alignment.CenterVertically){
        Label("48 kHz 参考 · 限幅前",11,Mist,false,Modifier.weight(1f))
        if(peak>.05)TextButton(onClick={apply(eq.copy(preamp=(eq.preamp-peak-.6).coerceAtLeast(-30.0)))}){Text("预留余量")}
        else Label("Float32",12,Blue,true)
    }
 }
 Spacer(Modifier.height(9.dp))
 Group{
 Label("耳机配置",14,Ink,true)
 Row(Modifier.horizontalScroll(ui.position("profiles")),verticalAlignment=Alignment.CenterVertically){
    TextButton(onClick={naming=!naming;removing=""}){Text(if(naming)"取消" else "＋ 保存配置")}
    names.forEach{name->
        TextButton(onClick={apply(Eq.decode(ui.prefs.getString(prefix+name,"").orEmpty()));input=name;removing=""}){Text(name)}
        Btn(I.Close,"移除 "+name,Mist){removing=name;naming=false}
    }
 }
 if(naming){
    OutlinedTextField(input,{input=it.take(28)},Modifier.fillMaxWidth(),singleLine=true,shape=round,label={Text("耳机或场景名")})
    val name=input.trim()
    TextButton(enabled=name.isNotEmpty(),onClick={
        ui.prefs.edit().putString(prefix+name,eq.encode()).apply()
        names=(names+name).distinct().sorted();naming=false;input=""
    }){Text(if(name in names)"确认覆盖同名配置" else "保存当前参数")}
 }
 if(removing.isNotEmpty())Row{
    TextButton(onClick={ui.prefs.edit().remove(prefix+removing).apply();names=names-removing;removing=""}){Text("确认移除 "+removing)}
    TextButton(onClick={removing=""}){Text("取消")}
 }
 }
}
