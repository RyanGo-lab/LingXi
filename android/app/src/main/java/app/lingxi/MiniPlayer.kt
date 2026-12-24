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

import androidx.compose.foundation.selection.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.draw.clip

@Composable fun Mini(ui:Ui){
    val song=ui.current?:return
    val player=ui.p
    val playing=ui.playing
    val id=player.currentMediaItem?.mediaId
    val duration=player.duration.takeIf{it>0}?:song.duration
    var at by remember(id){mutableLongStateOf(player.currentPosition.coerceAtLeast(0))}
    var target by remember(id){mutableFloatStateOf(-1f)}
    LaunchedEffect(id,playing,ui.revision){
        do{
            at=player.currentPosition.coerceAtLeast(0)
            if(!playing)break
            delay(250)
        }while(isActive)
    }
    val showing=if(target>=0)(duration*target).toLong() else at
    val pos=(showing.toFloat()/max(1L,duration)).coerceIn(0f,1f)
    val pulse by animateFloatAsState(if(playing)1f else 0f,tween(300),label="playing")
    BoxWithConstraints(Modifier.padding(horizontal=14.dp).fillMaxWidth().glass(22)
        .background(Brush.horizontalGradient(listOf(Lagoon.copy(.09f),White.copy(.12f),Iris.copy(.072f))))){
        val compact=maxWidth<335.dp
        val side=if(compact)42.dp else 46.dp
        Row(Modifier.fillMaxWidth().padding(start=8.dp,end=4.dp,top=6.dp,bottom=17.dp),verticalAlignment=Alignment.CenterVertically){
            Row(Modifier.weight(1f).clickable{ui.navigate("play")},verticalAlignment=Alignment.CenterVertically){
                Box(Modifier.size(side).graphicsLayer{
                    ui.meter.stamp
                    val kick=ui.meter.impact.coerceIn(0f,1f)*pulse
                    val lift=ui.meter.bands[2].coerceIn(0f,1f)*pulse
                    scaleX=1f+.021f*kick+.009f*lift
                    scaleY=scaleX
                    translationY=-density*(.55f*kick+.17f*lift)
                    rotationZ=-.45f*kick
                }.clip(RoundedCornerShape(14.dp))){
                    androidx.compose.animation.Crossfade(song,animationSpec=tween(300),label="cover"){Cover(it,Modifier.fillMaxSize())}
                }
                Column(Modifier.weight(1f).padding(horizontal=9.dp)){
                    Label(song.title,if(compact)14 else 15,Ink,true,Modifier.basicMarquee())
                    if(target>=0)Label(clock(showing)+" / "+clock(duration),11,Blue,true)
                    else Label(song.artist.ifBlank{song.album.ifBlank{"未知歌手"}},12,Mist,false,Modifier.basicMarquee())
                }
            }
            Box(Modifier.size(44.dp).clip(CircleShape).clickable{ui.toggle()},contentAlignment=Alignment.Center){
                Canvas(Modifier.size(36.dp)){
                    ui.meter.stamp
                    val r=size.width*(.45f+.045f*ui.meter.impact*pulse)
                    drawCircle(currentInk,r)
                    drawCircle(White.copy(.45f),r,style=Stroke(density))
                }
                androidx.compose.animation.Crossfade(playing,animationSpec=tween(150),label="play pause"){
                    Icon(if(it)I.Pause else I.PlayArrow,if(it)"暂停" else "播放",Modifier.size(22.dp),tint=White)
                }
            }
            IconButton(onClick={ui.skip(true)},modifier=Modifier.size(if(compact)36.dp else 42.dp)){Icon(I.SkipNext,"下一首",tint=Ink)}
            IconButton(onClick={ui.sheet="queue"},modifier=Modifier.size(if(compact)36.dp else 42.dp)){Icon(I.QueueMusic,"播放队列",tint=Ink)}
        }
        key(id){
            PlaybackRail(pos,duration,Modifier.align(Alignment.BottomCenter).padding(horizontal=15.dp).fillMaxWidth().height(22.dp),false,
                {target=it},{if(player.currentMediaItem?.mediaId==id){at=it
                    if(player.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM))player.seekTo(it)
                    else player.seekTo(player.currentMediaItemIndex,it)}})
        }
    }
}

@Composable fun PlaybackRail(position:Float,length:Long,mod:Modifier,dark:Boolean,preview:(Float)->Unit,seek:(Long)->Unit){
    val send by rememberUpdatedState(seek)
    val show by rememberUpdatedState(preview)
    var held by remember{mutableStateOf(false)}
    val lift by animateFloatAsState(if(held)1f else 0f,spring(.78f,450f),label="playhead")
    val progress=position.coerceIn(0f,1f)
    Canvas(mod.semantics{
        contentDescription="播放进度"
        progressBarRangeInfo=ProgressBarRangeInfo(progress,0f..1f)
        if(length>0)setProgress{send((it.coerceIn(0f,1f)*length).toLong());true}
    }.pointerInput(length){
        if(length<=0)return@pointerInput
        awaitEachGesture{
            val down=awaitFirstDown(false)
            down.consume()
            fun fraction(x:Float)=((x-6.dp.toPx())/(size.width-12.dp.toPx()).coerceAtLeast(1f)).coerceIn(0f,1f)
            held=true
            show(fraction(down.position.x))
            try{
                while(true){
                    val c=awaitPointerEvent().changes.firstOrNull{it.id==down.id}?:break
                    if(c.isConsumed)break
                    c.consume()
                    val f=fraction(c.position.x)
                    show(f)
                    if(!c.pressed){send((f.toDouble()*length).toLong());break}
                }
            }finally{held=false;show(-1f)}
        }
    }){
        val pad=6*density
        val x=pad+(size.width-2*pad)*progress
        val thumb=Offset(x,center.y)
        val start=Offset(pad,center.y)
        val thickness=(2.35f+lift*1.3f)*density
        drawLine(if(dark)Dusk.copy(.32f) else Mist.copy(.18f),start,Offset(size.width-pad,center.y),thickness,StrokeCap.Round)
        drawLine(Brush.horizontalGradient(listOf(if(dark)Foam else Lagoon,Color(0xff648bf0),Iris)),start,thumb,thickness,StrokeCap.Round)
        val r=(if(dark)5f else 3.25f)+lift*2.7f
        drawCircle(Iris.copy(.17f),r*density*1.55f,thumb)
        drawCircle(White,r*density,thumb)
        drawCircle(if(dark)Foam else Blue,(r-1.45f)*density,thumb)
    }
}

@Composable internal fun TideProgress(mod:Modifier=Modifier.fillMaxWidth(),progress:Float?=null){
    val t=if(progress==null){
        rememberInfiniteTransition(label="loading").animateFloat(0f,1f,
            infiniteRepeatable(tween(1350,easing=LinearEasing)),label="glint")
    }else null
    Canvas(mod.height(6.dp).then(if(progress==null)Modifier.progressSemantics() else Modifier.progressSemantics(progress))){
        val a=Offset(0f,center.y)
        val b=Offset(size.width,center.y)
        drawLine(Mist.copy(.2f),a,b,2.5f*density,StrokeCap.Round)
        if(progress!=null){
            drawLine(currentInk,a,Offset(size.width*progress.coerceIn(0f,1f),center.y),3*density,StrokeCap.Round)
        }else{
            val point=(t!!.value*1.64f-.32f)*size.width
            drawLine(Brush.horizontalGradient(listOf(Color.Transparent,Lagoon,Iris,Color.Transparent),
                point-size.width*.32f,point+size.width*.32f),a,b,3*density,StrokeCap.Round)
        }
    }
}
