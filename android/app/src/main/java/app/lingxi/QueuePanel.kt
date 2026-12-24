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

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.*
import androidx.media3.common.MediaItem

private data class Removed(val item:MediaItem,val at:Int,val next:String?,val prev:String?)
private class DragSong{
 var id by mutableStateOf("")
 var from by mutableIntStateOf(-1)
 var target by mutableIntStateOf(-1)
 var pixels by mutableFloatStateOf(0f)
 var edge by mutableFloatStateOf(0f)
 fun cancel(){id="";from=-1;target=-1;pixels=0f;edge=0f}
 fun update(scroll:Float,row:Float,last:Int){
    if(from<0)return
    pixels=(pixels+scroll).coerceIn(-from*row,(last-from).coerceAtLeast(0)*row)
    target=(from+(pixels/row).roundToInt()).coerceIn(0,last.coerceAtLeast(0))
 }
 fun translation(i:Int,row:Float)=when{
    from<0->0f
    i==from->pixels
    i>from && i<=target->-row
    i<from && i>=target->row
    else->0f
 }
}
@Composable fun QueueOverlay(ui:Ui){
 val open=ui.sheet=="queue"
 BoxWithConstraints(Modifier.fillMaxSize()){
    val side=maxWidth>=620.dp && ui.hinge==0f
    val w=if(side)minOf(maxWidth*.46f,399.dp) else minOf(maxWidth,560.dp)
    AnimatedVisibility(open,enter=fadeIn(tween(250)),exit=fadeOut(tween(200))){
        Box(Modifier.fillMaxSize().background(Color(0xff030c22).copy(if(side).18f else .54f))
            .clickable(interactionSource=remember{MutableInteractionSource()},indication=null){ui.sheet=""})
    }
    AnimatedVisibility(open,modifier=Modifier.align(if(side)Alignment.CenterEnd else Alignment.BottomCenter),
        enter=if(side)slideInHorizontally(tween(320)){it}+fadeIn() else slideInVertically(tween(340)){it}+fadeIn(),
        exit=if(side)slideOutHorizontally(tween(235)){it}+fadeOut() else slideOutVertically(tween(250)){it}+fadeOut()){
        val shape=RoundedCornerShape(29.dp)
        Box(Modifier.width(w).fillMaxHeight(if(side).98f else .83f).windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal=if(side)10.dp else 7.dp,vertical=7.dp).shadow(18.dp,shape).clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xff203f69),Color(0xff142947),Color(0xff0b182e))))
            .border(1.dp,Brush.linearGradient(listOf(Foam.copy(.46f),White.copy(.06f),White.copy(.18f))),shape)
            .clickable(indication=null,interactionSource=remember{MutableInteractionSource()}){}){
            Canvas(Modifier.fillMaxSize()){
                val c=Offset(size.width*.09f,0f)
                drawCircle(Brush.radialGradient(listOf(Color(0x4674c8ff),Color.Transparent),c,size.width*.92f),size.width*.92f,c)
            }
            QueueBody(ui,side)
        }
    }
 }
}
@Composable private fun QueueBody(ui:Ui,side:Boolean){
 val p=ui.p
 val tracks=remember(ui.stored){ui.stored.associateBy{it.id}}
 val rows=remember(ui.revision,p){List(p.mediaItemCount){p.getMediaItemAt(it)}}
 val ids=remember(rows){rows.map{it.mediaId}}
 val current=p.currentMediaItemIndex
 val duplicateIndexes=remember(ids,current){
    val seen=mutableSetOf<String>()
    ids.getOrNull(current)?.let{seen.add(it.substringBefore('/'))}
    ids.indices.filter{i->i!=current && !seen.add(ids[i].substringBefore('/'))}
 }
 val length=remember(rows,tracks){rows.sumOf{tracks[it.mediaId.substringBefore('/')]?.duration?:0}}
 val list=ui.pageList("queue",ids,(current-2).coerceAtLeast(0))
 val scope=rememberCoroutineScope()
 val drag=remember{DragSong()}
 val feedback=LocalHapticFeedback.current
 var removed by remember{mutableStateOf<Removed?>(null)}
 var clear by remember{mutableStateOf(false)}
 val density=LocalDensity.current
 val item=with(density){68.dp.toPx()}
 fun remove(id:String){
    val i=ids.indexOf(id)
    if(i<0 || i>=p.mediaItemCount || p.getMediaItemAt(i).mediaId!=id)return
    removed=Removed(rows[i],i,ids.getOrNull(i+1),ids.getOrNull(i-1))
    p.removeMediaItem(i)
 }
 LaunchedEffect(removed){if(removed!=null){delay(7000);removed=null}}
 LaunchedEffect(ids){drag.cancel()}
 LaunchedEffect(drag.id){
    if(drag.from>=0)while(isActive){
        withFrameNanos{}
        if(drag.edge!=0f)drag.update(list.scrollBy(drag.edge),item,rows.lastIndex)
    }
 }
 Column(Modifier.fillMaxSize().padding(horizontal=13.dp)){
    if(!side){
        var down by remember{mutableFloatStateOf(0f)}
        Box(Modifier.fillMaxWidth().height(24.dp).pointerInput(Unit){
            detectVerticalDragGestures(onDragStart={down=0f},onDragEnd={if(down>42.dp.toPx())ui.sheet=""}){_,y->down+=y}
        },contentAlignment=Alignment.Center){Box(Modifier.width(36.dp).height(3.dp).background(Foam.copy(.37f),CircleShape))}
    }else Spacer(Modifier.height(14.dp))
    Row(Modifier.padding(start=7.dp),verticalAlignment=Alignment.CenterVertically){
        Column(Modifier.weight(1f)){
            Label("播放队列",20,Pearl,true)
            Label(rows.size.toString()+" 首"+(if(length>0)"   ·   "+playLength(length) else ""),12,Dusk)
        }
        if(rows.isNotEmpty()){
            Btn(I.MyLocation,"定位正在播放",Foam){scope.launch{list.animateScrollToItem((p.currentMediaItemIndex-1).coerceIn(0,rows.lastIndex))}}
            Btn(I.DeleteSweep,"清空队列",Dusk){clear=true}
        }
        Btn(I.Close,"关闭队列",Pearl){ui.sheet=""}
    }
    Spacer(Modifier.height(12.dp))
    if(duplicateIndexes.isNotEmpty() && !clear)TextButton(onClick={
        if(p.mediaItemCount==ids.size && p.currentMediaItemIndex==current &&
            ids.indices.all{p.getMediaItemAt(it).mediaId==ids[it]}){
            duplicateIndexes.asReversed().forEach{p.removeMediaItem(it)}
        }
    }){Text("移除队列中重复的 ${duplicateIndexes.size} 项",color=Foam,fontSize=13.sp)}
    if(clear){
        Column(Modifier.fillMaxWidth().marine(18).padding(14.dp)){
            Text("清空队列并停止播放？曲库中的原曲会保留。",color=Pearl,fontSize=14.sp)
            Row(Modifier.align(Alignment.End)){
                TextButton(onClick={clear=false}){Text("取消",color=Foam)}
                TextButton(onClick={p.clearMediaItems();clear=false;removed=null}){Text("确认清空",color=Color(0xffffbdcd))}
            }
        }
    }
    HorizontalDivider(color=White.copy(.09f))
    if(rows.isEmpty())Column(Modifier.weight(1f).fillMaxWidth(),verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally){
        Icon(I.LibraryMusic,null,Modifier.size(39.dp),tint=Foam);Spacer(Modifier.height(18.dp))
        Label("还没有排队的歌曲",16,Pearl,true)
        TextButton(onClick={ui.navigate("library")}){Text("去曲库选歌",color=Foam)}
    }else LazyColumn(Modifier.weight(1f).fillMaxWidth().clipToBounds(),state=list,contentPadding=PaddingValues(vertical=7.dp),userScrollEnabled=drag.from<0){
        itemsIndexed(rows,key={_,r->r.mediaId}){i,r->
            val id=r.mediaId
            val song=tracks[id.substringBefore('/')]
            val active=i==current
            val held=drag.id==id
            DisposableEffect(id){onDispose{if(drag.id==id)drag.cancel()}}
            var swipe by remember(id){mutableFloatStateOf(0f)}
            val offset by animateFloatAsState(swipe,if(swipe==0f)tween(180) else snap(),label="swipe")
            val shift by animateFloatAsState(if(held)0f else drag.translation(i,item),tween(175),label="move")
            Box(Modifier.height(68.dp).fillMaxWidth().zIndex(if(held)4f else 0f).graphicsLayer{translationY=if(held)drag.pixels else shift}.padding(vertical=3.dp)
                .semantics{customActions=listOf(
                    CustomAccessibilityAction("移除"){remove(id);true},
                    CustomAccessibilityAction("上移"){if(i>0)p.moveMediaItem(i,i-1);true},
                    CustomAccessibilityAction("下移"){if(i<rows.lastIndex)p.moveMediaItem(i,i+1);true}
                )}){
                if(offset<0f)Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(72.dp).clip(round).background(Color(0xff8e415e)),contentAlignment=Alignment.Center){
                    Icon(I.DeleteOutline,"移除",tint=White)
                }
                Row(Modifier.fillMaxSize().graphicsLayer{translationX=offset}
                    .clip(RoundedCornerShape(16.dp))
                    .background(when{held->Color(0xff335c83);offset<0->Color(0xff162c49);active->Foam.copy(.14f);else->Color.Transparent})
                    .pointerInput(id,ids){
                        detectDragGesturesAfterLongPress(onDragStart={
                            drag.from=i;drag.target=i;drag.id=id;feedback.performHapticFeedback(HapticFeedbackType.LongPress)
                        },onDragCancel={drag.cancel()},onDragEnd={
                            if(i<p.mediaItemCount && p.getMediaItemAt(i).mediaId==id && drag.target in 0 until p.mediaItemCount && drag.target!=i)p.moveMediaItem(i,drag.target)
                            drag.cancel()
                        }){change,amount->
                            change.consume()
                            drag.update(amount.y,item,rows.lastIndex)
                            val y=(list.layoutInfo.visibleItemsInfo.find{it.key==id}?.offset?:0)+drag.pixels+item/2
                            drag.edge=when{y<item*.75f->-item*.09f;y>list.layoutInfo.viewportEndOffset-item*.75f->item*.09f;else->0f}
                        }
                    }.pointerInput(id,ids){
                        detectHorizontalDragGestures(onDragCancel={swipe=0f},onDragEnd={if(swipe< -58.dp.toPx())remove(id);swipe=0f}){change,dx->
                            if(drag.from<0){change.consume();swipe=(swipe+dx).coerceIn(-83.dp.toPx(),0f)}
                        }
                    }.clickable{
                        if(i<p.mediaItemCount && p.getMediaItemAt(i).mediaId==id){
                            if(i==p.currentMediaItemIndex)ui.toggle() else {p.seekToDefaultPosition(i);p.prepare();p.play()}
                        }
                    }.padding(horizontal=9.dp),verticalAlignment=Alignment.CenterVertically){
                    Box(contentAlignment=Alignment.Center){
                        Cover(song,Modifier.size(43.dp).clip(RoundedCornerShape(12.dp)))
                        if(active)NowMark(ui)
                    }
                    Column(Modifier.weight(1f).padding(horizontal=11.dp)){
                        Label(song?.title?:r.mediaMetadata.title.toString(),15,if(active)Foam else Pearl,true)
                        Label(song?.artist?.ifBlank{"未知歌手"}?:r.mediaMetadata.artist?.toString().orEmpty(),12,Dusk)
                    }
                    if(song!=null)Label(clock(song.duration),11,Dusk)
                    Spacer(Modifier.width(11.dp));Icon(I.DragHandle,null,Modifier.size(18.dp),tint=Dusk.copy(.54f))
                }
            }
        }
    }
    val undo=removed
    if(undo!=null){
        Row(Modifier.fillMaxWidth().marine(16).padding(start=11.dp),verticalAlignment=Alignment.CenterVertically){
            Label("已移除  "+undo.item.mediaMetadata.title,13,Pearl,false,Modifier.weight(1f))
            TextButton(onClick={
                val index=insertionIndex(ids,undo.next,undo.prev,undo.at)
                if(undo.item.mediaId !in ids)p.addMediaItem(index.coerceAtMost(p.mediaItemCount),undo.item)
                removed=null
            }){Text("撤销",color=Foam)}
        }
    }else if(rows.isNotEmpty())Label("长按拖动排序   ·   左滑移除",11,Dusk,false,Modifier.align(Alignment.CenterHorizontally).padding(vertical=13.dp))
    Spacer(Modifier.height(6.dp))
 }
}
@Composable fun NowMark(ui:Ui){
 Canvas(Modifier.size(43.dp).clip(RoundedCornerShape(12.dp)).background(Ink.copy(.48f))){
    ui.frame
    for(i in 0..3){
        val x=center.x+(i-1.5f)*5*density
        val h=(2.4f+ui.lights.bar(.1f+.2f*i)*8)*density
        drawLine(Foam,Offset(x,center.y-h),Offset(x,center.y+h),2.6f*density,StrokeCap.Round)
    }
 }
}
