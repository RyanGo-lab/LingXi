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

import java.util.Locale
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.hapticfeedback.HapticFeedbackType

fun displayMark(v:Long)=String.format(Locale.ROOT,"%d:%02d.%02d",v/60000,v/1000%60,v%1000/10)
@Composable fun TimingSheet(ui:Ui,t:Track){
    val p=ui.p
    val scope=rememberCoroutineScope()
    val feedback=LocalHapticFeedback.current
    val rows=remember(t.id,t.lyrics){parseLrc(t.lyrics)}
    val points=remember(t.id,t.lyrics){mutableStateListOf<Long?>().apply{repeat(rows.size){add(null)}}}
    val history=remember{mutableStateListOf<Pair<Int,Long?>>()}
    var index by remember{mutableIntStateOf(0)}
    var note by remember{mutableStateOf("")}
    var now by remember{mutableLongStateOf(0)}
    var preview by remember{mutableFloatStateOf(-1f)}
    var saving by remember{mutableStateOf(false)}
    val current=ui.current?.id==t.id
    val length=if(current)p.duration.takeIf{it>0}?:t.duration else t.duration
    val list=rememberLazyListState()
    val stamps=points.toList()
    val timed=rows.firstOrNull()?.ms?.let{it>=0}==true
    var reference by remember{mutableStateOf<List<Long>?>(null)}
    var looking by remember{mutableStateOf(false)}
    val anchor=history.lastOrNull{points[it.first]!=null}?.first
    val offset=if(timed && anchor!=null)alignedOffset(rows[anchor].ms,points[anchor]!!) else null
    val estimated=remember(stamps,reference,length,t.offset,offset){
        if(timed)rows.map{jumpTime(it.ms,offset?:t.offset,length)}
        else estimateTimeline(rows,stamps,length,reference)
    }
    val ready=if(timed)offset!=null && offset!=t.offset else estimated!=null
    fun retrieve(){
        looking=true;note=""
        scope.launch{
            try{
                val (title,artist)=t.searchName()
                val hits=searchLyrics(ui.app,title,artist,length,0)
                reference=withContext(Dispatchers.Default){
                    hits.filter{it.synced && it.matchFor(title,artist,length).safe}
                        .firstNotNullOfOrNull{matchTimeline(rows,parseLrc(it.words))}
                }
                note=if(reference==null)"未找到逐句一致的版本，可按首句估时" else "已匹配同步时间轴，原文不变"
            }catch(e:CancellationException){throw e}
            catch(e:Exception){note="查询失败 · "+problemName(e)}
            finally{looking=false}
        }
    }
    LaunchedEffect(index){if(index in rows.indices)list.animateScrollToItem((index-1).coerceAtLeast(0))}
    LaunchedEffect(current){while(current && isActive){now=p.currentPosition;delay(80)}}
    fun mark(i:Int,time:Long?,advance:Boolean){
        if(i !in rows.indices)return
        if(time!=null && (time<0 || length>0 && time>=length)){note="超出歌曲时间范围";return}
        if(time!=null && !timed){
            val a=(i-1 downTo 0).firstOrNull{points[it]!=null}
            val b=(i+1..points.lastIndex).firstOrNull{points[it]!=null}
            if(time<0 || length>0 && time>=length || a!=null && time-points[a]!!<30*(i-a) ||
                b!=null && points[b]!!-time<30*(b-i)){
                note="时间应在前后两句之间，请拖动进度后再试";return
            }
        }
        history+=i to points[i]
        points[i]=time;note=""
        feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if(advance)index=(i+1).coerceAtMost(points.lastIndex)
    }
    Dialog(onDismissRequest={ui.sheet=""},properties=DialogProperties(usePlatformDefaultWidth=false)){
        Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(10.dp).widthIn(max=570.dp)
            .fillMaxWidth().fillMaxHeight(.94f).clip(round).background(Sea).border(1.dp,Foam.copy(.24f),round).padding(15.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){
                Column(Modifier.weight(1f)){
                    Label("歌词校时",19,Pearl,true)
                    Label(t.title,12,Dusk)
                }
                Btn(I.Undo,"撤销打点",if(history.isEmpty())Dusk else Foam){
                    if(history.isNotEmpty()){
                        val (i,old)=history.removeAt(history.lastIndex)
                        points[i]=old;index=i;note=""
                    }
                }
                Btn(I.Close,"关闭",White){ui.sheet=""}
            }
            Row(verticalAlignment=Alignment.CenterVertically){
                Text(if(timed)"选中一句，在唱到句首时点「对齐此句」，整首同步移动。"
                    else "可先找同步轴，或在第一句开唱时点「对齐此句」估算整首。",
                    fontSize=13.sp,lineHeight=19.sp,color=Dusk,modifier=Modifier.weight(1f))
                if(!timed)TextButton(onClick={retrieve()},enabled=!looking && !saving){
                    Text(if(looking)"查询中…" else "查同步轴",color=Foam)
                }
            }
            Spacer(Modifier.height(9.dp))
            LazyColumn(Modifier.fillMaxWidth().weight(1f),state=list){
                itemsIndexed(rows){i,row->
                    val chosen=i==index
                    val ms=if(timed)estimated?.get(i) else points[i]?:estimated?.get(i)
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .background(if(chosen)Foam.copy(.16f) else Color.Transparent).clickable{index=i;note=""}
                        .padding(horizontal=10.dp,vertical=13.dp),verticalAlignment=Alignment.CenterVertically){
                        Text(if(ms==null)"—" else (if(!timed && reference==null && points[i]==null)"≈" else "")+displayMark(ms),color=if(points[i]!=null)Foam else Dusk,
                            fontSize=12.sp,modifier=Modifier.width(74.dp))
                        Text(row.text,color=if(chosen)White else Dusk,fontSize=if(chosen)17.sp else 15.sp,modifier=Modifier.weight(1f))
                        if(ms!=null && current)Btn(I.PlayArrow,"试听此句",Foam){index=i;p.seekTo(ms);p.play()}
                    }
                }
            }
            if(!current){
                Text("请从正在播放的这首歌进入校时。",color=Foam)
            }else if(rows.isNotEmpty()){
                val pos=if(preview>=0)(preview*length).toLong() else now
                Row(verticalAlignment=Alignment.CenterVertically){
                    Btn(if(ui.playing)I.Pause else I.PlayArrow,"播放暂停",White){ui.toggle()}
                    Label(displayMark(pos),12,Pearl)
                    PlaybackRail(if(preview>=0)preview else now.toFloat()/max(1L,length),length,
                        Modifier.weight(1f).padding(horizontal=8.dp).height(44.dp),true,{preview=it},{p.seekTo(it)})
                    Label(clock(length),12,Dusk)
                }
                val point=if(timed)estimated?.get(index) else points[index]?:estimated?.get(index)
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
                    Btn(I.FirstPage,"首句",Foam){index=0}
                    TextButton(onClick={mark(index,(point?:p.currentPosition)-100,false)}){Text("−0.1 秒",color=Foam)}
                    Btn(I.DeleteOutline,"清除此句时间",Dusk){mark(index,null,false)}
                    TextButton(onClick={mark(index,(point?:p.currentPosition)+100,false)}){Text("+0.1 秒",color=Foam)}
                    Btn(I.LastPage,"末句",Foam){index=rows.lastIndex}
                }
                val progress=stamps.count{it!=null}
                Text(note.ifBlank{when{
                    timed->"整首偏移  %+.2f 秒".format((offset?:t.offset)/1000f)
                    estimated==null && reference!=null->"时间轴超出歌曲范围，请核对版本或撤销打点"
                    estimated==null->"请对齐第一句，或查找同步时间轴"
                    reference!=null && progress<=1->"已匹配同步轴 · "+rows.size+" 行"
                    else->"已对齐 "+progress+" 行 · 估算 "+(rows.size-progress)+" 行"
                }},
                    fontSize=13.sp,color=if(note.isBlank())Dusk else Color(0xffffc2c2))
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(9.dp)){
                    Button(onClick={mark(index,p.currentPosition,false)},enabled=!saving,modifier=Modifier.weight(1f),
                        colors=ButtonDefaults.buttonColors(containerColor=Foam,contentColor=if(Appearance.night)Depth else Ink)){Text("对齐此句")}
                    TextButton(enabled=ready && !saving && !looking,onClick={
                        val next=if(timed)t.copy(offset=offset?:return@TextButton)
                            else t.copy(lyrics=stampLines(rows,estimated?:return@TextButton)?:return@TextButton,offset=0)
                        saving=true
                        scope.launch{
                            val changed=runCatching{ui.app.db.revise(t,next,"歌词校时")}.getOrDefault(false)
                            if(changed)ui.sheet="" else note="未能保存，原词已保留，请重新检查"
                            saving=false
                        }
                    }){Text(if(timed)"应用整首" else "保存时间轴",color=if(ready)White else Dusk.copy(.48f))}
                }
            }
        }
    }
}
