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

import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.foundation.interaction.*
import androidx.compose.ui.platform.LocalHapticFeedback

internal val calligraphy=FontFamily(Font(R.font.wenkai,loadingStrategy=FontLoadingStrategy.Async))

// Software canvases (including screenshot capture) do not isolate RenderNode blend modes.
private fun Modifier.lyricLayer(draw:androidx.compose.ui.graphics.drawscope.ContentDrawScope.()->Unit)=drawWithContent{
    val canvas=drawContext.canvas
    if(canvas.nativeCanvas.isHardwareAccelerated)draw()
    else{
        canvas.saveLayer(Rect(Offset.Zero,size),Paint())
        try{draw()}finally{canvas.restore()}
    }
}

@Composable private fun Lettering(ui:Ui,line:Line,focus:Boolean,shift:Int,wide:Boolean,end:Long){
 val text=remember(line){line.text.substringBefore('\n')}
 var layout by remember(text){mutableStateOf<TextLayoutResult?>(null)}
 val timed=focus && line.ms>=0
 val fontSize=if(wide)32 else if(ui.pen)24 else 22
 val ink by androidx.compose.animation.animateColorAsState(if(!Appearance.night)Depth else if(focus)Color(0xfff5fbff) else Color(0xffdbeafa),tween(380),label="lit")
 val font=if(ui.pen)calligraphy else FontFamily.SansSerif 
 Text(text,
    modifier=Modifier.graphicsLayer{compositingStrategy=if(focus)CompositingStrategy.Offscreen else CompositingStrategy.Auto}
        .lyricLayer{
            drawContent()
            val positions=layout
            if(timed && positions!=null && positions.layoutInput.text.text==text && text.isNotEmpty()){
                ui.frame
                val ms=ui.p.currentPosition+shift
                val cursor=sweep(line,ms,end,text.length)
                if(cursor>0f){
                    val index=cursor.toInt().coerceIn(0,text.lastIndex)
                    val f=(cursor-index).coerceIn(0f,1f)
                    val row=positions.getLineForOffset(index)
                    val rect=positions.getBoundingBox(index)
                    val x=if(cursor>=text.length)size.width else rect.left+f*rect.width
                    val top=positions.getLineTop(row)
                    val bottom=positions.getLineBottom(row)
                    val light=ui.lights
                    fun glow(q:Float)=if(!Appearance.night)androidx.compose.ui.graphics.lerp(light.tint(q),Depth,.57f) else androidx.compose.ui.graphics.lerp(light.tint(q),White,(.19f+.17f*light.level).coerceIn(.19f,.38f))
                    val color=Brush.horizontalGradient(listOf(glow(0f),glow(.5f),glow(1f)))
                    if(row>0)clipRect(bottom=top){drawRect(color,blendMode=BlendMode.SrcAtop)}
                    clipRect(top=top,right=x,bottom=bottom){
                        drawRect(color,blendMode=BlendMode.SrcAtop)
                        if(cursor<text.length){
                            val band=22.dp.toPx()
                            drawRect(Brush.horizontalGradient(listOf(Color.Transparent,playerInk.copy(.68f)),x-band,x),
                                blendMode=BlendMode.SrcAtop)
                        }
                    }
                }
            }
        },
    onTextLayout={layout=it},
    style=TextStyle(color=if(!Appearance.night && timed)playerMuted else if(timed)Color(0xffedf3ff) else ink,
        fontFamily=font,fontWeight=if(ui.pen)FontWeight.Normal else FontWeight.Medium,fontSize=fontSize.sp,lineHeight=(fontSize*1.42f).sp,
        letterSpacing=.48.sp,lineBreak=LineBreak.Heading,textAlign=TextAlign.Center,
        shadow=if(focus)Shadow(Color(0x5268cdff),Offset.Zero,19f) else null))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable private fun LyricRow(ui:Ui,line:Line,translation:String?,active:Boolean,dist:Int,plain:Boolean,
    wide:Boolean,shift:Int,end:Long,onSeek:()->Unit,onTools:()->Unit){
    val interaction=remember{MutableInteractionSource()}
    val pressed by interaction.collectIsPressedAsState()
    val focus by animateFloatAsState(if(active)1f else 0f,tween(510,easing=FastOutSlowInEasing),label="lift")
    val press by animateFloatAsState(if(pressed).966f else 1f,spring(.78f,490f),label="press")
    val alphaTarget=when{plain->.92f;active->1f;dist<=1->.72f;dist<=2->.54f;else->.39f}
    val opacity by animateFloatAsState(alphaTarget,tween(425),label="depth")
    Column(Modifier.fillMaxWidth().graphicsLayer{
        val a=focus
        val light=ui.lights
        if(a>0f)ui.frame
        val breath=(.045f*light.level+.03f*light.bass+.016f*light.hit).coerceIn(0f,.079f)*a
        val scale=(if(plain).88f else .844f+.119f*a+breath)*press
        scaleX=scale;scaleY=scale;alpha=if(!Appearance.night)sqrt(opacity) else opacity
        translationY=-a*density*(1.9f*light.level)
    }.combinedClickable(interactionSource=interaction,indication=null,onLongClickLabel="歌词与译文",onLongClick=onTools,
        onClickLabel=if(plain)"歌词与译文" else "从此行播放",onClick=if(plain)onTools else onSeek)
        .padding(vertical=if(wide)15.dp else 11.dp,horizontal=6.dp),
        horizontalAlignment=Alignment.CenterHorizontally){
        Lettering(ui,line,active,shift,wide,end)
        val extra=line.text.substringAfter('\n',"")
        val subtitle=listOfNotNull(extra.takeIf{it.isNotBlank()},translation?.takeIf{it.isNotBlank() && it!=extra}).joinToString("\n")
        if(subtitle.isNotEmpty())Text(subtitle,style=TextStyle(textAlign=TextAlign.Center,lineBreak=LineBreak.Heading,
            color=if(!Appearance.night)playerMuted else if(active)Color(0xffbdeaff) else Color(0xffc1d6f1),fontSize=if(wide)18.sp else 15.sp,
            lineHeight=if(wide)27.sp else 22.sp,letterSpacing=.28.sp),modifier=Modifier.padding(top=5.dp))
    }
}
@Composable fun Lyrics(ui:Ui){
 val t=ui.current
 val raw=t?.lyrics.orEmpty()
 val shift=t?.offset?:0
 var lines by remember(t?.id,raw){mutableStateOf<List<Line>>(emptyList())}
 var ready by remember(t?.id,raw){mutableStateOf(false)}
 val translated=remember(t?.id,raw,ui.chinese,ui.translationRetry){mutableStateMapOf<String,String>()}
 LaunchedEffect(t?.id,raw,ui.chinese,ui.translationRetry,ui.wifiTranslation){
    ui.languageNote=""
    if(t==null){ready=true;return@LaunchedEffect}
    lines=ui.app.bilingual(t).let{rows->if(rows.isNotEmpty() && rows.all{onlyNotice(it.text)})emptyList() else rows}
    ready=true
    if(ui.chinese && lines.isNotEmpty()){
        try{ui.app.translateSong(t,lines,ui.p.currentPosition+shift,{src,dst->translated[src]=dst},{ui.languageNote=it})}
        catch(e:CancellationException){throw e}
        catch(e:Exception){ui.languageNote="暂时无法翻译，原文仍可阅读"}
    }
 }
 val state=ui.pageList("lyrics:"+t?.id,remember(lines){lines.indices.map{it.toString()}})
 val dragged by state.interactionSource.collectIsDraggedAsState()
 var active by remember(t?.id,raw){mutableIntStateOf(-1)}
 var manual by remember(t?.id,raw){mutableStateOf(false)}
 var resume by remember{mutableIntStateOf(0)}
 val plain=lines.firstOrNull()?.ms?.let{it<0}==true
 val haptic=LocalHapticFeedback.current
 LaunchedEffect(dragged,state.isScrollInProgress,manual){
    if(dragged && !plain)manual=true
    if(manual && !dragged && !state.isScrollInProgress){delay(FOLLOW_DELAY);manual=false}
 }
 LaunchedEffect(t?.id,raw,lines,shift){
    if(lines.isEmpty())return@LaunchedEffect
    if(plain)return@LaunchedEffect
    while(isActive){
        active=lyricIndex(lines,ui.p.currentPosition+shift)
        delay(48)
    }
 }
 BoxWithConstraints(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){
    val wide=maxWidth>=590.dp
    val height=maxHeight
    val inset=height*.46f
    val activeText=lines.getOrNull(active)?.text?.substringBefore('\n')
    val currentTranslation=activeText?.let{translated[it]}
    LaunchedEffect(active,manual,inset,lines,raw,currentTranslation,resume){
        if(lines.isEmpty() || manual || plain)return@LaunchedEffect
        if(active<0){state.scrollToItem(0);return@LaunchedEffect}
        if(active !in lines.indices)return@LaunchedEffect
        withFrameNanos{}
        if(state.layoutInfo.visibleItemsInfo.none{it.index==active})state.scrollToItem(active)
        val found=state.layoutInfo.visibleItemsInfo.find{it.index==active}?:return@LaunchedEffect
        val adjust=found.offset+found.size*.5f
        if(abs(adjust)>1f)state.animateScrollBy(adjust,tween(485,easing=CubicBezierEasing(.22f,.75f,.23f,1f)))
    }
    Canvas(Modifier.fillMaxSize()){
        ui.frame
        val l=ui.lights
        val o=Offset(center.x,size.height*.46f)
        val r=min(size.width*.90f,size.height*.60f).coerceAtLeast(1f)
        drawCircle(Brush.radialGradient(listOf(l.tint(.36f).copy(.11f+l.level*.082f),Color.Transparent),o,r),r,o)
        if(!manual && active>=0){
            val d=min(size.width*.5f,r)
            val h=(23f+6f*l.mid)*density
            val color=l.tint(.33f+.2f*l.high).copy(.11f+.076f*l.level)
            if(d>0f)scale(1f,h/d,o){drawCircle(Brush.radialGradient(listOf(color,Color.Transparent),o,d),d,o)}
        }
    }
    if(!ready){CircularProgressIndicator(color=playerAccent)}else if(lines.isEmpty()){
        Instrumental(ui,t)
    }else{
        LazyColumn(Modifier.widthIn(max=728.dp).fillMaxSize().graphicsLayer{compositingStrategy=CompositingStrategy.Offscreen}
            .lyricLayer{
                drawContent()
                drawRect(Brush.verticalGradient(0f to Color.Transparent,.15f to White,.76f to White,1f to Color.Transparent),blendMode=BlendMode.DstIn)
            },state,contentPadding=PaddingValues(start=14.dp,end=14.dp,top=if(plain)height*.13f else inset,bottom=if(plain)height*.18f else height*.54f)){
            itemsIndexed(lines,key={i,_->i.toString()}){i,line->
                LyricRow(ui,line,if(existingChinese(line))null else translated[line.text.substringBefore('\n')],i==active && !plain,
                    if(active<0)1 else abs(active-i),plain,wide,shift,timedEnd(lines,i,(t?.duration?:0)+shift),
                    onSeek={
                        val to=jumpTime(line.ms,shift,t?.duration?:0)
                        ui.p.seekTo(to);ui.p.play();manual=false;active=i;resume++
                    },
                    onTools={if(t!=null){haptic.performHapticFeedback(HapticFeedbackType.LongPress);ui.lyricTools(t)}})
            }
        }
        if(translated.isNotEmpty())Image(painterResource(R.drawable.translate_credit),"Google 翻译",
            Modifier.align(Alignment.BottomEnd).padding(end=12.dp,bottom=5.dp).height(15.dp))
        androidx.compose.animation.AnimatedVisibility(manual && !plain,Modifier.align(Alignment.BottomCenter).padding(bottom=9.dp),
            enter=fadeIn()+slideInVertically{it/3},exit=fadeOut()+slideOutVertically{it/3}){
            TextButton(onClick={manual=false;resume++},colors=ButtonDefaults.textButtonColors(containerColor=Color(0xe3224267))){
                Icon(I.MyLocation,null,Modifier.size(16.dp),tint=Foam)
                Text("  回到当前行",color=Pearl,fontSize=13.sp)
            }
        }
    }
 }
}
