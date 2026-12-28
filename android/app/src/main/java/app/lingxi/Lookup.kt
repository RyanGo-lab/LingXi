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

import java.io.File
import java.net.*
import org.json.JSONObject
import kotlinx.coroutines.sync.*
import java.io.ByteArrayOutputStream

data class Match(val title:String,val artist:String,val album:String,val year:String,val length:Long,val release:String,
    val image:String="",val composer:String="",val trackNo:String="",val source:String="MusicBrainz",val collectionArtist:String="",val verifiedRelease:Boolean=false)
object Catalog {
 private val lock=Mutex()
 private val limits=SourceLimits()
 private val recent=linkedMapOf<String,ByteArray>()
 suspend fun get(app:Lingxi,url:String,contact:String):ByteArray=withContext(Dispatchers.IO){
    val lyrics=url.startsWith("https://api.lrc.cx/") || url.startsWith("https://lrclib.net/") || url.startsWith("https://vocadb.net/")
    val file=File(app.cacheDir,"catalog-"+java.util.UUID.nameUUIDFromBytes(url.toByteArray()))
    val brainz=url.startsWith("https://musicbrainz.org/")
    val cache=brainz || url.startsWith("https://itunes.apple.com/")
    if(lyrics) synchronized(recent){recent[url]?.let{return@withContext it}}
    if(cache && file.exists() && System.currentTimeMillis()-file.lastModified()<(if(file.length()<8)60000L else 7*86400000L))return@withContext file.readBytes()
    val host=java.net.URI(url).host.orEmpty()
    val source=if(host.endsWith(".mzstatic.com"))"mzstatic.com" else host
    val gate=limits.gate(source)
    gate.lock.withLock{
        if(gate.remaining(SystemClock.elapsedRealtime())>0)throw NetworkStatus(gate.code,source)
        val timeout=app.prefs.getInt("timeout",3).coerceIn(if(lyrics)9 else 6,15)*1000
        val gap=when{brainz->1550L;source=="itunes.apple.com"->3100L;lyrics->650L;else->250L}
        delay((gate.last+gap-SystemClock.elapsedRealtime()).coerceAtLeast(0))
        gate.last=SystemClock.elapsedRealtime()
        val context=currentCoroutineContext()
        val bytes=try{
            requestBytes(url,contact,timeout){context.ensureActive()}.also{gate.ok()}
        }catch(e:java.io.IOException){
            val status=(e as? NetworkStatus)?.code?:0
            gate.fail(status,SystemClock.elapsedRealtime(),(e as? NetworkStatus)?.retryMs?:0L)
            android.util.Log.i("LXCatalog","$source "+(if(status>0)"HTTP $status" else e.javaClass.simpleName))
            if(e is NetworkStatus)throw NetworkStatus(status,source,e.retryMs)
            throw e
        }
        ensureActive()
        if(lyrics && bytes.size in 1..180000)synchronized(recent){recent[url]=bytes;while(recent.size>5)recent.remove(recent.keys.first())}
        if(cache && bytes.isNotEmpty())runCatching{file.writeBytes(bytes)}
        bytes
    }
 }
 suspend fun search(app:Lingxi,title:String,artist:String,contact:String,broad:Boolean=false):List<Match>{
    fun safe(s:String)=s.replace('"',' ').replace('\\',' ').trim()
    val query=if(broad){
        val terms=Regex("""[\p{L}\p{N}]+""").findAll(title).map{it.value}.take(5).toList()
        if(terms.isEmpty())return emptyList()
        "recording:("+terms.joinToString(" ") { if(it.length>3)it+"~1" else it }+")"+
            if(artist.isBlank())"" else " AND artist:\""+safe(artist)+"\""
    }else "recording:\""+safe(title)+"\""+if(artist.isBlank())"" else " AND artist:\""+safe(artist)+"\""
    val raw=get(app,"https://musicbrainz.org/ws/2/recording?fmt=json&limit=10&query="+Uri.encode(query),contact)
    val rec=JSONObject(String(raw,Charsets.UTF_8)).getJSONArray("recordings")
    return (0 until rec.length()).flatMap{i->
        val r=rec.getJSONObject(i)
        val credits=r.optJSONArray("artist-credit")
        val who=(0 until (credits?.length()?:0)).mapNotNull{credits?.optJSONObject(it)?.optString("name")?.takeIf(String::isNotBlank)}.joinToString(" / ")
        val albums=r.optJSONArray("releases")
        (0 until (albums?.length()?:0).coerceIn(1,3)).map{j->
            val a=albums?.optJSONObject(j)
            Match(r.optString("title"),who,a?.optString("title").orEmpty(),a?.optString("date").orEmpty().take(4),r.optLong("length"),a?.optString("id").orEmpty(),verifiedRelease=a?.optString("status").equals("Official",true))
        }
    }.distinct()
 }
}
@Composable fun Lookup(ui:Ui,t:Track,scroll:ScrollState){
 val app=ui.app
 var title by remember{mutableStateOf(t.searchName().first)}
 var artist by remember{mutableStateOf(t.searchName().second)}

 var job by remember{mutableStateOf<Job?>(null)}
 var note by remember{mutableStateOf("")}
 var results by remember{mutableStateOf<List<Match>>(emptyList())}
 var chosen by remember{mutableStateOf<Match?>(null)}
 var returnY by remember{mutableIntStateOf(0)}
 val scope=rememberCoroutineScope()
 if(chosen==null){
 Text("多源检索 · 按曲名、歌手、时长和发行版本排序",fontSize=13.sp,color=Mist)
 OutlinedTextField(title,{title=it},label={Text("歌曲名")})
 OutlinedTextField(artist,{artist=it},label={Text("歌手（可留空）")})

 }
 fun submit(block:suspend ()->Unit){
    if(job!=null)return
    job=scope.launch(start=CoroutineStart.LAZY){
        note="查询中…"
        try{withTimeout(55000){block()}}
        catch(e:TimeoutCancellationException){note="请求超时，可重试"}
        catch(e:CancellationException){note="已取消"}
        catch(e:Exception){note="未能获取 · "+problemName(e)}
        finally{job=null}
    }
    job?.start()
 }
 if(job!=null)TextButton(onClick={job?.cancel()}){Text("取消")}
 else if(chosen==null)Button(enabled=title.isNotBlank(),onClick={
    chosen=null;returnY=0;results=emptyList()
    submit{
        results=manualSearch(app,title,artist,t.duration,if(t.folderAlbum())"" else t.album){
            results=it;note="已返回 "+it.size+" 条，正在查询其他来源…"
        }
        note=if(results.isEmpty())"暂无结果，部分来源可能不可用" else "找到 "+results.size+" 个候选 · "+results.map{it.source.substringBefore(" + ")}.distinct().joinToString("、")
    }
 }){Text("检索")}
 if(chosen==null || !note.startsWith("找到 "))Text(note,color=Mist)
 LaunchedEffect(chosen){scroll.scrollTo(if(chosen==null)returnY else 0)}
 val m=chosen
 if(m==null)results.forEach{r->
    Option(r.title,r.source+" · "+r.matchFor(title,artist,t.duration).label()+" · "+r.artist+" · "+r.album+" · "+(if(r.length>0)clock(r.length) else "时长未知")+
        if(r.length>0 && t.duration>0 && abs(r.length-t.duration)>3500)" · 时长差异" else ""){job?.cancel();returnY=scroll.value;chosen=r}
 }else{
    TextButton(enabled=job==null,onClick={chosen=null}){Text("返回候选列表")}
    val missing=remember(t.id,t.cover,t.lyrics,m){listOf(m.title.isNotBlank(),m.artist.isNotBlank(),m.album.isNotBlank() && m.album!=t.album,
        t.year.isBlank() && m.year.isNotBlank(),!t.validArt(),t.author.isBlank() && m.composer.isNotBlank(),
        t.number.isBlank() && m.trackNo.isNotBlank(),t.lyrics.isBlank() && !instrumentalTitle(m.title.ifBlank{t.title}))}
    val fields=remember(t.id,t.cover,t.lyrics,m){mutableStateListOf<Boolean>().apply{addAll(missing.mapIndexed{i,b->b && (i>=2 || !t.locked) && (i!=2 || t.album.isBlank() || t.folderAlbum())})}}
    var bytes by remember(m){mutableStateOf<ByteArray?>(null)}
    var preview by remember(m){mutableStateOf<ImageBitmap?>(null)}
    var retry by remember(m){mutableIntStateOf(0)}
    var error by remember(m){mutableStateOf("")}
    var showCover by remember(m,t.cover){mutableStateOf(missing[4])}
    LaunchedEffect(t.id,m,retry,showCover){
        if(showCover){
            error=""
            try{
                val (data,image)=withContext(Dispatchers.IO){
                    val raw=fetchArtBytes(app,m)
                    val opts=android.graphics.BitmapFactory.Options().apply{inJustDecodeBounds=true}
                    android.graphics.BitmapFactory.decodeByteArray(raw,0,raw.size,opts)
                    opts.inJustDecodeBounds=false
                    opts.inSampleSize=imageSample(opts.outWidth,opts.outHeight)*4
                    raw to requireNotNull(android.graphics.BitmapFactory.decodeByteArray(raw,0,raw.size,opts)).asImageBitmap()
                }
                bytes=data;preview=image
            }catch(e:CancellationException){throw e}
            catch(e:Exception){error="封面未载入 · "+problemName(e)}
        }
    }
    fun applySelected(onlyArt:Boolean){
        val include=fields.toList()
        val data=bytes
        submit{
            val cover=if(onlyArt || include[4])withContext(Dispatchers.IO){
                app.picture(t.id,requireNotNull(data)).also{require(it.isNotBlank())}
            } else t.cover
            val wantLyrics=!onlyArt && include.getOrElse(7){false} && t.lyrics.isBlank()
            val matchedLyrics=if(wantLyrics){
                val qTitle=cleanTitle(m.title).ifBlank{title}
                val qArtist=m.artist.ifBlank{artist}
                val effDur=t.duration.takeIf{it>0L}?:m.length
                runCatching{bestAutoLyrics(app,qTitle,qArtist,effDur,title,artist,true).first?.words.orEmpty()}.getOrDefault("")
            } else ""
            val next=if(onlyArt)t.copy(cover=cover) else t.copy(
                title=if(include[0])cleanTitle(m.title).ifBlank{t.title} else t.title,
                artist=if(include[1])m.artist.ifBlank{t.artist} else t.artist,
                album=if(include[2])m.album else t.album,
                year=if(include[3])t.year.ifBlank{m.year} else t.year,cover=cover,
                author=if(include[5])m.composer else t.author,number=if(include[6])m.trackNo else t.number,
                lyrics=if(matchedLyrics.isNotBlank())matchedLyrics else t.lyrics,
                locked=t.locked || include[0] || include[1])
            if(app.db.revise(t,next,if(onlyArt)"在线封面" else "手动资料校正")){
                ui.sheet=""
                val toast=when{
                    onlyArt->"封面已保存"
                    wantLyrics && matchedLyrics.isNotBlank()->"资料、封面与歌词已一并保存"
                    wantLyrics->"资料与封面已保存（暂未匹配到可靠歌词）"
                    else->"所选资料已保存"
                }
                android.widget.Toast.makeText(app,toast,android.widget.Toast.LENGTH_SHORT).show()
            }else note="没有变更或资料已更新"
        }
    }
    if(!showCover)TextButton(onClick={showCover=true}){Text("查看候选封面")}
    if(showCover)Row(Modifier.fillMaxWidth().padding(vertical=10.dp),horizontalArrangement=Arrangement.Center){
        val img=preview
        if(img!=null)Image(img,"候选封面",Modifier.size(120.dp).clip(RoundedCornerShape(18.dp)))
        else if(error.isNotBlank())TextButton(onClick={retry++}){Text(error+" · 重试",color=Mist)}
        else Text("正在载入封面…",color=Mist)
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
        if(showCover)TextButton(modifier=Modifier.weight(1f).glass(18),enabled=job==null && bytes!=null,onClick={applySelected(true)}){Text(if(missing[4])"仅用封面" else "仅换封面")}
        Button(modifier=Modifier.weight(1.4f),enabled=job==null && fields.any{it} && (!fields[4] || bytes!=null),onClick={applySelected(false)}){
            Text("应用所选资料")
        }
    }
    Text(if(error.isNotEmpty() && fields[4])"可重试封面，或取消勾选封面后只保存其他资料。" else "只修改曲库资料，可逐首撤回。",fontSize=13.sp,color=Mist)
    val coverSource=when{
        m.source=="Apple Music"->"Apple Music"
        m.release.isNotEmpty()->"Cover Art Archive"
        else->"在线匹配"
    }
    Spacer(Modifier.height(10.dp));Group{listOf(0 to "标题  "+m.title,
        1 to "歌手  "+m.artist,
        2 to "专辑  "+m.album,
        4 to "封面  "+coverSource,
        7 to "补全歌词",
        3 to "年份  "+m.year,
        5 to "作曲  "+m.composer,
        6 to "曲序  "+m.trackNo
    ).forEach{(i,s)->
        val available=missing[i] || (i==4 && bytes!=null)
        if(available){
            val value=s.substringAfter("  ","")
            Row(Modifier.fillMaxWidth().heightIn(min=44.dp).clickable(enabled=job==null){fields[i]=!fields[i]}.padding(vertical=5.dp),verticalAlignment=Alignment.CenterVertically){
                Text(s.substringBefore("  "),color=if(value.isEmpty())Ink else Mist,fontSize=14.sp,modifier=Modifier.width(if(value.isEmpty())86.dp else 52.dp))
                Text(value,color=Ink,fontSize=14.sp,maxLines=2,overflow=TextOverflow.Ellipsis,modifier=Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                Checkbox(fields[i],null,enabled=job==null,colors=CheckboxDefaults.colors(checkedColor=Blue,uncheckedColor=Mist,checkmarkColor=Snow))
            }
        }
    }}
 }
}