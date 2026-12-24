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
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import kotlinx.coroutines.*
import kotlin.math.*

fun Lighting.tint(q:Float):Color{
 val sq=if(q.isFinite())q.coerceIn(0f,1f) else 0f
 val a=if(sq>.5f)3 else 0
 val k=(sq*2-a/3).coerceIn(0f,1f)
 fun channel(i:Int)=(colors[a+i]*(1-k)+colors[a+i+3]*k).let{if(it.isFinite())it.coerceIn(0f,1f) else 0f}
 return Color(channel(0),channel(1),channel(2))
}

@Composable fun Stage(ui:Ui,home:Boolean=false,mod:Modifier=Modifier,surface:IntSize=IntSize.Zero,action:()->Unit){
 val l=ui.lights
 val kind=petKind(ui.pet,home,ui.dolphin)
 var gl by remember{mutableStateOf<Ocean?>(null)}
 val locked=!home && ui.page=="play" && lockPartner(ui.scene,ui.zen)
 val preview=!home && ui.page=="partner"
 val swim=remember(kind){Swim(kind)}
 val feedback=LocalHapticFeedback.current
 val drift=remember(kind){Drift()}
 val sequence=remember(kind){TouchSequence()}
 val notes=remember(kind){if(kind==2 || kind==5)Liora() else null}
 var touching by remember(kind){mutableStateOf(false)}
 val live=remember(kind){mutableStateOf(Offset.Zero)}
 val pose=remember(kind){Pose()}
 var tryUntil by remember(kind){mutableLongStateOf(0L)}
 val latestAction by rememberUpdatedState(action)
 val bounds=remember{IntArray(2)}
 val bufferRatio=remember{floatArrayOf(1f)}
 Box(mod.onSizeChanged{bounds[0]=it.width;bounds[1]=it.height}.clipToBounds().pointerInput(kind,locked,preview,ui.playful){
    if(home){
        detectTapGestures{ui.react();latestAction()}
        return@pointerInput
    }
    awaitEachGesture{
        val down=awaitFirstDown(requireUnconsumed=false)
        val edge=locked && exitBand(down.position.y,size.height.toFloat())
        val touch=PetContact(viewConfiguration.touchSlop)
        val origin=live.value
        down.consume()
        try{
            while(true){
                val event=if(!touch.held && !edge && (locked || preview)){
                    val remaining=(HOLD_MS-(android.os.SystemClock.uptimeMillis()-down.uptimeMillis)).coerceAtLeast(1L)
                    withTimeoutOrNull(remaining){awaitPointerEvent()}
                }else awaitPointerEvent()
                if(event==null){
                    touch.move(HOLD_MS,0f)
                    feedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                    sequence.clear();touching=true;drift.hold(origin.x,origin.y)
                    continue
                }
                val change=event.changes.singleOrNull()?:break
                if(change.id!=down.id || change.isConsumed)break
                val delta=change.position-down.position
                touch.move(if(locked || preview)change.uptimeMillis-down.uptimeMillis else 0,delta.getDistance())
                change.consume()
                if(touch.cancelled)break
                if(!change.pressed){
                    if(touch.tap()){
                        if(edge){sequence.clear();ui.zen=false;break}
                        val double=sequence.pair(change.uptimeMillis,change.position.x,change.position.y,64.dp.toPx())
                        if(ui.playful && double)feedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                        ui.react()
                        if(preview && ui.playful)tryUntil=ui.frame+9000000000L
                        if(ui.playful)notes?.greet(double)
                        if(ui.playful)swim.respond((down.position.x-origin.x)*2f/size.width-1f,
                            (down.position.y-origin.y)*2f/size.height-1f,double)
                        if(!locked && !preview)latestAction()
                    }
                    break
                }
                if(touch.dragging && !edge){
                    touching=true
                    sequence.clear()
                    drift.hold((origin.x+delta.x).coerceIn(-size.width*.26f,size.width*.26f),
                        (origin.y+delta.y).coerceIn(-size.height*.27f,size.height*.27f))
                }
            }
        }finally{touching=false}
    }
 }){
    Canvas(Modifier.fillMaxSize()){
        val now=ui.frame
        val w=size.width;val h=size.height
        val light=home || ui.page=="partner"
        val r=if(home)min(w*.35f,h*.50f) else w*.31f
        val y=if(home)h*.616f else h*.53f
        val center=Offset(w*.5f,y)
        if(!light){
            val c=Offset(w*.5f,h*.911f)
            scale(1f,.085f,c){
                drawCircle(Brush.radialGradient(listOf(l.tint(.25f).copy(.21f),Color.Transparent),c,w*.31f),w*.31f,c)
            }
        }
        val span=w*.48f-r
        val n=max(7,(span/4.dp.toPx()).toInt())
        for(side in listOf(-1,1)){
            for(j in 0..n){
                val q=j.toFloat()/n;val x=w/2+side*(r+span*q)
                val arch=max(0f,sin(q*PI.toFloat())).pow(.45f+.65f*l.high)
                val a=l.bar(q)
                val cy=y+side*arch*((l.mid-l.bass)*sin(q*3.14f)+l.high*sin(6.28f*q))*10*density
                val amp=arch*(a*23+l.bass*4+l.level*3)*density
                if(amp>.35f)drawLine(l.tint(.5f+side*.48f*q).copy(.42f+a*.46f),Offset(x,cy-amp),Offset(x,cy+amp),2.dp.toPx(),StrokeCap.Round)
            }
            if(notes==null && l.level>.01f)for(j in 0..1){
                val origin=Offset(w/2+side*(r+span*(.25f+.48f*j)),y*(.84f-.21f*j-l.mid*.2f))
                val c=l.tint(.5f+side*.45f).copy(min(1f,l.level*.75f+l.hit*.25f))
                val d=Offset(side*(2+l.high*4)*density,-13*density)
                val e=Offset(9*density,-3*density)
                drawLine(c,origin+d,origin+d+e,1.6f*density)
                for(o in listOf(origin,origin+e)){
                    drawLine(c,o,o+d,1.6f*density);drawCircle(c,2.6f*density,o-Offset(2*density,0f))
                }
            }
        }
    }
    AndroidView(factory={Ocean(it).also{v->gl=v}},modifier=Modifier.fillMaxSize().layout{view,c->
        // Keep the EGL surface stable while controls animate. The enclosing stage clips it.
        val width=max(c.maxWidth,surface.width);val height=max(c.maxHeight,surface.height)
        val ratio=layerScale(width,height)
        bufferRatio[0]=ratio
        val child=view.measure(Constraints.fixed((width*ratio).roundToInt(),(height*ratio).roundToInt()))
        layout(c.maxWidth,c.maxHeight){
            val x=(c.maxWidth-width)/2;val y=(c.maxHeight-height)/2
            if(ratio==1f)child.place(x,y)
            else child.placeWithLayer(x,y){
                transformOrigin=TransformOrigin(0f,0f)
                scaleX=width.toFloat()/child.width.coerceAtLeast(1)
                scaleY=height.toFloat()/child.height.coerceAtLeast(1)
            }
        }
    })
    if(ui.extras && notes==null)Details(ui,kind,pose)
 }
 LaunchedEffect(gl,kind){
    var blinkAt=0L
    var next=0L
    var last=0L
    var grip=0f
    snapshotFlow{ui.frame}.collect{now->
        val v=gl?:return@collect
        val dt=if(last==0L)0f else (now-last)/1e9f
        last=now
        val demo=ui.page=="partner" && now<tryUntil
        val energy=if(ui.loop || demo || ui.playing)1f else 0f
        val show=!home && (ui.page=="partner" || ui.page=="play" && lockPartner(ui.scene,ui.zen))
        swim.step(dt,show && ui.playful,energy)
        if(!touching)drift.release(dt)
        grip+=((if(touching)1f else 0f)-grip)*(1f-exp(-12f*dt))
        live.value=Offset(drift.x,drift.y)
        if(v.width==0 || v.height==0)return@collect
        if(now>blinkAt+180000000)blinkAt=now+kotlin.random.Random.nextLong(2800,6100)*1000000L
        if(ui.extras && (ui.playing || ui.loop)){
            if(next==0L)next=now+6500000000L
            if(now>next && now-ui.burst>8500000000L && (l.hit>.19f || l.level>.18f)){
                ui.burst=now
                next=now+kotlin.random.Random.nextLong(14,25)*1000000000L
            }
        }
        val age=(now-ui.burst)/1e9f
        val expression=ui.expression(now)
        val happy=if(ui.extras && age in 0f..1f)(1f-abs(age-.43f)/.28f).coerceIn(0f,1f) else 0f
        val blink=max(max(happy,swim.wink),(1f-abs((now-blinkAt)/90000000f-1)).coerceIn(0f,1f))
        val w=bounds[0].toFloat();val h=bounds[1].toFloat()
        if(w<=0f || h<=0f)return@collect
        val side=if(home)min(w*1.02f,h*1.43f) else min(w*1.08f,h*1.14f)
        val x=if(home)0f else live.value.x+sin(l.body*.85f)*w*.024f
        val y=if(home)h*.756f-84*side/640-h*.5f else live.value.y+h*(sin(l.body*1.77f)*.02f-ui.tap*.048f-l.bass*.026f)
        val dragFactor=1f-.85f*grip
        val room=if(home)1f else (.63f+1.05f*(h/side-.88f)).coerceIn(.61f,1.85f)
        val scale=swim.zoom+expression*(if(home).022f else .016f)-.055f*grip
        val maxX=max(.03f,w/side*.5f-.38f*scale)
        val maxY=max(.04f,h/side*.5f-.36f*scale)
        val ox=swim.dx*dragFactor+swim.pressX
        val oy=(swim.dy*dragFactor+swim.pressY)*room
        pose.dx=x+side*maxX*tanh(ox/maxX)
        pose.dy=y+side*maxY*tanh(oy/maxY)
        pose.side=side*scale
        pose.angle=swim.lean+swim.tilt
        notes?.step(dt,l,ui.seaNotes && (ui.playing || ui.loop),home,
            w*.5f+pose.dx,h*.5f+pose.dy,pose.side,pose.angle,w,h)
        v.drawPet(kind,l,blink,pose.dx,pose.dy,pose.side/min(w,h),
            ui.tap*.45f+.17f*expression,swim.bend,swim.stroke,pose.angle,swim.joy,notes,w,h,bufferRatio[0])
    }
 }
}

@Composable fun Cover(t:Track?,mod:Modifier,large:Boolean=false){
 val path=t?.cover.orEmpty()
 var image by remember(path,large){mutableStateOf<ImageBitmap?>(null)}
 LaunchedEffect(path,large){
    image=if(path.isEmpty())null else withContext(Dispatchers.IO){android.graphics.BitmapFactory.decodeFile(path+if(large)"1000.jpg" else "160.jpg")?.asImageBitmap()}
 }
 Box(mod.background(Brush.linearGradient(listOf(Color(0xff2baede),Color(0xff405cbe),Color(0xff172d71)))),contentAlignment=Alignment.Center){
    val b=image
    if(b!=null)Image(b,null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
    else Canvas(Modifier.fillMaxSize()){
        val w=size.width;val h=size.height
        drawCircle(Brush.radialGradient(listOf(Color(0xfffff9ed),Color(0x99f3ceff),Color.Transparent),Offset(w*.73f,h*.43f),h*.54f),h*.54f,Offset(w*.73f,h*.43f))
        drawCircle(Color(0xfffff6df),h*.112f,Offset(w*.73f,h*.43f))
        repeat(5){j->
            val path=Path().apply{
                moveTo(0f,h)
                for(i in 0..80){
                    val x=i/80f
                    lineTo(x*w,h*(.54f+.08f*j+.066f*sin(6*x+j*.8f)+.018f*cos(17*x+j)+.15f*(x-.5f)))
                }
                lineTo(w,h);close()
            }
            drawPath(path,Color(0xff072153).copy(.16f+j*.12f))
        }
    }
 }
}

@Composable fun Song(ui:Ui,t:Track,click:()->Unit){
 Row(Modifier.fillMaxWidth().clickable{click()}.padding(vertical=8.dp),verticalAlignment=Alignment.CenterVertically){
    Cover(t,Modifier.size(49.dp).clip(RoundedCornerShape(13.dp)))
    Column(Modifier.padding(horizontal=12.dp).weight(1f)){
        Text(t.title,color=if(ui.current?.id==t.id)Blue else Ink,fontWeight=FontWeight.SemiBold,fontSize=16.sp,maxLines=2,overflow=TextOverflow.Ellipsis)
        Label(t.artist.ifBlank{"未知歌手"},13,Mist,false,Modifier.basicMarquee())
        if(hasHiName(t.file) || t.badge().startsWith("Hi-Res"))Label(t.badge(),11,Blue)
    }
    Label(clock(t.duration),12,Mist)
    Btn(I.MoreVert,"曲目菜单",Mist){ui.more(t)}
 }
 HorizontalDivider(color=Mist.copy(.12f))
}

@Composable fun Home(ui:Ui,wide:Boolean){
 val recent=ui.recentRows
 val current=ui.current?.takeIf{c->recent.any{it.id==c.id}}?:recent.firstOrNull()
 BoxWithConstraints(Modifier.fillMaxSize()){
    val layout=geometry(maxWidth.value,maxHeight.value,ui.hinge)
    val height=layout.stage.dp
    val ledge=layout.ledge.dp
    val card:@Composable ()->Unit={
        Box(Modifier.fillMaxWidth().height(if(wide)minOf(260.dp,maxHeight*.32f) else minOf(186.dp,maxWidth*.49f)).shadow(9.dp,RoundedCornerShape(19.dp)).clip(RoundedCornerShape(19.dp)).clickable{if(current==null)ui.pick() else {if(current.id!=ui.current?.id)ui.play(recent);ui.navigate("play")}}){
            Cover(current,Modifier.fillMaxSize(),true)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent,Color(0xb000153c)))))
            Row(Modifier.align(Alignment.BottomStart).padding(16.dp),verticalAlignment=Alignment.CenterVertically){
                Column(Modifier.weight(1f)){
                    Label(current?.title?:"添加本地音乐",21,White,true)
                    Label(current?.artist?.ifBlank{"未知歌手"}?:"选择一首歌，唤醒音乐伙伴",13,Snow)
                }
                FilledIconButton(onClick={if(current!=null && ui.current?.id!=current.id)ui.play(recent) else if(current==null)ui.pick() else ui.toggle()},colors=IconButtonDefaults.filledIconButtonColors(containerColor=Snow,contentColor=Ink)){
                    Icon(if(current==null)I.Add else if(ui.playing && current.id==ui.current?.id)I.Pause else I.PlayArrow,"播放或暂停")
                }
            }
        }
    }
    Column(Modifier.padding(top=ledge).fillMaxSize().clip(RoundedCornerShape(topStart=26.dp,topEnd=26.dp)).background(Brush.verticalGradient(listOf(Snow.copy(.89f),Color(0xffe5eeff).copy(.8f)))).padding(horizontal=17.dp)){
        Spacer(Modifier.height(minOf(height*.176f,53.dp)))
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
            Label(if(recent.any{it.played>0})"最近播放" else "我的音乐",21,Ink,true,Modifier.weight(1f))
            TextButton(onClick={ui.group="全部";ui.navigate("library")}){Text("全部曲目 ›")}
        }
        Row(Modifier.fillMaxSize()){
            if(wide){Box(Modifier.weight(1f)){card()};Spacer(Modifier.width(ui.gap.dp))}
            val keys=remember(wide,recent){if(recent.isEmpty())emptyList() else (if(wide)emptyList() else listOf("header"))+recent.map{it.id}}
            LazyColumn(Modifier.weight(1f),state=ui.pageList("home",keys)){
                if(!wide)item(key="header"){card();Spacer(Modifier.height(12.dp))}
                itemsIndexed(recent,key={_,t->t.id}){i,t->Song(ui,t){ui.play(recent,i)}}
                if(recent.isEmpty())item{TextButton(onClick={ui.navigate("add")}){Icon(I.FolderOpen,null);Text("  从文件夹导入")}}
            }
        }
    }
    Stage(ui,true,Modifier.padding(top=40.dp).fillMaxWidth().height(height)){ui.navigate("play")}
    Row(Modifier.fillMaxWidth().padding(start=17.dp,end=6.dp),verticalAlignment=Alignment.CenterVertically){
        Icon(I.Waves,null,tint=Blue);Label("  聆汐",22,Ink,true,Modifier.weight(1f))
        Btn(I.Search,"搜索"){ui.group="全部";ui.navigate("library")}
        Btn(I.Settings,"设置"){ui.navigate("settings")}
    }
 }
}
