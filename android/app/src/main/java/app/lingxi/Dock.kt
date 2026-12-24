package app.lingxi

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.isActive
import kotlin.math.*

internal val Lagoon=Color(0xff33bdda)
internal val Iris=Color(0xff8273ed)
internal val currentInk=Brush.linearGradient(listOf(Color(0xff4ac4e4),Color(0xff548fee),Iris))

@Composable private fun WatchSound(ui:Ui){
    val on=ui.playing
    LaunchedEffect(on,ui.meter){
        val meter=ui.meter
        var prev=0L
        var generation=Monitor.generation
        if(!on && meter.level==0f){meter.clear();return@LaunchedEffect}
        while(isActive){
            withFrameNanos{now->
                if(Monitor.visible && now-prev>=(if(ui.page=="equalizer" && !Diagnostics.pressured)16000000L else 32000000L)){
                    if(generation!=Monitor.generation){meter.clear();generation=Monitor.generation}
                    val feature=if(on && ui.p.isPlaying)Monitor.live(ui.p.currentPosition-ui.sync) else null
                    meter.step(feature,(now-prev)/1e9f)
                    prev=now
                }
            }
            if(!on && meter.level==0f && meter.impact==0f && meter.bands.all{it==0f})break
        }
    }
    DisposableEffect(ui.meter){onDispose{ui.meter.clear()}}
}

@Composable fun Dock(ui:Ui){
    WatchSound(ui)
    val tabs=listOf("home","library","equalizer","settings")
    val names=listOf("首页","曲库","均衡器","设置")
    val index=tabs.indexOf(if(ui.page=="add")"settings" else ui.page).coerceAtLeast(0)
    val slide by animateFloatAsState(index.toFloat(),spring(.83f,440f),label="navigation")
    BoxWithConstraints(Modifier.padding(horizontal=14.dp,vertical=7.dp)
        .fillMaxWidth().glass(32).padding(5.dp).selectableGroup()){
        val w=minOf(maxWidth,560.dp)/4
        Box(Modifier.align(Alignment.Center).offset{IntOffset(((slide-1.5f)*w.toPx()).roundToInt(),0)}.width(w).height(49.dp)
            .padding(horizontal=4.dp).shadow(5.dp,CircleShape,ambientColor=Blue,spotColor=Blue)
            .clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xff36b2dc),Color(0xff417de0),Color(0xff7460db))))
            .border(1.dp,Brush.verticalGradient(listOf(White.copy(.69f),White.copy(.07f))),CircleShape)){
            Canvas(Modifier.fillMaxSize()){
                val x=(.26f+(index-slide)*.6f)*size.width
                drawCircle(Brush.radialGradient(listOf(White.copy(.48f),Color.Transparent),Offset(x,0f),size.height),size.height,Offset(x,0f))
            }
        }
        Row(Modifier.align(Alignment.Center)){
            tabs.forEachIndexed{i,page->
                val active=i==index
                val focus by animateFloatAsState(if(active)1f else 0f,spring(.62f,420f),label="icon lift")
                Box(Modifier.width(w).height(49.dp).clip(CircleShape).semantics{contentDescription=names[i]}
                    .selectable(active,role=Role.Tab){
                        if(page=="equalizer")ui.eqPanel=0
                        ui.navigate(page)
                    },contentAlignment=Alignment.Center){
                    Canvas(Modifier.size(28.dp)){
                        val ink=lerp(Color(0xff49678b),White,(1f-abs(slide-i)*1.68f).coerceIn(0f,1f))
                        val lift=1f+.09f*focus+.13f*sin(focus.coerceIn(0f,1f)*PI.toFloat())
                        scale(lift,lift){
                            scale(size.width/28f,size.height/28f,Offset.Zero){
                                dockIcon(i,ink,focus,ui.meter)
                            }
                        }
                    }
                }
            }
        }
    }
}
private fun DrawScope.dockIcon(i:Int,ink:Color,f:Float,m:SoundMeter){
    val stroke=Stroke(2.15f,cap=StrokeCap.Round,join=StrokeJoin.Round)
    fun line(a:Float,b:Float,c:Float,d:Float,w:Float=2.15f)=drawLine(ink,Offset(a,b),Offset(c,d),w,StrokeCap.Round)
    when(i){
        0->{
            drawPath(Path().apply{
                moveTo(3.2f,12.2f);lineTo(11.6f,4.9f);quadraticTo(14f,2.8f,16.4f,4.9f)
                lineTo(24.8f,12.2f);moveTo(5.7f,10.6f);lineTo(5.7f,20.5f)
                quadraticTo(5.7f,24f,9.3f,24f);lineTo(18.7f,24f)
                quadraticTo(22.3f,24f,22.3f,20.5f);lineTo(22.3f,10.6f)
            },ink,style=stroke)
            drawPath(Path().apply{moveTo(9.7f,17.9f);cubicTo(12f,20f+f*2,16f,15f-f*2,18.3f,17.2f)},ink,style=stroke)
        }
        1->{
            drawPath(Path().apply{moveTo(3.4f,8f);lineTo(3.4f,21f);quadraticTo(3.4f,24.7f,7f,24.7f);lineTo(20f,24.7f)},ink,style=stroke)
            rotate(-10f*f,Offset(16f,12f)){
                drawRoundRect(ink,Offset(7.6f,3.6f),Size(16.9f,16.9f),CornerRadius(4.3f),style=stroke)
                line(17.2f,8f,17.2f,14.6f,1.75f);line(17.2f,8f,20f,8.8f,1.95f)
                drawOval(ink,Offset(12.2f,12.5f),Size(5.7f,4.5f))
            }
        }
        2->{
            m.stamp
            for(j in 0..4){
                val x=4f+j*5f
                val h=(when(j){0,4->1.9f;1->5.9f;2->9.3f;else->5f})*(1f-.1f*f)+
                    m.bands[j*2]*3.3f+m.impact*(if(j%2==1)2.6f else .7f)
                line(x,14-h,x,14+h,2.85f)
            }
        }
        else->rotate(f*61,Offset(14f,14f)){
            drawCircle(ink,7.75f,Offset(14f,14f),style=Stroke(2.65f))
            drawCircle(ink,3f,Offset(14f,14f),style=Stroke(1.9f))
            repeat(8){n->rotate(n*45f,Offset(14f,14f)){line(14f,3.65f,14f,5.9f,3.3f)}}
        }
    }
}
