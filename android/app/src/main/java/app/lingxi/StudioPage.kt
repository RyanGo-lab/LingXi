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
 val revision=AudioPath.revision.intValue
 var eq by remember(revision){mutableStateOf(Studio.eq)}
 var mode by remember{mutableStateOf(OutputPolicy.mode)}
 var speed by remember{mutableFloatStateOf(AudioPath.speed)}
 var blend by remember{mutableStateOf(Studio.overlap)}
 var expanded by rememberSaveable{mutableStateOf(false)}
 var bind by remember(revision){mutableStateOf(AudioPath.bound)}
 val key=AudioPath.key
 val song=ui.current
 var songBind by remember(revision,song?.id){mutableStateOf(AudioPath.songBound)}
 var note by remember{mutableStateOf("")}
 val scope=rememberCoroutineScope()
 val importer=rememberLauncherForActivityResult(OpenDocument()){uri->
    if(uri!=null)scope.launch{
        runCatching{withContext(Dispatchers.IO){
            Eq.auto(ui.app.contentResolver.openInputStream(uri)!!.use{decodeText(it.bounded(256*1024))})
        }}.onSuccess{eq=it;pro=true;note="已读取参数，点击应用生效"}.onFailure{note="支持 1–64 个频段，需提供频率、Q 值及适用的增益"}
    }
 }
 val presets=listOf("平直" to Eq(),"人声" to Eq(listOf(Band(260.0,-1.8),Band(2400.0,2.8,.82)),-3.0),"低音" to Eq(listOf(Band(80.0,4.0,.75),Band(260.0,-1.0)),-4.0))
 Column(Modifier.fillMaxSize().padding(horizontal=16.dp)){
    Heading("专业音频",ui)
    Segments(listOf("原音","浮点处理"),if(pro)1 else 0){pro=it==1}

    LazyColumn(Modifier.weight(1f),state=ui.pageList("studio:"+pro,List(if(pro)eq.bands.size+3 else 2){it.toString()})){
        item{
            Option("输出与设备",if(expanded)"收起" else listOf("自动","浮点优先","兼容")[mode.ordinal]+" · "+speed+"×"){expanded=!expanded}
            if(expanded)Group{
                SignalStatus(devicePrefs=ui.prefs)
                Rule()
                Label("输出格式",14,Ink,true,Modifier.padding(vertical=8.dp))
                Segments(listOf("自动","浮点优先","兼容"),mode.ordinal){mode=Precision.entries[it]}
                Text("自动保留高精度音源。变速或修剪首尾时使用 16 位。遇到杂音可选兼容。",fontSize=12.sp,color=Mist)
                TideRail("速度",speed,.5f,2f,"%.2f×".format(speed),1f,
                    {speed=(it*20).roundToInt()/20f}){}
                Rule()
                if(pro)Toggle("曲间交叉淡化 · 2 秒",blend){blend=it}
                if(song!=null){
                    Toggle("为本曲单独保存调音",songBind){songBind=it}
                }
                if(songBind)Label("本曲优先于设备配置，关闭后恢复原配置",12,Mist)
                else if(key.isNotEmpty() && !AudioPath.songBound){
                    Toggle("为当前设备单独保存调音",bind){bind=it}
                    Text(AudioPath.device+" · 同型号共用，关闭后恢复通用配置",fontSize=12.sp,color=Mist)
                }else if(!AudioPath.songBound)Label("播放后可绑定设备调音",12,Mist)
            }
        }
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
                EqualizerView(ui,eq,songBind || bind){eq=it}
                Spacer(Modifier.height(9.dp))
                Group{
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Label("基础音色",14,Ink,true,Modifier.weight(1f))
                        TextButton(onClick={importer.launch(arrayOf("text/*","application/octet-stream"))}){Text("导入 AutoEQ")}
                    }
                    Segments(presets.map{it.first},presets.indexOfFirst{it.second==eq}){eq=presets[it].second}
                    var choose by remember{mutableStateOf(false)}
                    var count by remember{mutableIntStateOf(0)}
                    if(count!=0)AlertDialog(onDismissRequest={count=0},containerColor=Snow,
                        title={Text("重建频段",color=Ink)},
                        text={Column{
                            Text("$count 段 · 替换当前编辑的频段和前级",color=Ink)
                            Slider(value=count.toFloat(),onValueChange={count=it.roundToInt()},
                                valueRange=5f..32f,steps=26)
                        }},
                        confirmButton={TextButton(onClick={
                            eq=eq.copy(bands=isoBands(count),preamp=0.0,style="")
                            count=0
                        }){Text("重建",color=Blue)}},
                        dismissButton={TextButton(onClick={count=0}){Text("取消",color=Mist)}})
                    Box{
                        TextButton(onClick={choose=true}){Text("重建频段  ·  "+eq.bands.size+" / 64  ▾")}
                        DropdownMenu(expanded=choose,onDismissRequest={choose=false}){
                            listOf(10,15,31).forEach{n->
                                DropdownMenuItem(text={Text("重置为 $n 段平直曲线")},onClick={
                                    eq=eq.copy(bands=isoBands(n),preamp=0.0,style="");choose=false
                                })
                            }
                            DropdownMenuItem(text={Text("自选 5–32 段")},onClick={
                                count=eq.bands.size.coerceIn(5,32)
                                choose=false
                            })
                        }
                    }
                    TideRail("前级",eq.preamp.toFloat(),-30f,12f,"%+.1f dB".format(eq.preamp),0f,
                        {eq=eq.copy(preamp=round(it*10.0)/10)}){}
                    Rule()
                    Toggle("柔性限幅",eq.limit){eq=eq.copy(limit=it)}
                    Rule()
                    val scanner=ui.app.levels
                    val running by scanner.running.collectAsState()
                    val info by scanner.status.collectAsState()
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Label("ReplayGain",14,Ink,true,Modifier.weight(1f))
                        TextButton(onClick={scanner.toggle()}){Text(if(running)"停止分析" else "分析曲库响度",color=Blue)}
                    }
                    if(info.isNotEmpty())Label(info,12,Mist)
                    Segments(listOf("关闭","曲目","专辑"),eq.replay){eq=eq.copy(replay=it)}
                    if(eq.replay!=0)Label(if(eq.replay==1 && eq.style!="instrument")"优先使用曲目标签或整曲分析，缺失时实时调节" else "缺少增益标签时保持原始电平",12,Mist,false,Modifier.padding(top=7.dp))
                }
            }
            itemsIndexed(eq.bands){i,band->
                fun set(next:Band){eq=eq.copy(bands=eq.bands.toMutableList().apply{set(i,next)})}
                Column(Modifier.padding(vertical=5.dp).glass(21).padding(horizontal=14.dp)){
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Label("%.0f Hz    %+.1f dB    Q %.2f".format(band.hz,band.gain,band.q),14,Ink,true,Modifier.weight(1f))
                        Btn(I.Delete,"删除频段"){eq=eq.copy(bands=eq.bands.toMutableList().apply{removeAt(i)})}
                    }
                    Row(verticalAlignment=Alignment.CenterVertically){
                        var menu by remember{mutableStateOf(false)}
                        Box{
                            TextButton(onClick={menu=true}){Text(band.shape.label+" ▾")}
                            DropdownMenu(expanded=menu,onDismissRequest={menu=false}){
                                ShapeEQ.entries.forEach{shape->
                                    DropdownMenuItem(text={Text(shape.label)},onClick={
                                        menu=false;set(band.copy(shape=shape,gain=if(shape.hasGain)band.gain else 0.0))
                                    })
                                }
                            }
                        }
                        Box(Modifier.weight(1f)){
                            Segments(listOf("双声道","左","右"),band.channel){set(band.copy(channel=it))}
                        }
                    }
                    TideRail("中心频率",ln(band.hz).toFloat(),ln(10f),ln(22000f),"%.0f Hz".format(band.hz),null,
                        {set(band.copy(hz=exp(it.toDouble()).coerceIn(10.0,22000.0)))}){}
                    if(band.shape.hasGain)TideRail("增益",band.gain.toFloat(),-24f,24f,"%+.1f dB".format(band.gain),0f,
                        {set(band.copy(gain=round(it*10.0)/10))}){}
                    TideRail("带宽 · Q",ln(band.q).toFloat(),ln(.1f),ln(30f),"%.2f".format(band.q),0f,
                        {set(band.copy(q=exp(it.toDouble()).coerceIn(.1,30.0)))}){}
                }
            }
            if(eq.bands.size<64)item{Option("添加频段",icon=I.Add){eq=eq.copy(bands=eq.bands+Band(1000.0,0.0))}}
        }
    }
    if(note.isNotEmpty())Text(note,color=Ink)
    Box(Modifier.padding(vertical=8.dp).fillMaxWidth().height(46.dp).clip(CircleShape).background(currentInk).clickable{
        if(key!=AudioPath.key)return@clickable
        if(songBind!=AudioPath.songBound){
            if(songBind && (song==null || AudioPath.songKey!="song.eq."+song.id))return@clickable
            if(!songBind){
                ui.prefs.edit().remove(AudioPath.songKey).apply()
                eq=Eq.decode(ui.prefs.getString(if(AudioPath.bound)key else "eq","").orEmpty())
            }
            AudioPath.songBound=songBind
        }else if(!songBind && key.isNotEmpty() && bind!=AudioPath.bound){
            if(!bind){
                ui.prefs.edit().remove(key).apply()
                eq=Eq.decode(ui.prefs.getString("eq","").orEmpty())
            }
            AudioPath.bound=bind
        }
        val reload=OutputPolicy.mode!=mode || AudioPath.speed!=speed || OutputPolicy.recovery
        Studio.overlap=blend
        OutputPolicy.mode=mode;AudioPath.speed=speed
        OutputPolicy.normalSpeed=speed==1f
        OutputPolicy.recovery=false
        eq=eq.forEditor()
        ui.applyAudio(eq,pro,reload)
        ui.prefs.edit().putBoolean("pro",pro).putBoolean("pcm.blend",blend).putInt("pcm.mode",mode.ordinal).putFloat("pcm.speed",speed).apply()
        if(eq.graphic())ui.prefs.edit().putString("graphic",eq.encode()).putString("graphic.name",eq.stockStyle?.title?:"自定义").apply()
        ui.exit()
    },contentAlignment=Alignment.Center){Label("应用",15,White,true)}
 }
}

@Composable private fun EqualizerView(ui:Ui,eq:Eq,bound:Boolean,apply:(Eq)->Unit){
 val rate=Monitor.graphRate.intValue
 val route=remember(bound,AudioPath.responseRevision.intValue){AudioPath.effectiveRoute(bound)}
 val preview=remember(eq,route){route.tailor(eq.forEditor())}
 val points=remember(preview,rate){preview.responsePlot(rate)}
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
        Label("${Monitor.sampleRate} Hz · 限幅前",11,Mist,false,Modifier.weight(1f))
        TextButton(onClick={apply(route.withHeadroom(eq.forEditor(),rate))}){Text("一键留余量")}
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
        ui.prefs.edit().putString(prefix+name,eq.forEditor().encode()).apply()
        names=(names+name).distinct().sorted();naming=false;input=""
    }){Text(if(name in names)"确认覆盖同名配置" else "保存当前参数")}
 }
 if(removing.isNotEmpty())Row{
    TextButton(onClick={ui.prefs.edit().remove(prefix+removing).apply();names=names-removing;removing=""}){Text("确认移除 "+removing)}
    TextButton(onClick={removing=""}){Text("取消")}
 }
 }
}

@Composable internal fun SignalStatus(prefix:String="",devicePrefs:android.content.SharedPreferences?=null){
    val id=remember(AudioPath.revision.intValue){AudioPath.key}
    val interactive=devicePrefs!=null && AudioPath.route.bluetooth!=null && id.isNotEmpty()
    var choose by remember(id){mutableStateOf(false)}
    var status by remember(id,interactive,AudioPath.responseRevision.intValue){
        mutableStateOf(AudioPath.summary(interactive))
    }
    LaunchedEffect(id,interactive,AudioPath.responseRevision.intValue){
        while(isActive){delay(650);status=AudioPath.summary(interactive)}
    }
    val tap=if(interactive)Modifier.clickable(onClickLabel="选择蓝牙设备类型"){choose=true} else Modifier
    Text(prefix+status,color=Mist,fontSize=13.sp,lineHeight=22.sp,modifier=tap.padding(vertical=6.dp))
    if(choose && interactive && devicePrefs!=null && id==AudioPath.key){
        AlertDialog(onDismissRequest={choose=false},containerColor=Snow,
            title={Text("蓝牙设备类型",color=Ink)},
            text={Column(Modifier.verticalScroll(rememberScrollState())){
                Text(AudioPath.device.substringAfter(" · ")+" · 同名设备共用，选择后立即生效",fontSize=13.sp,color=Mist)
                BluetoothUse.entries.forEach{use->
                    Row(Modifier.fillMaxWidth().heightIn(min=46.dp).clickable{
                        AudioPath.select(devicePrefs,id,use)
                        choose=false
                    },verticalAlignment=Alignment.CenterVertically){
                        val current=use==AudioPath.requested
                        Text(use.title,color=if(current)Blue else Ink,modifier=Modifier.weight(1f))
                        if(current)Icon(Icons.Rounded.Check,"已选",tint=Blue)
                    }
                }
            }},
            confirmButton={TextButton(onClick={choose=false}){Text("关闭",color=Blue)}})
    }
}
