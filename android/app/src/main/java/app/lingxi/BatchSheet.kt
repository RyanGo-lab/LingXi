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

@Composable fun UndoOption(ui:Ui,t:Track,dark:Boolean){
    val db=ui.app.db
    val reason by remember(t.id){db.lastReason(t.id)}.collectAsState(initial=null)
    val label=reason?:return
    val scope=rememberCoroutineScope()
    var error by remember{mutableStateOf(false)}
    fun undo(){
        scope.launch{
            if(db.undo(t.id))ui.sheet="inspect"
            else error=true
        }
    }
    val sub=if(error)"这首歌的资料已修改，已保留你的新编辑" else "仅恢复本曲上次变动的资料"
    if(dark)SongAction("撤回"+label,sub,I.Undo){undo()}
    else Option("撤回"+label,sub,I.Undo){undo()}
}

@Composable fun BatchSheet(ui:Ui){
    val worker=ui.app.scraper
    val status by worker.state.collectAsState()
    val pending=status.done<status.total
    var goal by remember{mutableStateOf(when(ui.scrapeKind){"缺歌词"->Goal.WORDS;"缺封面"->Goal.COVER;else->Goal.BOTH})}
    var name by remember{mutableStateOf(ui.prefs.getBoolean("normalize",true))}
    var local by remember{mutableStateOf(false)}
    var broad by remember{mutableStateOf(ui.prefs.getBoolean("scrape.broad",false))}
    var discard by remember{mutableStateOf(false)}
    if(worker.resumingPrint){
        Text("另有补查任务，请在设置底部查看。",color=Mist)
        return
    }
    val eligible by eligibleTracks(ui,if(status.running || pending)emptyList() else ui.scrapeIds,false)
    val ids=eligible.orEmpty().filter{goal!=Goal.WORDS || it.lyrics.isBlank() && !instrumentalTitle(it.title)}.map{it.id}
    if(status.total==0 && status.review.isNotEmpty())TextButton(onClick={ui.group="待核对";ui.search="";ui.pages.selecting=false;ui.navigate("library")}){Text("查看待核对歌曲 · "+status.review.size+" 首")}
    if(status.total>0){
        Group{
            Label((if(status.running)"正在整理" else if(pending)"已暂停" else "上次完成")+"    "+status.done+" / "+status.total,16,Ink,true)
            Spacer(Modifier.height(10.dp))
            TideProgress(progress=status.done.toFloat()/status.total.coerceAtLeast(1))
            Spacer(Modifier.height(8.dp))
            if(status.song.isNotEmpty())Label(status.song,14,Blue)
            Text("已保存封面 "+status.covers+" 张 · 歌词 "+status.lyrics+" 首",color=Blue,fontSize=14.sp)
            Text("已更新 "+status.saved+" 首  ·  跳过 "+status.skipped+" 首  ·  待核对 "+status.review.size+" 首",color=Mist,fontSize=13.sp)
            if(status.message.isNotBlank())Text(status.message,color=Mist,fontSize=12.sp)
            if(status.running)TextButton(onClick={worker.pause()}){Text("暂停")}
            else if(pending)Row{
                TextButton(onClick={worker.start()}){Text("继续")}
                TextButton(onClick={if(discard){worker.discard();discard=false}else discard=true}){Text(if(discard)"确认取消剩余任务" else "取消剩余任务")}
            }
            if(status.review.isNotEmpty())TextButton(onClick={
                ui.group="待核对";ui.search="";ui.pages.selecting=false;ui.navigate("library")
            }){Text("查看待核对歌曲")}
        }
        Spacer(Modifier.height(12.dp))
    }
    if(status.running || pending){
        Text("可关闭窗口继续使用播放器。退出进程后从已记录的进度继续。已保存的结果可以在曲目菜单逐首撤回。",color=Mist,fontSize=14.sp)
        return
    }
    if(eligible==null){TideProgress();return}
    Label(ui.scrapeKind+"  ·  本次 "+ids.size+" 首",16,Ink,true)
    Spacer(Modifier.height(10.dp))
    Segments(Goal.entries.map{it.label},goal.ordinal){goal=Goal.entries[it]}
    Toggle("只检查本地文件",local){local=it}
    if(!local){
        Toggle("扩大搜索范围",broad){broad=it;ui.prefs.edit().putBoolean("scrape.broad",it).apply()}
        if(goal==Goal.BOTH)Toggle("补全缺失的歌名和歌手",name){name=it}

    }

    val source=if(local)"仅检查本地标签与同目录文件。" else "按歌名、歌手或发行编号查询 Apple Music、MusicBrainz、封面档案和歌词库，不上传音频。"
    val coverNote="自动跳过已有封面的歌曲，只填空缺。"
    Text(source+coverNote+"仅更新曲库，可逐首撤回。",Modifier.padding(vertical=12.dp),color=Mist,fontSize=13.sp,lineHeight=20.sp)
    Button(
        enabled=ids.isNotEmpty(),modifier=Modifier.fillMaxWidth(),onClick={
            ui.prefs.edit().putBoolean("normalize",name).apply()
            worker.start(WorkPlan(ids,goal,name,local,broad=broad && !local))
            ui.scrapeIds=emptyList()
        }){Text(if(ids.isEmpty())"没有需要补齐的歌曲" else "开始刮削 "+ids.size+" 首")}
}

@Composable internal fun eligibleTracks(ui:Ui,ids:List<String>,prints:Boolean):State<List<Track>?>{
    val all=ui.all
    val result=remember(all,ids,prints){mutableStateOf<List<Track>?>(null)}
    LaunchedEffect(result){
        result.value=withContext(Dispatchers.IO){
            if(ids.isEmpty())return@withContext emptyList<Track>()
            val scope=ids.toHashSet()
            all.filter{it.id in scope && (!prints || it.unknownIdentity() && !it.locked) && !it.validArt()}
                .sortedByDescending{it.unknownIdentity()}
        }
    }
    return result
}
@Composable internal fun PrintSheet(ui:Ui){
    val worker=ui.app.scraper
    val status by worker.state.collectAsState()
    if(status.done<status.total && !worker.resumingPrint){
        Text("普通任务未结束，请在设置的一键刮削中完成或取消剩余任务。",color=Mist)
    }
    if(worker.resumingPrint){
        Label("指纹补查  "+status.done+" / "+status.total,16,Ink,true)
        if(status.message.isNotBlank())Text(status.message,color=Mist)
        if(status.running){TextButton(onClick={worker.pause()}){Text("暂停")};return}
        TextButton(onClick={worker.discard()}){Text("结束补查，保留已保存资料")}
    }
    val rows by eligibleTracks(ui,ui.all.map{it.id},true)
    val ids=rows?.map{it.id}?:run{TideProgress();return}
    if(ids.isEmpty())Text("暂无缺封面且身份未明的歌曲。",color=Mist)
    FingerPanel(ui,worker,ids)
}