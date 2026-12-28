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

import org.json.JSONArray
import java.net.SocketTimeoutException

class NetworkStatus(val code:Int,val source:String="",val retryMs:Long=0L):java.io.IOException()
data class Hit(val song:String,val artist:String,val album:String,val duration:Long,val words:String,val synced:Boolean,val source:String="LRCLIB",val page:Long=0,val lastCue:Long=-1,val cues:Int=0){
    internal val coverage by lazy{app.lingxi.coverage(words)}
}
fun ranked(hits:List<Hit>,title:String,artist:String,length:Long):List<Hit>{
    return hits.filter{it.words.isNotBlank()}.distinctBy{listOf(it.song,it.artist,it.duration,it.words,it.source)}.map{it to it.matchFor(title,artist,length)}
       .sortedWith(compareByDescending<Pair<Hit,Fit>>{it.second.safe}
           .thenByDescending{it.second.score+(if(it.first.synced)4 else 0)+
               (if(it.second.safe && it.first.coverage.bilingual)5 else 0)}
           .thenByDescending{it.second.safe && it.first.coverage.bilingual}
           .thenBy{if(it.second.gap<0)Long.MAX_VALUE else it.second.gap})
       .map{it.first}.distinctBy{it.words}.take(12)
}
internal fun readLrclib(json:String):List<Hit>{
    val data=JSONArray(json)
    val result=mutableListOf<Hit>()
    for(i in 0 until data.length()){
        val row=data.optJSONObject(i)?:continue
        fun read(key:String)=if(row.isNull(key))"" else row.optString(key).trim()
        val timed=read("syncedLyrics")
        val text=withTranslation(timed.ifBlank{read("plainLyrics")},row)
        if(text.length in 1..180000)result+=Hit(read("trackName"),read("artistName"),read("albumName"),
            (row.optDouble("duration",0.0)*1000).toLong(),text,timed.isNotEmpty())
    }
    return result
}
private suspend fun vocal(app:Lingxi,title:String):List<Hit>{
    val song=lyricQueries(title,"").last().song
    val url="https://vocadb.net/api/songs?query="+Uri.encode(song)+"&maxResults=12&fields=Lyrics&nameMatchMode=Auto&sort=RatingScore"
    val rows=org.json.JSONObject(String(Catalog.get(app,url,""),Charsets.UTF_8)).getJSONArray("items")
    val result=mutableListOf<Hit>()
    for(i in 0 until rows.length()){
        val row=rows.optJSONObject(i)?:continue
        val versions=row.optJSONArray("lyrics")?:continue
        for(j in 0 until versions.length()){
            val l=versions.optJSONObject(j)?:continue
            if(l.optString("translationType")!="Original" || l.isNull("value"))continue
            val text=l.optString("value").trim()
            if(text.length !in 1..180000)continue
            val lang=l.optJSONArray("cultureCodes")?.optString(0).orEmpty()
            val name=row.optString("name").ifBlank{row.optString("defaultName")}
            result+=Hit(name,row.optString("artistString"),lang,row.optLong("lengthSeconds")*1000L,
                text,false,"VocaDB",row.optLong("id"))
        }
    }
    return result
}
internal suspend fun searchLyrics(app:Lingxi,title:String,artist:String,length:Long,mode:Int,
                                  expanded:Boolean=true,trace:MutableList<String>?=null,seen:MutableMap<String,List<Match>>?=null)=withContext(Dispatchers.IO){
    if(mode==2)return@withContext ranked(vocal(app,title),title,artist,length)
    collectLyrics(title,artist,length,mode==1,expanded){step->
        val label=(if(step.extra)"LrcAPI" else "LRCLIB")+when{
            step.query.free->" 关键词"
            step.query.artist.isBlank()->" 仅歌名"
            else->" 歌名和歌手"
        }
        try{
            val data=String(Catalog.get(app,step.address(),""),Charsets.UTF_8)
            seen?.put(step.address(),readDetails(data))
            val rows=if(step.extra)readLrcApi(data) else readLrclib(data)
            trace?.add(label+" · "+rows.size+" 条")
            rows
        }catch(e:CancellationException){throw e}
        catch(e:Exception){trace?.add(label+" · "+problemName(e));throw e}
    }
}
private data class Report(val embedded:String,val side:String,val cover:String,val summary:String,val local:String)
private fun Lingxi.checkSong(t:Track):Report{
    val raw=runCatching{contentResolver.openInputStream(t.uri())?.use{Embedded().read(it)}}.getOrNull()
    val embedded=when{
        raw==null->"文件无法打开，请检查系统授权"
        raw.lyrics.isNotBlank()->parseLrc(raw.lyrics).kind()
        raw.incomplete->"标签未读完整，暂时无法判断"
        !raw.recognized->"此类标签暂不支持，无法判断"
        else->"未发现可识别的歌词标签"
    }
    val index=runCatching{neighbours(t,mutableMapOf())}.getOrNull()
    val side=index?.let{sideLyric(it,t.file)}
    val text=runCatching{side?.let{contentResolver.openInputStream(it)?.use{f->decodeText(f.bounded(1024*1024))}}}.getOrNull()
    val status=when{
        index.isNullOrEmpty() && !android.provider.DocumentsContract.isTreeUri(t.uri())->"未获同目录访问权，可授权文件夹或直接导入 LRC"
        index.isNullOrEmpty()->"目录不可读，请重新授权"
        side==null->"目录中未找到同名 LRC 或 TXT"
        text.isNullOrBlank()->"已找到文件，但内容为空或读取失败"
        else->parseLrc(text).kind()
    }
    return Report(embedded,status,when{t.validArt()->"曲库已有封面";raw?.art!=null->"发现内嵌图片";else->"尚未读到封面"},
        parseLrc(t.lyrics).kind(),raw?.lyrics.orEmpty().ifBlank{text.orEmpty()})
}
@Composable fun Inspect(ui:Ui,t:Track,choose:()->Unit){
    val app=ui.app
    val scope=rememberCoroutineScope()
    var report by remember(t.id,t.lyrics,t.cover){mutableStateOf<Report?>(null)}
    LaunchedEffect(t.id,t.lyrics,t.cover){
        report=withContext(Dispatchers.IO){app.checkSong(t)}
    }
    val r=report
    if(r==null){TideProgress();return}
    Label(t.title,18,Ink,true)
    Spacer(Modifier.height(12.dp))
    Group{
        listOf("曲库歌词" to r.summary,"内嵌歌词" to r.embedded,"同目录" to r.side,"封面" to r.cover).forEachIndexed{i,(name,status)->
            if(i!=0)Rule()
            Row(Modifier.padding(vertical=8.dp)){
                Text(name,color=Mist,fontSize=13.sp,modifier=Modifier.width(75.dp))
                Text(status,color=Ink,fontSize=14.sp,lineHeight=20.sp)
            }
        }
    }
    val lastNote=app.scraper.note(t.id)
    val reviewState by app.scraper.state.collectAsState()
    if(t.id in reviewState.review && !reviewState.running)TextButton(onClick={app.scraper.reviewed(t.id);ui.sheet=""}){Text("已核对，从待核对移除")}
    if(lastNote.isNotEmpty())Text("上次一键刮削 · "+lastNote,color=Mist,fontSize=13.sp,lineHeight=20.sp,modifier=Modifier.padding(vertical=8.dp))
    if(t.lyrics.isBlank()){
        if(r.local.isNotBlank())Option("使用本地歌词","只填入曲库缺项",I.Lyrics){
            scope.launch{app.db.revise(t,t.copy(lyrics=r.local),"本地歌词")}
        }
        Option("在线搜索歌词","LrcAPI · LRCLIB · VocaDB",I.ManageSearch){ui.sheet="findLyrics"}
        Option("导入本地歌词","选择独立的 LRC 或 TXT 文件",I.FileOpen){choose()}
    }else{
        Option("重新搜索歌词","点右侧替换，可撤回",I.ManageSearch){ui.sheet="findLyrics"}

    }
    UndoOption(ui,t,false)
    Option("检索封面与校正资料","免费搜索 · 封面、专辑、歌手与年份",I.Album){ui.sheet="lookup"}
    if(t.cover.isBlank())Option("重新读取本地封面",icon=I.Refresh){app.repair(only=t.id);ui.sheet=""}
}
@Composable fun FindLyrics(ui:Ui,t:Track,scroll:ScrollState,
    search:suspend (String,String,Int,MutableList<String>)->List<Hit> = {name,who,mode,trace->
        searchLyrics(ui.app,name,who,t.duration,mode,trace=trace)
    }){
    var returnY by remember{mutableIntStateOf(0)}
    var saving by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("")}
    var trace by remember{mutableStateOf("")}
    var title by remember{mutableStateOf(t.searchName().first)}
    var artist by remember{mutableStateOf(t.searchName().second)}
    var status by remember{mutableStateOf("")}
    var loading by remember{mutableStateOf(false)}
    var request by remember{mutableStateOf<Job?>(null)}
    var list by remember{mutableStateOf(listOf<Hit>())}
    var chosen by remember{mutableStateOf<Hit?>(null)}
    val scope=rememberCoroutineScope()
    fun reset(){trace="";message="";returnY=0;list=emptyList();chosen=null;status=""}
    var mode by remember{mutableIntStateOf(0)}
    val replace=t.lyrics.isNotBlank()
    fun applyHit(hit:Hit){
        if(saving || loading || hit.words==t.lyrics)return
        saving=true
        scope.launch{
            try{
                if(ui.app.db.useLyrics(t,hit)){
                    ui.sheet=""
                    android.widget.Toast.makeText(ui.app,if(replace)"歌词已替换，可在资料诊断中撤回" else "歌词已应用",android.widget.Toast.LENGTH_SHORT).show()
                }else message="歌词无有效内容或曲目已更新，请重新核对"
            }catch(e:CancellationException){throw e}
            catch(e:Exception){message="歌词保存失败，请重试"}
            finally{saving=false}
        }
    }
    LaunchedEffect(chosen,list){scroll.scrollTo(if(chosen==null)returnY else 0)}
    val preview=chosen
    if(preview!=null){
        BackHandler(enabled=!saving){chosen=null}
        Row(verticalAlignment=Alignment.CenterVertically){
            TextButton(enabled=!saving,onClick={chosen=null}){Text("返回列表")}
            Spacer(Modifier.weight(1f))
            Button(enabled=!saving && preview.words!=t.lyrics,onClick={applyHit(preview)}){
                Text(if(preview.words==t.lyrics)"已应用" else if(replace)"替换歌词" else "应用歌词")
            }
        }
        Text(preview.song,fontSize=17.sp,color=Ink,fontWeight=FontWeight.SemiBold)
        Text(listOf(preview.artist,preview.source,preview.matchFor(title,artist,t.duration).label()).filter{it.isNotBlank()}.joinToString(" · "),color=Mist,fontSize=13.sp)
        if(message.isNotBlank())Text(message,color=Ink)
        if(preview.page>0){
            val handler=LocalUriHandler.current
            TextButton(onClick={runCatching{handler.openUri("https://vocadb.net/S/"+preview.page)}}){Text("查看 VocaDB 原始出处")}
        }
        val lines=remember(preview){parseLrc(preview.words)}
        Text(lines.take(80).joinToString("\n"){it.text},Modifier.fillMaxWidth().padding(vertical=14.dp).glass(16).padding(16.dp),color=Ink,fontSize=15.sp,lineHeight=26.sp)
        return
    }
    if(list.isEmpty()){
    Segments(listOf("智能","扩大检索","VocaDB"),mode){if(!loading){mode=it;reset()}}
    Text(when(mode){
        2->"适合虚拟歌手与合成歌声作品。仅点击搜索后向 VocaDB 发送歌名，常为无时间轴原文。"
        1->"同时检索 LrcAPI 和 LRCLIB，补查简化歌名、首位歌手和关键词。请核对版本和时长。"
        else->"点击搜索后向 LrcAPI 或 LRCLIB 发送歌名与歌手，优先同步版，未匹配时换源。"
    },Modifier.padding(vertical=10.dp),color=Mist,fontSize=13.sp,lineHeight=20.sp)
    OutlinedTextField(title,{title=it;reset()},Modifier.fillMaxWidth(),enabled=!loading,label={Text("歌名")},singleLine=true,shape=round)
    if(mode!=2)OutlinedTextField(artist,{artist=it;reset()},Modifier.fillMaxWidth(),enabled=!loading,label={Text("歌手")},singleLine=true,shape=round)
    Row(verticalAlignment=Alignment.CenterVertically){
        Button(enabled=!loading && title.isNotBlank(),onClick={
            loading=true;reset()
            request=scope.launch{
                try{
                    val attempts=mutableListOf<String>()
                    try{list=search(title,artist,mode,attempts)}
                    finally{trace=attempts.distinct().joinToString("\n")}
                    if(list.isEmpty())status="未找到可用歌词，可尝试日文原名、其他来源或本地文件。"
                }catch(e:CancellationException){status="已停止搜索";throw e}
                catch(e:SocketTimeoutException){status="请求超时，请稍后重试或检查网络"}
                catch(e:NetworkStatus){status=if(e.code==429)"请求过于频繁，请稍后再试" else "服务返回 "+e.code+"，请稍后重试"}
                catch(e:Exception){status="未能取得搜索结果，请检查网络或导入本地歌词"}
                finally{loading=false}
            }
        }){Text(if(loading)"搜索中…" else "搜索歌词")}
        if(loading)TextButton(onClick={request?.cancel()}){Text("取消")} else TextButton(onClick={ui.sheet="inspect"}){Text("返回诊断")}
    }
    if(loading)TideProgress()
    Text(status,fontSize=13.sp,color=Mist)
    }else{
        Row(verticalAlignment=Alignment.CenterVertically){
            Text("本曲 "+clock(t.duration)+"  ·  "+list.size+" 个版本",Modifier.weight(1f),color=Ink,fontSize=14.sp)
            TextButton(enabled=!saving,onClick={reset();scope.launch{scroll.scrollTo(0)}}){Text("修改检索")}
        }
        Text(if(replace)"点歌名预览，右侧替换并重置校时，可撤回" else "点歌名预览，右侧直接应用",color=Mist,fontSize=13.sp)
    }
    if(message.isNotBlank())Text(message,color=Ink)
    list.forEach{h->
        val current=h.words==t.lyrics
        val fit=remember(h,title,artist,t.duration){h.matchFor(title,artist,t.duration)}
        Row(Modifier.padding(top=9.dp).fillMaxWidth().glass(18).padding(end=6.dp),verticalAlignment=Alignment.CenterVertically){
            Column(Modifier.weight(1f).clickable(enabled=!saving){returnY=scroll.value;chosen=h}.padding(13.dp)){
                Text(h.song,color=Ink,fontWeight=FontWeight.SemiBold,fontSize=15.sp,maxLines=2,overflow=TextOverflow.Ellipsis)
                Text(listOf(h.artist,h.album).filter{it.isNotBlank()}.distinct().joinToString(" · "),color=Mist,fontSize=12.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                Text(listOf(if(fit.safe)"匹配 "+fit.score+"% · "+fit.label().substringAfter(" · ") else fit.label(),h.source,if(h.coverage.bilingual)"双语" else "",if(h.synced)"同步" else "纯文本",
                    if(h.duration>0)clock(h.duration) else if(h.lastCue>0)"末句 "+clock(h.lastCue) else "").filter{it.isNotBlank()}.joinToString(" · "),
                    color=if(fit.safe)Blue else Mist,fontSize=12.sp,lineHeight=18.sp)
            }
            TextButton(enabled=!saving && !current,onClick={applyHit(h)},
                modifier=Modifier.heightIn(min=48.dp),
                colors=ButtonDefaults.textButtonColors(containerColor=Blue.copy(.1f),contentColor=Blue)){
                Text(if(current)"已用" else if(replace)"替换" else "应用",fontSize=14.sp,fontWeight=FontWeight.SemiBold)
            }
        }
    }
    if(trace.isNotEmpty()){
        var details by remember{mutableStateOf(false)}
        TextButton(onClick={details=!details}){Text(if(details)"收起来源" else "检索来源")}
        if(details)Text(trace,color=Mist,fontSize=12.sp,lineHeight=18.sp)
    }
}

internal suspend fun Library.useLyrics(t:Track,hit:Hit):Boolean{
    if(hit.words==t.lyrics || parseLrc(hit.words).none{it.text.isNotBlank()})return false
    return revise(t,t.copy(lyrics=hit.words,offset=0),"在线歌词")
}
