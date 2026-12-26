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
    val night=Appearance.night
    val surface=Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart=23.dp,topEnd=23.dp))
        .background(Brush.verticalGradient(if(night)listOf(Color(0xd0153752),Color(0xa6091e39))
            else listOf(Color(0xb2b6dbe8),Color(0x90a4cada))))
        .background(Brush.horizontalGradient(listOf(Lagoon.copy(.095f),Color.Transparent,Iris.copy(.073f))))
        .drawWithCache{
            val sky=Brush.horizontalGradient(listOf(Color.Transparent,White.copy(if(night).36f else .52f),Blue.copy(.32f),Color.Transparent))
            onDrawBehind{drawLine(sky,Offset.Zero,Offset(size.width,0f),2*density)}
        }
    BoxWithConstraints(surface){

        val compact=maxWidth<335.dp
        val side=if(compact)42.dp else 48.dp
        val inset=if(compact)12.dp else 18.dp
        Row(Modifier.align(Alignment.TopCenter).widthIn(max=620.dp).fillMaxWidth().padding(start=inset,end=inset-7.dp,top=10.dp,bottom=22.dp),verticalAlignment=Alignment.CenterVertically){
            Row(Modifier.weight(1f).clickable{ui.navigate("play")},verticalAlignment=Alignment.CenterVertically){
                Box(Modifier.size(side).graphicsLayer{
                    ui.meter.stamp
                    val kick=ui.meter.impact.coerceIn(0f,1f)*pulse
                    val lift=ui.meter.bands[2].coerceIn(0f,1f)*pulse
                    scaleX=1f+.021f*kick+.009f*lift
                    scaleY=scaleX
                    translationY=-density*(.55f*kick+.17f*lift)
                    rotationZ=-.45f*kick
                }.clip(RoundedCornerShape(11.dp))){
                    androidx.compose.animation.Crossfade(song,animationSpec=tween(300),label="cover"){Cover(it,Modifier.fillMaxSize())}
                }
                Column(Modifier.weight(1f).padding(horizontal=9.dp)){
                    Label(song.title,if(compact)14 else 15,Ink,true,Modifier.basicMarquee())
                    if(target>=0)Label(clock(showing)+" / "+clock(duration),11,Blue,true)
                    else Label(song.artist.ifBlank{song.album.ifBlank{"未知歌手"}},12,Mist,false,Modifier.basicMarquee())
                }
            }
                val hit=if(compact)44.dp else 48.dp
                Box(Modifier.size(hit).clip(CircleShape).clickable(onClickLabel=if(playing)"暂停" else "播放"){ui.toggle()},contentAlignment=Alignment.Center){
                    Canvas(Modifier.size(40.dp)){
                        ui.meter.stamp
                        val energy=ui.meter.impact.coerceIn(0f,1f)*pulse
                        val r=size.width*(.455f+.032f*energy)
                        val tint=if(night)Color(0xffa9f3ff) else Color(0xff1b547f)
                        drawCircle(Brush.linearGradient(if(night)listOf(Color(0xffc2fcff),Color(0xff68dbff),Color(0xff9baeff))
                            else listOf(Color(0xff386dc3),Color(0xff344b9e),Color(0xff503faa))),r)
                        drawArc(tint.copy(.55f),209f,110f,false,center-Offset(r,r),Size(r*2,r*2),style=Stroke(.9f*density))
                    }
                    androidx.compose.animation.Crossfade(playing,animationSpec=tween(175),label="transport"){
                        Icon(if(it)I.Pause else I.PlayArrow,if(it)"暂停" else "播放",Modifier.size(if(it)24.dp else 27.dp),tint=if(night)Depth else White)
                    }
                }
                IconButton(onClick={ui.skip(true)},modifier=Modifier.size(hit)){Icon(I.SkipNext,"下一首",Modifier.size(25.dp),tint=Ink)}
                IconButton(onClick={ui.sheet="queue"},modifier=Modifier.size(hit)){Icon(I.QueueMusic,"播放队列",Modifier.size(24.dp),tint=Ink)}
        }
        key(id){
            PlaybackRail(pos,duration,Modifier.align(Alignment.BottomCenter).widthIn(max=620.dp).padding(horizontal=inset-5.dp).fillMaxWidth().height(24.dp),false,
                {target=it},{if(player.currentMediaItem?.mediaId==id){at=it
                    if(player.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM))player.seekTo(it)
                    else player.seekTo(player.currentMediaItemIndex,it)}},ui.meter)
        }
    }
}

@Composable fun PlaybackRail(position:Float,length:Long,mod:Modifier,dark:Boolean,preview:(Float)->Unit,seek:(Long)->Unit,meter:SoundMeter?=null){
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
        if(meter!=null){
            meter.stamp
            val tint=if(Appearance.night)Color(0xff74eaff) else Color(0xff157fac)
            val ink=Brush.horizontalGradient(listOf(tint,Blue,if(Appearance.night)Color(0xffafa8ff) else Iris))
            val stroke=(1.8f+lift)*density
            drawLine(Mist.copy(.27f),start,Offset(size.width-pad,center.y),stroke,StrokeCap.Round)
            drawLine(ink,start,thumb,stroke,StrokeCap.Round)
            // A short live spectrum just behind the playhead. The rest stays a seek track.
            for(j in meter.bands.indices){
                val px=x-(j+2.1f)*3.1f*density
                if(px<pad)break
                val h=(meter.bands[j]*(1f-j*.07f)*6f+meter.impact*1.35f)*density
                if(h>stroke*.4f)drawLine(ink,Offset(px,center.y-h),Offset(px,center.y+h),1.65f*density,StrokeCap.Round)
            }
            val r=(3.3f+lift*2.3f)*density
            drawCircle(if(Appearance.night)White else Blue,r,thumb)
            return@Canvas
        }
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
