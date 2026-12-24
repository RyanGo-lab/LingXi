package app.lingxi

import android.net.Uri
import android.os.*
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.*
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
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.lerp

import androidx.compose.foundation.selection.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.draw.clip

@Composable internal fun ShellAction(name:String,icon:ImageVector,click:()->Unit){
    Row(Modifier.height(36.dp).clip(CircleShape).clickable(onClick=click).padding(vertical=3.dp)
        .glass(18).padding(horizontal=10.dp),verticalAlignment=Alignment.CenterVertically){
        Icon(icon,null,tint=Mist,modifier=Modifier.size(15.dp))
        Label(name,12,Ink,false,Modifier.padding(start=5.dp))
    }
}

@Composable internal fun Curve(points:List<Double>,mod:Modifier){
    Canvas(mod){
        val amp=max(12.0,points.maxOf{abs(it)}).toFloat()
        val path=Path()
        val y0=center.y
        repeat(9){i->
            val x=size.width*i/8f
            drawLine(Mist.copy(.13f),Offset(x,0f),Offset(x,size.height),.5f*density)
        }
        drawLine(Blue.copy(.15f),Offset(0f,y0),Offset(size.width,y0),density)
        points.forEachIndexed{i,v->
            val x=i*size.width/points.lastIndex
            val y=y0*(1-.92f*v.toFloat()/amp)
            if(i==0)path.moveTo(x,y) else path.lineTo(x,y)
        }
        drawPath(path,currentInk,style=Stroke(if(size.height>48*density)2*density else 1.25f*density))
        path.lineTo(size.width,size.height);path.lineTo(0f,size.height);path.close()
        drawPath(path,Brush.verticalGradient(listOf(Lagoon.copy(.24f),Iris.copy(.025f))))
    }
}

@Composable internal fun EqualizerBands(eq:Eq,m:SoundMeter,h:Dp,change:(Eq)->Unit){
    var touching by remember{mutableStateOf(false)}
    val motion by animateFloatAsState(if(touching)0f else 1f,
        if(touching)snap() else tween(420,delayMillis=380),label="resume spectrum")
    val latest by rememberUpdatedState(eq)
    val edit by rememberUpdatedState(change)
    BoxWithConstraints(Modifier.fillMaxWidth().pointerInput(Unit){
        awaitEachGesture{
            val pass=androidx.compose.ui.input.pointer.PointerEventPass.Initial
            awaitFirstDown(false,pass)
            touching=true
            try{while(awaitPointerEvent(pass).changes.any{it.pressed}){}}
            finally{touching=false}
        }
    }){
        val narrow=maxWidth<325.dp
        val label=if(narrow)23.dp else 29.dp
        val span=(maxWidth-label)/10
        val tiny=(span.value/3.35f).coerceIn(8.2f,11f)
        Row(verticalAlignment=Alignment.CenterVertically){
            Box(Modifier.width(label).height(h).padding(vertical=6.dp)){
                listOf("+12","0","−12").forEachIndexed{i,n->
                    Label(n,9,if(i==1)Ink else Mist,false,Modifier.align(listOf(Alignment.TopStart,Alignment.CenterStart,Alignment.BottomStart)[i]))
                }
            }
            eqHz.forEachIndexed{i,hz->
                val v=eq.bands[i].gain.toFloat().coerceIn(-12f,12f)
                val title=if(hz>=1000)"${hz/1000}K" else "$hz"
                var held by remember{mutableStateOf(false)}
                val focus by animateFloatAsState(if(held)1f else 0f,spring(.65f,450f),label="grip")
                val pos by animateFloatAsState(v,if(held)snap() else spring(.84f,355f),label="band $i")
                fun set(db:Float){
                    val value=round(db.coerceIn(-12f,12f)*10)/10.0
                    if(latest.bands[i].gain!=value)edit(latest.adjust(i,value))
                }
                Column(Modifier.width(span),horizontalAlignment=Alignment.CenterHorizontally){
                    Text(if(v==0f)"0.0" else "%+.1f".format(java.util.Locale.ROOT,v),fontSize=tiny.sp,
                        fontWeight=FontWeight.SemiBold,color=if(held)Blue else Ink,maxLines=1,letterSpacing=0.sp)
                    Canvas(Modifier.fillMaxWidth().height(h).semantics{
                        contentDescription="$hz Hz";stateDescription="$v dB"
                        progressBarRangeInfo=ProgressBarRangeInfo(v,-12f..12f)
                        setProgress{set(it);true}
                    }.pointerInput(i){
                        val padding=16.dp.toPx()
                        fun value(y:Float)=12f-(y-padding)*24f/(size.height-padding*2)
                        detectTapGestures(onTap={set(value(it.y))},onDoubleTap={set(0f)})
                    }.pointerInput(i){
                        val padding=16.dp.toPx()
                        var db=0f
                        detectVerticalDragGestures(
                            onDragStart={held=true;db=latest.bands[i].gain.toFloat()},
                            onDragEnd={held=false},onDragCancel={held=false}){event,dy->
                            event.consume()
                            db=(db-dy*24/(size.height-padding*2)).coerceIn(-12f,12f)
                            set(db)
                        }
                    }){
                        m.stamp
                        val beat=m.bands[i]
                        val start=16*density;val end=size.height-start
                        val x=center.x
                        val anchor=start+(end-start)*(12-pos)/24
                        val drift=if(held || touching)0f else m.travel[i]*motion*min(12*density,(end-start)*.16f)
                        val y=(anchor-drift).coerceIn(start,end)
                        val grip=Offset(x,y)
                        val col=lerp(Color(0xff6394ee),Color(0xff9b70ef),i/10f)
                        val c=lerp(col,Color(0xff00cbe6),(.21f+beat*.82f).coerceAtMost(1f))
                        for(j in 0..12){
                            val a=start+j*(end-start)/12
                            val length=if(j%6==0)size.width else size.width*.37f
                            drawLine(Mist.copy(if(j==6).28f else .15f),Offset(0f,a),Offset(length,a),.55f*density)
                        }
                        drawLine(Color(0xffc3d5e8),Offset(x,start),Offset(x,end),4*density,StrokeCap.Round)
                        drawLine(Brush.verticalGradient(listOf(c,lerp(Iris,c,.12f)),start,end),grip,Offset(x,end),4*density,StrokeCap.Round)
                        // The fixed tick marks the actual dB position even while the glass cap moves.
                        if(abs(y-anchor)>density){
                            val dx=size.width*.34f
                            drawLine(col.copy(.65f),Offset(x-dx,anchor),Offset(x+dx,anchor),1.2f*density,StrokeCap.Round)
                        }
                        val breath=(focus*.65f+beat*1.28f).coerceAtMost(1f)
                        val radius=(14+breath*6)*density
                        drawCircle(Brush.radialGradient(listOf(c.copy(.19f+.47f*breath),Color.Transparent),grip,radius),radius,grip)
                        if(breath>.07f)drawCircle(c.copy(breath*.52f),radius*.87f,grip,style=Stroke(.8f*density))
                        val w=min(7.6f*density,size.width*.34f)*(1f+focus*.11f)
                        val hh=13.4f*density
                        val top=grip-Offset(w,hh)
                        val box=Size(w*2,hh*2)
                        val cr=CornerRadius(w)
                        for(n in 1..4){
                            val r=density*n*.67f
                            drawRoundRect(Ink.copy(.035f),top+Offset(-r,2.3f*density-r),Size(box.width+2*r,box.height+2*r),CornerRadius(w+r))
                        }
                        drawRoundRect(Brush.linearGradient(listOf(White,Color(0xffdbe8fc),White),top,top+Offset(w*2,hh*2)),top,box,cr)
                        drawRoundRect(White,top,box,cr,style=Stroke(density))
                        drawCircle(Brush.linearGradient(listOf(Color(0xff49dae4),c,Iris),grip-Offset(w*.25f,w*.55f),grip+Offset(w*.25f,w*.55f)),w*(.52f+.16f*breath),grip)
                    }
                    Text(title,fontSize=(tiny+.4f).sp,color=if(held)Blue else Ink,maxLines=1,letterSpacing=0.sp)
                }
            }
        }
    }
}

internal fun panLabel(v:Double)=if(abs(v)<.005)"居中" else (if(v<0)"左 " else "右 ")+(abs(v)*100).roundToInt()+"%"

@Composable private fun Dial(name:String,value:Double,lo:Double,hi:Double,caption:String,meter:SoundMeter,band:Int,set:(Double)->Unit){
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(set)
    var pressed by remember{mutableStateOf(false)}
    val angle by animateFloatAsState(((value-lo)/(hi-lo)).toFloat().coerceIn(0f,1f),
        if(pressed)snap() else spring(.82f,445f),label=name)
    fun update(x:Double){
        val v=if(lo==0.0)round(100*x)/100 else if(hi==1.0)round(100*x)/100 else round(10*x)/10
        change(v.coerceIn(lo,hi))
    }
    Column(horizontalAlignment=Alignment.CenterHorizontally){
        Canvas(Modifier.size(50.dp,46.dp).semantics{
            contentDescription=name;stateDescription=caption
            progressBarRangeInfo=ProgressBarRangeInfo(value.toFloat().coerceIn(lo.toFloat(),hi.toFloat()),lo.toFloat()..hi.toFloat())
            setProgress{update(it.toDouble());true}
        }.pointerInput(name){
            detectTapGestures(onDoubleTap={update(0.0)},onTap={p->
                val deg=atan2(p.y-size.height/2,p.x-size.width/2)*180.0/PI
                val a=(deg-145+360)%360
                if(a<=250 && (p-Offset(size.width/2f,size.height/2f)).getDistance()>size.width*.18f)
                    update(lo+(hi-lo)*a/250)
            })
        }.pointerInput(name){
            var start=0.0
            detectDragGestures(onDragStart={start=current;pressed=true},onDragCancel={pressed=false},onDragEnd={pressed=false}){e,d->
                e.consume()
                start=(start+(d.x-d.y)*(hi-lo)/135.dp.toPx()).coerceIn(lo,hi)
                update(start)
            }
        }){
            meter.stamp
            val v=meter.bands[band]
            val radius=min(size.width,size.height)*.435f
            val top=center-Offset(radius,radius)
            val diameter=Size(radius*2,radius*2)
            val pen=Stroke(density*2.8f,cap=StrokeCap.Round)
            drawArc(Mist.copy(.21f),145f,250f,false,top,diameter,style=pen)
            val start=if(lo<0).5f else 0f
            drawArc(currentInk,145f+250*start,250f*(angle-start),false,top,diameter,style=pen)
            val inner=radius*.73f
            val shade=center+Offset(1.2f*density,3f*density)
            drawCircle(Brush.radialGradient(listOf(Ink.copy(.24f),Ink.copy(.12f),Color.Transparent),shade,radius*1.09f),radius*1.09f,shade)
            drawCircle(Brush.radialGradient(listOf(Blue.copy(.24f+v*.18f),Color.Transparent),center,radius*1.12f),radius*1.12f,center+Offset(0f,2*density))
            drawCircle(Brush.linearGradient(listOf(White,Color(0xffdce7fb)),top,top+Offset(radius*2,radius*2)),inner)
            drawCircle(White.copy(.93f),inner,style=Stroke(density))
            rotate(250f*angle+145f){
                drawLine(lerp(Iris,Lagoon,v),center+Offset(.33f*radius,0f),center+Offset(.61f*radius,0f),2.4f*density,StrokeCap.Round)
                val dot=center+Offset(radius,0f)
                drawCircle(lerp(Iris,Lagoon,1f-angle),density*(3+v),dot)
                drawCircle(White,1.45f*density,dot)
            }
        }
        Label(name,12,Ink,true)
        Label(caption,11,Mist)
    }
}

@Composable private fun PearlToggle(on:Boolean,action:()->Unit){
    val u by animateFloatAsState(if(on)1f else 0f,spring(.80f,480f),label="power")
    val interaction=remember{MutableInteractionSource()}
    Box(Modifier.size(40.dp,30.dp).semantics{role=Role.Switch;stateDescription=if(on)"开" else "关"}
        .clickable(interactionSource=interaction,indication=null,onClick=action),contentAlignment=Alignment.Center){
        Box(Modifier.size(37.dp,21.dp).clip(CircleShape).background(Mist.copy(.26f))){
            Box(Modifier.fillMaxSize().graphicsLayer{alpha=u}.background(currentInk))
            Box(Modifier.padding(2.dp).offset{IntOffset((16.dp.toPx()*u).roundToInt(),0)}.size(17.dp)
                .shadow(2.dp,CircleShape).background(White,CircleShape))
        }
    }
}
@Composable internal fun KnobPanel(eq:Eq,m:SoundMeter,edit:(Eq)->Unit,space:()->Unit){
    Row(Modifier.fillMaxWidth().padding(top=5.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
        repeat(2){i->
            Column(Modifier.weight(1f).glass(16).padding(horizontal=8.dp,vertical=5.dp)){
                Label(if(i==0)"音调与动态" else "空间与声场",13,Ink,true,Modifier.padding(start=2.dp,top=2.dp))
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceAround){
                    if(i==0)for(j in 10..11){
                        val v=eq.bands[j].gain
                        Dial(if(j==10)"低音" else "高音",v,-12.0,12.0,
                            if(v==0.0)"0 dB" else "%+.1f dB".format(v),m,if(j==10)1 else 8){edit(eq.adjust(j,it))}
                    }else{
                        Dial("混响",eq.room,0.0,1.0,"${(eq.room*100).roundToInt()}%",m,4){edit(eq.copy(room=it))}
                        Dial("平衡",eq.pan,-1.0,1.0,panLabel(eq.pan),m,5){edit(eq.copy(pan=it))}
                    }
                }
                if(i==0)Row(Modifier.fillMaxWidth().padding(start=3.dp),verticalAlignment=Alignment.CenterVertically){
                    Label("压限器",11,Ink,true,Modifier.weight(1f))
                    PearlToggle(eq.compress){edit(eq.copy(compress=!eq.compress))}
                }else Row(Modifier.fillMaxWidth().height(30.dp).clip(CircleShape).clickable{space()},horizontalArrangement=Arrangement.Center,
                    verticalAlignment=Alignment.CenterVertically){
                    Label("立体声  ${(eq.width*100).roundToInt()}%",11,Mist)
                    Icon(I.ChevronRight,null,Modifier.size(15.dp),tint=Mist)
                }
            }
        }
    }
}

@Composable internal fun TideDisplay(m:SoundMeter,name:String,on:Boolean,h:Dp,expanded:Boolean,presets:()->Unit,power:()->Unit){
    val shape=RoundedCornerShape(23.dp)
    Column(Modifier.fillMaxWidth().shadow(6.dp,shape,ambientColor=Lagoon,spotColor=Iris).glass(23)
        .border(1.4.dp,Brush.linearGradient(listOf(Lagoon.copy(.36f),White,White,Iris.copy(.41f))),shape)){
        Row(Modifier.padding(start=13.dp,end=12.dp,top=6.dp).height(36.dp),verticalAlignment=Alignment.CenterVertically){
            val presetInteraction=remember{MutableInteractionSource()}
            Row(Modifier.weight(1f).clickable(interactionSource=presetInteraction,indication=null,onClick=presets),verticalAlignment=Alignment.CenterVertically){
                Label(name,16,Ink,true,Modifier.weight(1f,false))
                Icon(if(expanded)I.ExpandLess else I.ExpandMore,"选择预设",Modifier.size(19.dp),tint=Mist)
            }
            PearlToggle(on,power)
        }
        Canvas(Modifier.fillMaxWidth().height(h)){
            m.stamp
            val low=(m.bands[0]+m.bands[1]+m.bands[2])/3
            val high=m.shimmer
            val swell=m.level
            val kick=m.impact
            val p=m.phase
            val a=lerp(Color(0xff37b9d5),Color(0xff00dbd7),low)
            val b=lerp(Color(0xff638adf),Color(0xff9554ef),swell)
            val c=lerp(Color(0xff935dde),Color(0xfff26fc4),high)
            val ink=Brush.horizontalGradient(listOf(a,b,c))
            val line=Path()
            fun y(x:Float,f:Float):Float{
                val envelope=sin(PI.toFloat()*x)
                val pulse=sin(PI.toFloat()*(x*3.2f+f*.38f)+p)*(.098f*low+.055f*kick)
                val wave=sin(PI.toFloat()*(x*2.69f+.56f+f*.52f)+.56f*sin(p))
                return size.height*(.47f+(.078f+.155f*envelope+.06f*swell)*wave+.14f*f*envelope+pulse).coerceIn(.035f,.965f)
            }
            for(j in 0..13){
                val f=j/13f-.5f
                line.reset()
                for(i in 0..108){
                    val x=i/108f
                    if(i==0)line.moveTo(0f,y(x,f)) else line.lineTo(size.width*x,y(x,f))
                }
                if(j==11 || j==1){
                    drawPath(line,ink,.045f+.038f*swell,style=Stroke(8*density))
                    drawPath(line,ink,.13f+.16f*kick,style=Stroke(3.1f*density))
                }
                drawPath(line,ink,.36f+.26f*abs(f)+.12f*swell,style=Stroke((if(j==11 || j==1)1.22f else .55f)*density))
            }
            for(i in 0..17){
                val x=(i*.38196f+.07f)%1f
                val q=Offset(x*size.width,(y(x,.12f)+sin(i*5.7f+p)*.23f*size.height).coerceIn(0f,size.height))
                drawCircle(lerp(a,c,x).copy(.24f+.45f*high),(.55f+(i%4)*.18f+kick*.55f)*density,q)
            }
        }
        Spacer(Modifier.height(7.dp))
    }
}
