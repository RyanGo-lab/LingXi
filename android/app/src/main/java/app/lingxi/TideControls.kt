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

import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.lerp

@Composable fun TideRail(name:String,value:Float,lo:Float,hi:Float,caption:String,zero:Float?,
                          change:(Float)->Unit,guard:Boolean=false,save:()->Unit){
    val current by rememberUpdatedState(value)
    val update by rememberUpdatedState(change)
    val finish by rememberUpdatedState(save)
    var down by remember{mutableStateOf(false)}
    val pressed by animateFloatAsState(if(down)1f else 0f,spring(.76f,470f),label="touch")
    Column(Modifier.fillMaxWidth().padding(vertical=8.dp)){
        Row(verticalAlignment=Alignment.CenterVertically){
            Label(name,15,Ink,false,Modifier.weight(1f))
            Label(caption,14,Blue,true)
        }
        Canvas(Modifier.fillMaxWidth().height(44.dp).semantics{
            contentDescription=name;stateDescription=caption
            progressBarRangeInfo=ProgressBarRangeInfo(value.coerceIn(lo,hi),lo..hi)
            setProgress{update(it.coerceIn(lo,hi));finish();true}
        }.pointerInput(lo,hi,guard){
            val m=12.dp.toPx()
            fun at(x:Float)=update(lo+(hi-lo)*((x-m)/(size.width-2*m).coerceAtLeast(1f)).coerceIn(0f,1f))
            awaitEachGesture{
                val first=awaitFirstDown(false)
                if(guard && first.isConsumed)return@awaitEachGesture
                val startValue=current
                val threshold=max(viewConfiguration.touchSlop,12.dp.toPx())
                var moved=false
                try{
                    while(true){
                        val c=awaitPointerEvent().changes.firstOrNull{it.id==first.id}?:break
                        if(c.isConsumed)break
                        val d=c.position-first.position
                        if(guard){
                            if(!c.pressed)break
                            if(!moved){
                                if(abs(d.y)>viewConfiguration.touchSlop || d.getDistance()>=threshold && abs(d.x)<2*abs(d.y))break
                                if(abs(d.x)<threshold)continue
                                moved=true;down=true
                            }
                            c.consume()
                            val dx=d.x-sign(d.x)*min(abs(d.x),threshold)
                            update((startValue+(hi-lo)*dx/(size.width-2*m).coerceAtLeast(1f)*.82f).coerceIn(lo,hi))
                            continue
                        }
                        if(!moved && d.getDistance()>viewConfiguration.touchSlop){
                            if(abs(d.y)>abs(d.x))break
                            moved=true;down=true
                        }
                        if(moved || !c.pressed){
                            c.consume();at(c.position.x)
                        }
                        if(!c.pressed){if(!moved)finish();break}
                    }
                }finally{if(moved)finish();down=false}
            }
        }){
            val pad=12*density
            val span=size.width-2*pad
            fun px(v:Float)=pad+span*((v-lo)/(hi-lo)).coerceIn(0f,1f)
            val at=Offset(px(value),center.y)
            val start=Offset(px(zero?:lo),center.y)
            val a=Offset(pad,center.y);val b=Offset(size.width-pad,center.y)
            drawLine(Mist.copy(.18f),a,b,3*density,StrokeCap.Round)
            drawLine(Brush.horizontalGradient(listOf(Color(0xff22b4cf),Blue,Color(0xff956bea))),start,at,3.4f*density,StrokeCap.Round)
            if(zero!=null)drawCircle(Mist.copy(.65f),2.6f*density,start)
            val radius=(9+2*pressed)*density
            drawCircle(Brush.radialGradient(listOf(Blue.copy(.28f+pressed*.22f),Color.Transparent),at,radius*1.85f),radius*1.85f,at)
            drawCircle(White,radius,at)
            drawCircle(Blue,(3.6f+pressed)*density,at)
        }
    }
}

@Composable fun Instrumental(ui:Ui,t:Track?){
    val thread=remember{Path()}
    var touch by remember{mutableStateOf(Offset.Zero)}
    var stamp by remember{mutableLongStateOf(-3000000000L)}
    Box(Modifier.fillMaxSize().semantics{
        contentDescription="音乐光谱"
        if(t!=null)onLongClick("查找歌词"){ui.inspect(t);true}
    }.pointerInput(t?.id){
        detectTapGestures(onLongPress={if(t!=null)ui.inspect(t)},onTap={touch=it;stamp=ui.frame})
    }){
        Canvas(Modifier.fillMaxSize()){
            if(size.width<=0f || size.height<=0f || !size.width.isFinite() || !size.height.isFinite())return@Canvas
            val now=ui.frame
            val l=ui.lights
            val hit=if(l.hit.isFinite())l.hit.coerceIn(0f,1f) else 0f
            val level=if(l.level.isFinite())l.level.coerceIn(0f,1f) else 0f
            val bass=if(l.bass.isFinite())l.bass.coerceIn(0f,1f) else 0f
            val mid=if(l.mid.isFinite())l.mid.coerceIn(0f,1f) else 0f
            val high=if(l.high.isFinite())l.high.coerceIn(0f,1f) else 0f
            val body=if(l.body.isFinite())l.body else 0f
            val r=min(size.width*.32f,size.height*.27f).let{if(it.isFinite())it.coerceAtLeast(1f) else 1f}
            val origin=Offset(center.x,size.height*.429f)
            val elapsed=((now-stamp)/1e9f).let{if(it.isFinite())it else -1f}
            val wake=if(elapsed in 0f..1.6f)sin(elapsed*1.9635f) else 0f
            val rawO=origin+(touch-origin)*(.12f*wake)
            val o=if(rawO.x.isFinite() && rawO.y.isFinite())rawO else origin
            val near=l.tint(.06f);val far=l.tint(.94f)
            val phi=body*.77f
            val halo=(r*1.72f).coerceAtLeast(1f)
            drawCircle(Brush.radialGradient(listOf(near.copy(.26f),far.copy(.095f),Color.Transparent),o,halo),halo,o)
            val wash=Brush.linearGradient(listOf(near,lerp(l.tint(.52f),White,.59f),far),o-Offset(r,r*.37f),o+Offset(r,r*.37f))
            // A folded ribbon of neighbouring contours. Both endpoints share one spectrum sample.
            val layers=if(Diagnostics.pressured)9 else 19
            repeat(layers){j->
                val v=j.toFloat()/(layers-1)
                thread.reset()
                for(i in 0..112){
                    val a=i*6.2831853f/112
                    val band=l.bar(.5f-.5f*cos(a)).let{if(it.isFinite())it.coerceIn(0f,1f) else 0f}
                    val ripple=.10f*sin(3*a+phi+v*3.5f)+.065f*cos(5*a-phi*.67f-v*2)
                    val radius=r*(.64f+.27f*v+ripple+band*.19f+.08f*bass+.09f*wake)
                    val x=o.x+radius*cos(a)
                    val y=o.y+radius*sin(a)*(.89f+.07f*cos(phi+v*3))
                    if(i==0)thread.moveTo(x,y) else thread.lineTo(x,y)
                }
                thread.close()
                drawPath(thread,wash,alpha=(if(j==0 || j==layers-1).78f else .23f+.13f*mid).coerceIn(0f,1f),
                    style=Stroke((.61f+.45f*high)*density))
            }
            repeat(18){i->
                val a=phi*.39f+i*2.4f
                val band=l.bar(i/18f).let{if(it.isFinite())it.coerceIn(0f,1f) else 0f}
                val radius=r*(1.04f+.17f*cos(i*1.9f-phi)+band*.18f)
                val p=o+Offset(cos(a),sin(a))*radius
                drawCircle(White.copy((.32f+.45f*high).coerceIn(0f,1f)),density*(.56f+i%3*.38f),p)
            }
            val core=(r*(.119f+.043f*hit+.037f*level)).let{if(it.isFinite())it.coerceAtLeast(1f) else 1f}
            val glow=(core*2.6f).coerceAtLeast(1f)
            drawCircle(Brush.radialGradient(listOf(White,Foam.copy(.5f),Color.Transparent),o,glow),glow,o)
            drawCircle(Brush.linearGradient(listOf(White,Foam,near),o-Offset(core,core),o+Offset(core,core)),core,o)
            if(wake>0f && touch.x.isFinite() && touch.y.isFinite())drawCircle(Foam.copy((.45f*wake).coerceIn(0f,1f)),(r*elapsed).coerceAtLeast(1f),touch,style=Stroke(density))
        }
        if(!ui.zen)Box(Modifier.fillMaxWidth().fillMaxHeight(.24f).align(Alignment.BottomCenter),contentAlignment=Alignment.Center){
            Text(t?.title?:"聆汐",color=playerInk,fontSize=18.sp,letterSpacing=1.1.sp,textAlign=TextAlign.Center,
                maxLines=2,overflow=TextOverflow.Ellipsis,modifier=Modifier.padding(horizontal=24.dp))
        }
    }
}
