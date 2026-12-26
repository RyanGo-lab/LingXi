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

import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.hapticfeedback.HapticFeedbackType

import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign

val Foam=Color(0xffb2ebff)
val Pearl=Color(0xffedf7ff)
val Dusk=Color(0xffb1c5e1)
internal val playerInk get()=if(!Appearance.night)Depth else Pearl
internal val playerMuted get()=if(!Appearance.night)Color(0xff385878) else Dusk
internal val playerAccent get()=if(!Appearance.night)Color(0xff2159a2) else Foam
fun Modifier.marine(radius:Int=28):Modifier{
 val shape=RoundedCornerShape(radius.dp)
 return clip(shape).background(Brush.linearGradient(listOf(Color(0x55345c8b),Color(0x40162749),Color(0x39273760))))
    .border(1.dp,Brush.linearGradient(listOf(White.copy(.23f),White.copy(.055f),Foam.copy(.13f))),shape)
}
@Composable fun Progress(ui:Ui){
 val p=ui.p
 var pos by remember{mutableLongStateOf(0L)}
 var pending by remember{mutableFloatStateOf(-1f)}
 LaunchedEffect(p){while(isActive){pos=p.currentPosition;delay(175)}}
 ui.revision
 val duration=p.duration.takeIf{it>0}?:ui.current?.duration?.coerceAtLeast(0L)?:0L
 val current=if(pending>=0)(pending*duration).toLong() else pos
 Row(Modifier.fillMaxWidth().height(46.dp),verticalAlignment=Alignment.CenterVertically){
    Label(clock(current),11,if(pending>=0)playerAccent else playerMuted)
    Canvas(Modifier.padding(horizontal=12.dp).weight(1f).fillMaxHeight()
      .semantics{
          contentDescription="播放进度"
          if(duration>0){
              progressBarRangeInfo=ProgressBarRangeInfo((current.toFloat()/duration).coerceIn(0f,1f),0f..1f)
              setProgress{p.seekTo((it.coerceIn(0f,1f)*duration).toLong());true}
          }
      }.pointerInput(duration){
        detectTapGestures{seekTarget(it.x,size.width,duration)?.let{v->p.seekTo(v)}}
    }.pointerInput(duration){
        detectHorizontalDragGestures(onDragEnd={if(pending>=0 && duration>0)p.seekTo((pending*duration).toLong());pending=-1f},
            onDragCancel={pending=-1f}){change,_->pending=(change.position.x/size.width).coerceIn(0f,1f);change.consume()}
    }){
        ui.frame
        val q=if(pending>=0)pending else (p.currentPosition.toFloat()/max(1L,duration)).coerceIn(0f,1f)
        val n=max(1,(size.width/4.4.dp.toPx()).toInt())
        for(i in 0 until n){
            val f=(i+.5f)/n;val x=size.width*f
            val amp=(1.1f+12.5f*ui.lights.bar(abs(f-.5f)*2))*density
            drawLine(if(f<=q)if(!Appearance.night)androidx.compose.ui.graphics.lerp(ui.lights.tint(f),Depth,.42f) else ui.lights.tint(f) else playerMuted.copy(.36f),Offset(x,center.y-amp),Offset(x,center.y+amp),2.25f*density,StrokeCap.Round)
        }
        val head=Offset(q*size.width,center.y)
        val r=if(pending>=0)7f else 4f
        drawCircle(Brush.radialGradient(listOf(playerAccent.copy(.55f),Color.Transparent),head,r*3*density),r*3*density,head)
        drawCircle(playerInk,r*density,head)
    }
    Label(if(duration>0)clock(duration) else "–:––",11,playerMuted)
 }
}

@Composable fun Deck(ui:Ui){
 val t=ui.current;val p=ui.p
 val panel=if(Appearance.night)Modifier.clip(RoundedCornerShape(26.dp))
    .background(Brush.verticalGradient(listOf(Color(0xb8204263),Color(0xc4091d37)))) else Modifier
 Column(Modifier.fillMaxWidth().then(panel)
    .padding(horizontal=17.dp,vertical=12.dp)){
    Row(verticalAlignment=Alignment.CenterVertically){
        Cover(t,Modifier.size(50.dp).clip(RoundedCornerShape(14.dp)).border(.8.dp,White.copy(.27f),RoundedCornerShape(14.dp)).clickable{ui.navigate("library")})
        Column(Modifier.padding(start=11.dp,end=2.dp).weight(1f).clickable{if(t!=null)ui.more(t) else ui.pick()}){
            Text(t?.title?:"选择本地音乐",color=playerInk,fontSize=17.sp,fontWeight=FontWeight.SemiBold,maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.basicMarquee(iterations=Int.MAX_VALUE))
            Label(t?.artist?.ifBlank{"未知歌手"}?:"聆汐",12,playerMuted,false,Modifier.basicMarquee())
            if(t!=null)TrackStamp(t)
        }
        Btn(if(t?.favorite==true)I.Favorite else I.FavoriteBorder,"收藏",if(t?.favorite==true)(if(Appearance.night)Color(0xffffa2c4) else Color(0xffb53864)) else playerInk){if(t!=null)ui.like(t)}
        Btn(I.MoreHoriz,"曲目资料与刮削",playerInk){if(t!=null)ui.more(t) else ui.pick()}
    }
    Progress(ui)
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
        ui.revision
        val mode=if(p.shuffleModeEnabled)3 else p.repeatMode
        val names=listOf("顺序播放","单曲循环","列表循环","随机播放")
        Btn(listOf(I.East,I.RepeatOne,I.Repeat,I.Shuffle)[mode],names[mode],playerMuted){
            val next=listOf(2,3,1,0)[mode]
            p.shuffleModeEnabled=next==3;p.repeatMode=when(next){1->Player.REPEAT_MODE_ONE;2->Player.REPEAT_MODE_ALL;else->Player.REPEAT_MODE_OFF}
            android.widget.Toast.makeText(ui.app,names[next],android.widget.Toast.LENGTH_SHORT).show()
        }
        IconButton(onClick={ui.skip(false)}){Icon(I.SkipPrevious,"上一首",Modifier.size(29.dp),tint=playerInk)}
        Box(Modifier.size(58.dp).clip(CircleShape).background(Brush.linearGradient(if(Appearance.night)listOf(White,Color(0xffc1eaff)) else listOf(Color(0xff3185ab),Color(0xff374d97)))).border(1.dp,White.copy(.44f),CircleShape)
            .clickable{ui.toggle()},contentAlignment=Alignment.Center){
            Icon(if(ui.playing)I.Pause else I.PlayArrow,if(ui.playing)"暂停" else "播放",Modifier.size(30.dp),tint=if(Appearance.night)Depth else Pearl)
        }
        IconButton(onClick={ui.skip(true)}){Icon(I.SkipNext,"下一首",Modifier.size(29.dp),tint=playerInk)}
        Btn(I.QueueMusic,"播放队列",playerAccent){ui.sheet="queue"}
    }
 }
}

@Composable private fun Modes(ui:Ui,modifier:Modifier){
 BoxWithConstraints(modifier.height(49.dp)){
    val w=maxWidth/3
    val shift by animateDpAsState(w*ui.scene.ordinal,tween(315),label="mode")
    Row(Modifier.fillMaxSize()){
        Scene.entries.forEach{scene->
            val selected=ui.scene==scene
            val ink by animateColorAsState(if(selected)playerInk else playerMuted.copy(if(!Appearance.night).89f else .74f),tween(260),label="tab")
            Box(Modifier.fillMaxHeight().weight(1f).clip(CircleShape).semantics{this.selected=selected;contentDescription=scene.title}.clickable{ui.show(scene)},contentAlignment=Alignment.Center){
                Text(scene.label,color=ink,fontSize=15.sp,fontWeight=if(selected)FontWeight.Bold else FontWeight.Normal,letterSpacing=1.sp,maxLines=1)
            }
        }
    }
    Canvas(Modifier.align(Alignment.BottomStart).offset{xOffset(shift)}.width(w).height(10.dp)){
        val x=center.x;val r=11.dp.toPx()
        drawLine(Brush.horizontalGradient(listOf(Color.Transparent,playerAccent,Color.Transparent),x-r*1.35f,x+r*1.35f),Offset(x-r*1.35f,center.y),Offset(x+r*1.35f,center.y),2.2.dp.toPx(),StrokeCap.Round)
        drawCircle(playerInk,1.6.dp.toPx())
    }
 }
}
private fun Density.xOffset(x:Dp)=IntOffset(x.roundToPx(),0)

@Composable fun SceneContent(ui:Ui,mod:Modifier,surface:IntSize,normal:IntSize){
 val scene=ui.scene
 val feedback=LocalHapticFeedback.current
 var preview by remember{mutableStateOf(Offset.Zero)}
 val x by animateFloatAsState(preview.x,spring(.85f,540f),label="pan")
 val y by animateFloatAsState(preview.y,spring(.85f,540f),label="slide")
 val focus=remember{Animatable(1f)}
 val song=ui.current?.id
 LaunchedEffect(scene,song){
    focus.snapTo(.0f)
    focus.animateTo(1f,tween(400,easing=CubicBezierEasing(.17f,.74f,.25f,1f)))
 }
 val layer=Modifier.fillMaxSize().graphicsLayer{
    val f=focus.value
    alpha=.48f+.52f*f
    scaleX=.986f+.014f*f;scaleY=scaleX
    translationX=x;translationY=y+7*density*(1-f)
 }
 Box(mod,contentAlignment=Alignment.Center){
    Box(Modifier.fillMaxSize().pointerInput(scene,ui.zen){
        if(lockPartner(scene,ui.zen))return@pointerInput
        awaitEachGesture{
            val down=awaitFirstDown(requireUnconsumed=false,pass=PointerEventPass.Initial)
            val h=size.height.toFloat()
            val strip=if(scene==Scene.WORDS)minOf(61.dp.toPx(),h*.17f) else minOf(h*.235f,160.dp.toPx())
            val edge=down.position.y>=h-strip || down.position.y<minOf(44.dp.toPx(),h*.10f)
            var direction:Flick?=null
            var delta=Offset.Zero
            var released=false
            var horizontal=false
            try{
                while(true){
                    val event=awaitPointerEvent(PointerEventPass.Initial)
                    if(event.changes.size!=1)break
                    val change=event.changes.first()
                    if(change.id!=down.id || change.isConsumed)break
                    delta=change.position-down.position
                    if(direction==null && delta.getDistance()>viewConfiguration.touchSlop){
                        direction=flick(delta.x,delta.y,viewConfiguration.touchSlop)
                        if(direction==null)break
                        horizontal=direction==Flick.LEFT || direction==Flick.RIGHT
                        if(!edge && (!horizontal || scene==Scene.LIFE))break
                    }
                    if(direction!=null){
                        change.consume()
                        val limit=17.dp.toPx()
                        preview=if(horizontal)Offset((delta.x*.16f).coerceIn(-limit,limit),0f)
                            else Offset(0f,(delta.y*.16f).coerceIn(-limit,limit))
                    }
                    if(!change.pressed){released=true;break}
                }
                if(released && direction!=null && direction==flick(delta.x,delta.y,43.dp.toPx())){
                    feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if(horizontal)ui.show(scene.nextBy(direction)) else ui.skip(direction==Flick.UP)
                }
            }finally{preview=Offset.Zero}
        }
    }){
        Box(layer){
            when(scene){
                Scene.LIFE->Stage(ui,false,Modifier.fillMaxSize(),surface,normal){ui.zen=!ui.zen}
                Scene.WORDS->Lyrics(ui)
                Scene.RECORD->Box(Modifier.fillMaxSize().pointerInput(Unit){detectTapGestures{ui.zen=!ui.zen}}){DiscArt(ui)}
            }
        }
    }
 }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable fun PlayerPage(ui:Ui,wide:Boolean){
 val screenDensity=LocalDensity.current
 val insets=WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout).asPaddingValues()
 val top=insets.calculateTopPadding()
 val bottom=insets.calculateBottomPadding()
 val start=insets.calculateLeftPadding(androidx.compose.ui.unit.LayoutDirection.Ltr)
 val end=insets.calculateRightPadding(androidx.compose.ui.unit.LayoutDirection.Ltr)
 val visible by animateFloatAsState(if(ui.zen)0f else 1f,tween(440,easing=FastOutSlowInEasing),label="controls")
 var deckHeight by remember{mutableStateOf(202.dp)}
 val opacity=visible*visible
 BoxWithConstraints(Modifier.fillMaxSize()){
    val side=maxWidth>=620.dp && ui.sheet=="queue" && ui.hinge==0f
    val reserve by animateDpAsState(if(side)minOf(maxWidth*.46f,399.dp) else 0.dp,tween(340),label="drawer")
    val landscape=maxHeight<415.dp && maxWidth>maxHeight
    val rail=if(landscape && !side)maxWidth*.48f else 0.dp
    val margin=if(wide)24.dp else 11.dp
    val clear=if(ui.zen && ui.scene==Scene.WORDS)1f else visible
    val lower=when{
        rail>0.dp->bottom
        ui.hinge>0->maxOf(bottom+deckHeight,maxHeight-ui.hinge.dp+10.dp)
        else->bottom+deckHeight
    }
    val normal=with(screenDensity){
        IntSize((maxWidth-start-end-rail).roundToPx().coerceAtLeast(1),
            (maxHeight-top-53.dp-lower).roundToPx().coerceAtLeast(1))
    }
    val surface=if(ui.scene==Scene.LIFE)IntSize(constraints.maxWidth,constraints.maxHeight) else IntSize.Zero
    SceneContent(ui,Modifier.fillMaxSize().padding(start=start*clear,end=reserve+(end+rail)*clear,
        top=(top+53.dp)*visible,bottom=lower*visible),surface,normal)
    if(visible>.001f && !lockPartner(ui.scene,ui.zen)){
        Row(Modifier.align(Alignment.TopCenter).padding(start=start+7.dp,end=end+reserve+7.dp,top=top).fillMaxWidth().graphicsLayer{alpha=opacity;translationY=-12*screenDensity.density*(1-visible)},verticalAlignment=Alignment.CenterVertically){
            Btn(I.KeyboardArrowDown,"收起",playerInk){ui.exit()}
            Spacer(Modifier.weight(1f))
            Modes(ui,Modifier.widthIn(max=226.dp).fillMaxWidth(.68f))
            Spacer(Modifier.weight(1f))
            Btn(I.Fullscreen,"沉浸",playerInk){ui.zen=true}
        }
        Box(Modifier.align(if(rail>0.dp)Alignment.CenterEnd else Alignment.BottomCenter)
            .padding(start=start,end=end+reserve,bottom=bottom)
            .then(if(rail>0.dp)Modifier.width(rail) else Modifier.fillMaxWidth()).onSizeChanged{deckHeight=with(screenDensity){it.height.toDp()}}
            .graphicsLayer{alpha=opacity;translationY=22*screenDensity.density*(1-visible)}.padding(horizontal=margin,vertical=10.dp),contentAlignment=Alignment.Center){
            Box(Modifier.widthIn(max=546.dp)){Deck(ui)}
        }
    }
    if(ui.zen && ui.scene!=Scene.RECORD)Box(Modifier.align(Alignment.TopEnd).padding(top=top+5.dp,end=end+8.dp)){
        Btn(I.FullscreenExit,"退出沉浸",playerInk.copy(.83f)){ui.zen=false}
    }
 }
}
