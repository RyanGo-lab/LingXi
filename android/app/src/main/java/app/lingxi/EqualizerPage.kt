package app.lingxi

import android.net.Uri
import android.os.*
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.*
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.layout.onSizeChanged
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
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.lerp

internal fun Ui.applyAudio(next:Eq,on:Boolean){
    val reload=on!=Studio.enabled
    Studio.eq=next;Studio.enabled=on
    val t=current
    val gain=when(next.replay){1->t?.trackGain;2->t?.albumGain;else->null}
    Studio.replayDb=if(gain==null)0.0 else minOf(gain.toDouble(),t?.peak?.takeIf{it>0}?.let{-20*log10(it.toDouble())}?:12.0)
    if(reload && p.mediaItemCount>0){
        val keep=p.playWhenReady;val pos=p.currentPosition
        p.pause();p.stop();p.seekTo(pos);p.prepare();if(keep)p.play()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable fun EqualizerPage(ui:Ui){
    val prefs=ui.prefs
    var eq by remember{mutableStateOf(Studio.eq.takeIf{it.graphic()}?:Eq.decode(prefs.getString("graphic","").orEmpty())
        .takeIf{it.graphic()}?:profiles.first().setting().withTone())}
    var title by remember{mutableStateOf(prefs.getString("graphic.name","均衡").orEmpty())}
    var active by remember{mutableStateOf(Studio.enabled)}
    var pro by remember{mutableStateOf(!Studio.eq.graphic() && Studio.eq.bands.isNotEmpty())}
    val panel=ui.eqPanel
    var naming by remember{mutableStateOf(false)}
    var input by remember{mutableStateOf("")}
    var graph by remember{mutableStateOf(false)}
    val prefix="user.eq."
    fun names()=prefs.all.keys.filter{it.startsWith(prefix) && Eq.decode(prefs.getString(it,"").orEmpty()).graphic()}
        .map{it.removePrefix(prefix)}.sorted()
    var saved by remember{mutableStateOf(names())}
    fun change(next:Eq,choice:String="自定义"){
        if(!pro && active && next==eq && choice==title)return
        if(pro)prefs.edit().putString(prefix+"上次专业调音",Studio.eq.encode()).apply()
        eq=next;title=choice;active=true;pro=false
        ui.applyAudio(next,true)
        prefs.edit().putString("graphic.name",choice).putString("graphic",next.encode())
            .putString("eq",next.encode()).putBoolean("pro",true).apply()
    }
    val edit:(Eq)->Unit={change(it)}
    val showEq=if(pro)Studio.eq else eq
    val points=remember(showEq){showEq.responsePlot()}
    val info=if(pro)"专业调音" else title
    BoxWithConstraints(Modifier.fillMaxSize(),contentAlignment=Alignment.TopCenter){
        val wide=maxWidth>=710.dp
        val availableHeight=maxHeight
        val small=!wide && maxHeight<600.dp
        val pad=if(maxWidth<365.dp)10.dp else 15.dp
        Column(Modifier.widthIn(max=940.dp).fillMaxSize().padding(horizontal=pad)){
            Row(Modifier.fillMaxWidth().height(if(small)49.dp else 56.dp),verticalAlignment=Alignment.CenterVertically){
                Label("均衡器",22,Ink,true,Modifier.weight(1f))
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(16.dp)).clickable{ui.navigate("studio")},contentAlignment=Alignment.Center){
                    Box(Modifier.size(35.dp).glass(12),contentAlignment=Alignment.Center){
                        Icon(I.Settings,"专业音频",tint=Ink.copy(.74f),modifier=Modifier.size(21.dp))
                    }
                }
            }
            
            val desk:@Composable ()->Unit={
                Column(Modifier.fillMaxWidth().glass(23).padding(horizontal=11.dp,vertical=9.dp)){
                    if(pro){
                        Row(verticalAlignment=Alignment.CenterVertically){
                            Label("专业调音",16,Ink,true,Modifier.weight(1f))
                            TextButton(onClick={ui.navigate("studio")}){Text("编辑参数")}
                        }
                        Curve(points,Modifier.fillMaxWidth().height(112.dp))
                        TextButton(onClick={change(eq,title)}){Text("切回十段均衡",color=Blue)}
                    }else{
                            Row(Modifier.height(36.dp),verticalAlignment=Alignment.CenterVertically){
                                Label("音段均衡",16,Ink,true)
                                Label("dB",10,Mist,false,Modifier.weight(1f).padding(start=5.dp,top=3.dp))
                                Row(Modifier.glass(12).clickable{graph=true}.padding(horizontal=9.dp,vertical=5.dp),
                                    verticalAlignment=Alignment.CenterVertically){
                                    Label("频响曲线",11,Mist)
                                    Curve(points,Modifier.padding(start=6.dp).size(53.dp,18.dp))
                                }
                            }
                            EqualizerBands(eq,ui.meter,if(wide)152.dp else (availableHeight-502.dp).coerceIn(89.dp,159.dp),edit)
                            Spacer(Modifier.height(6.dp))
                            Rule()
                            KnobPanel(eq,ui.meter,edit){ui.eqPanel=if(panel==2)0 else 2}
                    }
                    if(!pro)Row(Modifier.fillMaxWidth().padding(top=5.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.End){
                        ShellAction("精调",I.Tune){ui.eqPanel=if(panel==2)0 else 2}
                        Spacer(Modifier.weight(1f))
                        ShellAction("保存配置",I.Save){input="";naming=true}
                        Spacer(Modifier.width(6.dp))
                        ShellAction("重置",I.RestartAlt){change(profiles.first().setting().withTone(),"均衡")}
                    }
                    androidx.compose.animation.AnimatedVisibility(panel==2 && !pro){
                        Column {
                            Rule()
                            TideRail("前级",eq.preamp.toFloat(),-30f,12f,"%+.1f dB".format(eq.preamp),0f,
                                {edit(eq.copy(preamp=round(it*10.0)/10))}){}
                            TideRail("立体声宽度",eq.width.toFloat(),0f,1.6f,"${(eq.width*100).roundToInt()}%",1f,
                                {edit(eq.copy(width=(round(it*100.0)/100).coerceIn(0.0,1.6)))}){}
                            Toggle("柔性限幅",eq.limit){edit(eq.copy(limit=it))}
                        }
                    }
                }
            }
    val stock=remember{profiles.map{it.name to it.setting().withTone()}}
    val custom=remember(saved){saved.map{it to Eq.decode(prefs.getString(prefix+it,"").orEmpty())}}
    val options=remember(stock,custom){custom+stock}
    val curves=remember(options){options.map{pair->pair.second.responsePlot().map{(it-pair.second.preamp)*2.6}}}
    val selected=options.indexOfFirst{it.first==info && !pro}
    val presets:@Composable ()->Unit={
                val strip=rememberLazyListState(initialFirstVisibleItemIndex=selected.coerceAtLeast(0))
                val closeInteraction=remember{MutableInteractionSource()}
                Column(Modifier.fillMaxWidth().glass(21).padding(vertical=6.dp)){
                    Row(Modifier.padding(horizontal=13.dp).height(34.dp).fillMaxWidth()
                        .clickable(interactionSource=closeInteraction,indication=null){ui.eqPanel=0},verticalAlignment=Alignment.CenterVertically){
                        Label(if(active)"听感预设  ·  "+info else "听感预设",14,Ink,true,Modifier.weight(1f))
                        Icon(I.ExpandLess,"收起预设",tint=Mist)
                    }
                    LazyRow(state=strip,contentPadding=PaddingValues(horizontal=10.dp),horizontalArrangement=Arrangement.spacedBy(7.dp)){
                        itemsIndexed(options,key={_,pair->pair.first}){i,pair->
                            val chosen=i==selected && active
                            val tint by animateFloatAsState(if(chosen)1f else 0f,tween(180,easing=FastOutSlowInEasing),label="preset")
                            val cardInteraction=remember{MutableInteractionSource()}
                            Column(Modifier.width(96.dp).glass(15).background(Brush.linearGradient(listOf(Lagoon.copy(.14f*tint),Iris.copy(.21f*tint))))
                                .semantics{this.selected=chosen}
                                .clickable(interactionSource=cardInteraction,indication=null){change(pair.second,pair.first)}
                                .padding(9.dp),horizontalAlignment=Alignment.CenterHorizontally){
                                Curve(curves[i],Modifier.fillMaxWidth().height(26.dp))
                                Spacer(Modifier.height(3.dp))
                                Label(pair.first,12,if(chosen)Blue else Ink,true)
                            }
                        }
                    }
                    val hintText=profiles.find{it.name==info}?.hint?:if(selected>=0)"已保存的个人配置" else "轻点曲线试听，拖动推子微调"
                    if(hintText.isNotEmpty()){
                        Text(hintText,Modifier.padding(horizontal=14.dp,vertical=6.dp),fontSize=12.sp,lineHeight=17.sp,color=Mist)
                    }else{
                        Spacer(Modifier.height(4.dp))
                    }
                }
            }
            val wave:@Composable (Dp)->Unit={height->
                TideDisplay(ui.meter,if(active)info else "原声",active,height,panel==1,
                    {ui.eqPanel=if(panel==1)0 else 1}){
                    active=!active
                    ui.applyAudio(showEq,active)
                    prefs.edit().putBoolean("pro",active).putString("eq",showEq.encode()).apply()
                }
            }
            val scroll=ui.position("console")
            val secondary=ui.position("wave")
            // Scroll once after expansion settles instead of cancelling/restarting
            // animateScrollTo on every frame of the height transition.
            val target=if(wide && panel==1)secondary else scroll
            LaunchedEffect(panel,wide){
                if(panel!=0){
                    // Follow the same frame clock as the expanding preset deck.
                    val start=withFrameNanos{it}
                    do { val elapsed=withFrameNanos{it}-start } while(elapsed<280_000_000L)
                    val end=target.maxValue
                    if(end in 1 until Int.MAX_VALUE && target.value<end)
                        target.animateScrollTo(end,tween(220,easing=FastOutSlowInEasing))
                }
            }
            if(wide){
                Row(Modifier.fillMaxSize(),horizontalArrangement=Arrangement.spacedBy(14.dp)){
                    Column(Modifier.weight(1.35f).verticalScroll(scroll)){desk()}
                    Column(Modifier.weight(1f).verticalScroll(secondary)){
                        wave((availableHeight*.31f).coerceIn(110.dp,235.dp))
                        Spacer(Modifier.height(12.dp))
                        AnimatedContent(
                            targetState=panel==1,
                            transitionSpec={
                                (fadeIn(tween(220,easing=FastOutSlowInEasing))+expandVertically(tween(240,easing=FastOutSlowInEasing),expandFrom=Alignment.Top)) togetherWith
                                    (fadeOut(tween(140,easing=FastOutLinearInEasing))+shrinkVertically(tween(200,easing=FastOutSlowInEasing),shrinkTowards=Alignment.Top)) using
                                    SizeTransform(clip=false){_,_->spring(dampingRatio=0.9f,stiffness=380f)}
                            },
                            label="wide preset deck"
                        ){open->
                            if(open)presets()
                            else Column(Modifier.fillMaxWidth().glass(23).clickable{graph=true}.padding(16.dp)){
                                Label("频响曲线",15,Ink,true)
                                Curve(points,Modifier.padding(vertical=12.dp).fillMaxWidth().height(134.dp))
                                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                                    listOf("20 Hz","200 Hz","2 kHz","20 kHz").forEach{Label(it,10,Mist)}
                                }
                            }
                        }
                    }
                }
            }else{
                val density=LocalDensity.current
                var deskHeight by remember{mutableIntStateOf(0)}
                // Do not animate down from a whole screen of empty space on first layout.
                val measured=with(density){deskHeight.toDp()}
                val reserve=if(deskHeight>0)measured else
                    (availableHeight-502.dp).coerceIn(89.dp,159.dp)+321.dp
                val spare=availableHeight-(if(small)49.dp else 56.dp)-reserve-69.dp
                Column(Modifier.fillMaxSize().verticalScroll(scroll)){
                    Box(Modifier.onSizeChanged{deskHeight=it.height}){desk()}
                    Spacer(Modifier.height(10.dp))
                    AnimatedContent(
                        targetState=panel==1,
                        transitionSpec={
                            (fadeIn(tween(220,easing=FastOutSlowInEasing))+expandVertically(tween(250,easing=FastOutSlowInEasing),expandFrom=Alignment.Top)) togetherWith
                                (fadeOut(tween(140,easing=FastOutLinearInEasing))+shrinkVertically(tween(210,easing=FastOutSlowInEasing),shrinkTowards=Alignment.Top)) using
                                SizeTransform(clip=false){_,_->spring(dampingRatio=0.9f,stiffness=360f)}
                        },
                        label="preset deck"
                    ){open->
                        if(open)presets() else wave(spare.coerceAtLeast(48.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
    if(graph)AlertDialog(onDismissRequest={graph=false},containerColor=Snow,title={Label("频响曲线",18,Ink,true)},
        text={Column{
            Curve(points,Modifier.fillMaxWidth().height(132.dp))
            Label("20 Hz                       1 kHz                 20 kHz",11,Mist)
            Text("48 kHz 参考 · 峰值 %+.1f dB".format(points.maxOrNull()?:0.0),color=Mist,fontSize=13.sp)
        }},confirmButton={TextButton(onClick={graph=false}){Text("完成")}})
    if(naming)AlertDialog(onDismissRequest={naming=false},containerColor=Snow,title={Label("保存配置",18,Ink,true)},
        text={OutlinedTextField(input,{input=it.take(28)},singleLine=true,label={Text("配置名称")})},
        confirmButton={TextButton(enabled=input.isNotBlank() && profiles.none{it.name==input.trim()},onClick={
            title=input.trim()
            prefs.edit().putString(prefix+title,eq.encode()).putString("graphic.name",title).putString("graphic",eq.encode()).apply()
            saved=names();naming=false
        }){Text(if(prefs.contains(prefix+input.trim()))"覆盖同名配置" else "保存")}},
        dismissButton={TextButton(onClick={naming=false}){Text("取消")}})
}
