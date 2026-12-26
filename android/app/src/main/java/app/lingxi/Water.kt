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
import androidx.compose.ui.layout.layout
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
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.animation.Crossfade
import androidx.compose.ui.text.style.TextAlign

// The atmosphere spans the entire window, independent of system and playback controls.
@Composable fun Water(ui:Ui){
 OceanBackdrop(ui)
 if(!Appearance.night || ui.scene==Scene.LIFE || !ui.ambient)return
 val haze=remember(ui){derivedStateOf{ui.frame/50_000_000L}}
 Canvas(Modifier.fillMaxSize().layout{child,c->
    val w=c.maxWidth;val h=c.maxHeight
    val small=child.measure(Constraints.fixed(max(1,w/4),max(1,h/4)))
    layout(w,h){
        small.placeWithLayer(0,0){
            transformOrigin=TransformOrigin(0f,0f)
            scaleX=w.toFloat()/small.width;scaleY=h.toFloat()/small.height
            compositingStrategy=CompositingStrategy.Offscreen
        }
    }
 }){
    haze.value
    val w=size.width;val h=size.height;val l=ui.lights
    fun glow(x:Float,y:Float,r:Float,c:Color){
        val p=Offset(w*x,h*y)
        drawCircle(Brush.radialGradient(listOf(c,c.copy(alpha=0f)),p,r),r,p)
    }
    glow(.11f,.16f,w*1.03f,l.tint(.08f).copy(.28f+.1f*l.level))
    glow(.93f,.33f,w*.87f,l.tint(.83f).copy(.19f+.06f*l.high))
    glow(.46f,.49f,w*.69f,Color(0xff204ea1).copy(.2f))
    glow(.56f,-.2f,w*.89f,Color(0xff74e2ff).copy(.23f))
 }
 Canvas(Modifier.fillMaxSize().graphicsLayer()){
    val tick=haze.value*50_000_000L
    val w=size.width;val h=size.height
    val t=(tick/1000000L%120000L)/120000f
    val wide=w>h || w*h>3700000f
    if(!Diagnostics.pressured){
        for(j in 0..(if(wide)2 else 4)){
            val x=w*(.16f+(if(wide).32f else .17f)*j+.01f*sin(6.283f*t+j))
            val a=Offset(x,0f);val b=Offset(x+w*.077f,h*.015f)
            val p=Path().apply{
                moveTo(x,0f);lineTo(x+w*.18f,0f)
                lineTo(x-w*.21f,h*.53f);lineTo(x-w*.4f,h*.53f);close()
            }
            drawPath(p,Brush.linearGradient(listOf(Color.Transparent,White.copy(.019f),Color.Transparent),a,b,TileMode.Mirror))
        }
    }
    repeat(if(Diagnostics.pressured)24 else if(wide)60 else 74){i->
        val a=(i*.618034f)%1f
        val y=1f-((i*.381875f+t*(1+i%3))%1f)
        val opacity=.06f+.24f*(i%7)/7f
        drawCircle(White.copy(opacity*sin(y*PI.toFloat()).coerceAtLeast(0f)),(.35f+.17f*(i%5))*density,Offset(w*(a+.014f*sin(t*12.566f+i)),y*h))
    }
 }
}

@Composable fun TrackStamp(t:Track){
 val badge=t.badge()
 if(badge.isBlank())return
 val accent=if(!Appearance.night)Color(0xff225d85) else if(badge.startsWith("Hi-Res"))Color(0xfff6dbb1) else Color(0xffb6eaff)
 val detail=listOfNotNull(t.bits.toIntOrNull()?.takeIf{it>0}?.let{"$it bit"},t.sampleRate.toIntOrNull()?.takeIf{it>0}?.let{(it/1000f).toString().removeSuffix(".0")+" kHz"}).joinToString(" · ")
 Row(Modifier.padding(top=4.dp),verticalAlignment=Alignment.CenterVertically){
    Text(badge,Modifier.basicMarquee().clip(RoundedCornerShape(5.dp)).background(accent.copy(.09f)).border(.7.dp,accent.copy(.53f),RoundedCornerShape(5.dp)).padding(horizontal=5.dp,vertical=1.dp),fontSize=10.sp,color=accent,fontWeight=FontWeight.SemiBold,maxLines=1)
    if(detail.isNotBlank())Text(detail,Modifier.padding(start=6.dp),fontSize=10.sp,color=playerInk.copy(.75f),maxLines=1,overflow=TextOverflow.Ellipsis)
 }
}

// The photograph stays mounted at window size. Only the reading veil changes.
@Composable internal fun OceanBackdrop(ui:Ui){
 val dark=Appearance.night
 if(Appearance.original){
    MorningMist(Modifier.fillMaxSize())
    return
 }
 val player=ui.page=="play"
 val life=player && ui.scene==Scene.LIFE
 val lyrics=player && ui.scene==Scene.WORDS
 val settings=ui.page=="settings"
 val partner=ui.page=="partner"
 val fog=if(dark)Color(0xff091b34) else Color(0xffbad8e8)
 val middle=if(dark)Color(0xff102948) else Color(0xffc0dce9)
 val veil by animateFloatAsState(if(life && ui.zen)0f else 1f,tween(440),label="submerge")
 BoxWithConstraints(Modifier.fillMaxSize()){
    val wide=maxWidth>maxHeight*.81f
    val id=if(wide){if(dark)R.drawable.moonlit else R.drawable.morning}
        else if(dark)R.drawable.trench else R.drawable.shoal
    Image(androidx.compose.ui.res.painterResource(id),null,Modifier.fillMaxSize(),
        contentScale=ContentScale.FillBounds)
    val upper=when{!dark && settings->.63f;life->.51f;settings->.42f;else->.59f}
    val center=when{life->.04f;lyrics->.91f;player->.43f;else->.68f}
    val floor=when{!dark && player->.88f;life->.06f;lyrics->.74f;player->.47f;else->.46f}
    val gradient=remember(dark,upper,center,floor,settings,partner,player){
        Brush.verticalGradient(0f to fog.copy(upper),.105f to fog.copy(if(settings).31f else upper*.87f),
            .30f to middle.copy(if(partner).17f else center),
            .43f to middle.copy(if(partner).30f else center),
            .64f to middle.copy(if(partner).68f else center*.94f),
            .78f to fog.copy(if(!dark && player).76f else (floor+center)*.5f),
            .90f to fog.copy(floor),1f to fog.copy(if(!dark && player).96f else if(player).56f else .63f))
    }
    Box(Modifier.fillMaxSize().graphicsLayer{alpha=veil}.background(gradient))
    if(player && !dark){
        Box(Modifier.fillMaxSize().graphicsLayer{alpha=veil}.background(Brush.verticalGradient(
            0f to Color.Transparent,.45f to Color.Transparent,.86f to Color(0x65a9cfdf),1f to Color(0xb2a0c3d9))))
    }
    if(!player){
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(
            0f to fog.copy(.15f),.46f to fog.copy(.21f),1f to Color.Transparent)))
    }
 }
}
