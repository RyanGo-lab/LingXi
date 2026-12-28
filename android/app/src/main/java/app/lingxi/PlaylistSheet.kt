package app.lingxi

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import kotlinx.coroutines.*

@Composable internal fun TransferPanel(title:String,close:()->Unit,body:@Composable ColumnScope.()->Unit){
    Dialog(onDismissRequest=close,properties=DialogProperties(usePlatformDefaultWidth=false)){
        val shape=RoundedCornerShape(26.dp)
        val colors=when(Appearance.mode){
            2->listOf(androidx.compose.ui.graphics.Color(0xff153857),Snow,Depth)
            1->listOf(androidx.compose.ui.graphics.Color(0xffc2edf9),androidx.compose.ui.graphics.Color(0xffdcefff),androidx.compose.ui.graphics.Color(0xffd8e5f8))
            else->listOf(Snow,androidx.compose.ui.graphics.Color(0xffe6edff))
        }
        Surface(Modifier.widthIn(max=492.dp).fillMaxWidth(.94f).border(1.dp,White.copy(.32f),shape),shape=shape,color=Snow){
            Column(Modifier.background(Brush.verticalGradient(colors)).heightIn(max=604.dp).padding(18.dp,12.dp)){
                Row(verticalAlignment=Alignment.CenterVertically){
                    Text(title,Modifier.weight(1f),color=Ink,fontSize=18.sp,fontWeight=FontWeight.SemiBold)
                    Btn(I.Close,"关闭",Ink,close)
                }
                body()
            }
        }
    }
}
internal fun savedSlots(ids:List<String>):String{
    val text=ids.joinToString(",")
    require(text.length<820000){"待补歌曲较多，请拆分歌单后导入"}
    return text
}
@Composable internal fun PlaylistSheet(ui:Ui,existing:Playlist?){
    val app=ui.app
    val scope=rememberCoroutineScope()
    val tracks=ui.all
    val lookup=remember(tracks){tracks.associateBy{it.id}}
    var name by remember{mutableStateOf(existing?.name?:"导入歌单")}
    var input by remember{mutableStateOf("")}
    var progress by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf("")}
    var rows by remember{mutableStateOf<List<ImportRow>?>(null)}
    var focus by remember{mutableIntStateOf(-1)}
    var filter by remember{mutableStateOf("")}
    var review by remember{mutableStateOf(false)}
    fun close(){if(!progress)ui.sheet=""}
    fun read(file:Uri?=null){
        if(progress)return
        progress=true;error=""
        scope.launch{
            try{
                val result=withContext(Dispatchers.IO){
                    val pairs=when{
                        existing!=null->existing.members().mapIndexedNotNull{i,id->ImportSong.read(id)?.let{i to it}}
                        else->{
                            val data=if(file!=null)app.contentResolver.readSongs(file) else name to parseCollection(input)
                            withContext(Dispatchers.Main){name=playlistName(data.first,ui.lists.map{it.name})}
                            data.second.mapIndexed{i,s->i to s}
                        }
                    }
                    require(pairs.isNotEmpty()){"没有识别到歌曲，请使用歌曲名和歌手或导出的列表"}
                    require(pairs.size<=10000){"单次最多导入一万首"}
                    val index=SongIndex(tracks)
                    pairs.map{(i,s)->ensureActive();index.match(s,i)}
                }
                rows=result
            }catch(e:CancellationException){throw e}
            catch(e:Exception){error=e.message?.takeIf{it.firstOrNull()?.code in 0x4e00..0x9fff}?:"读取失败，请检查文件格式及权限，或改用粘贴"}
            finally{progress=false}
        }
    }
    val pick=rememberLauncherForActivityResult(OpenDocument()){it?.let{read(it)}}
    LaunchedEffect(existing?.id){if(existing!=null)read()}
    val current=rows
    val unmatched=remember(current){current?.count{it.match==null}?:0}
    fun choose(id:String?){
        rows=rows?.mapIndexed{i,row->if(i==focus)row.copy(match=id) else row}
        focus=-1;filter=""
    }
    fun save(){
        if(progress||current==null)return
        progress=true
        scope.launch{
            try{
                val list=withContext(Dispatchers.IO){
                    val ids=existing?.members()?.toMutableList()?:MutableList(current.size){""}
                    current.forEach{r->ids[r.index]=r.match?:r.song.pending()}
                    val packed=savedSlots(ids)
                    val saved=existing?.copy(ids=packed)?:Playlist(name=playlistName(name,app.db.allLists().map{it.name}),ids=packed)
                    if(existing==null)app.db.save(saved)
                    else check(app.db.patchSlots(existing.id,existing.ids,packed)==1){"歌单已变动，请重新打开"}
                    saved
                }
                ui.pages.setOrder(ui.prefs,ui.pages.sort,false,0L)
                ui.chosen=list.id;ui.search="";ui.group="歌单";ui.sheet="";ui.pages.selecting=false
                if(ui.page!="library")ui.navigate("library")
                Transport.error.value=if(unmatched==0)"已保存 · "+list.name else "已保留 "+unmatched+" 首待补歌曲，可在编辑歌单中继续匹配"
            }catch(e:CancellationException){throw e}
            catch(e:Exception){error=e.message?.takeIf{it.firstOrNull()?.code in 0x4e00..0x9fff}?:"保存失败，原歌单未修改"}
            finally{progress=false}
        }
    }
    TransferPanel(if(focus>=0)"选择本地歌曲" else if(existing!=null)"补全歌单" else "导入外部歌单",::close){
        if(error.isNotEmpty())Text(error,color=Blue,fontSize=13.sp)
        when{
            progress->Column(Modifier.padding(vertical=20.dp)){TideProgress(Modifier.fillMaxWidth());Text("正在处理歌单…",color=Mist)}
            focus>=0&&current!=null->{
                val row=current[focus]
                Label(row.song.name+" · "+row.song.by,15,Ink,true)
                OutlinedTextField(filter,{filter=it},Modifier.fillMaxWidth(),label={Text("搜索本地曲库")},singleLine=true)
                val candidates=remember(filter,tracks,focus){
                    if(filter.isBlank())row.options.mapNotNull{lookup[it]}
                    else tracks.asSequence().filter{it.title.contains(filter,true)||it.artist.contains(filter,true)||it.file.contains(filter,true)}.take(60).toList()
                }
                LazyColumn(Modifier.weight(1f,false)){
                    items(candidates){t->Option(t.title,listOf(t.artist,t.album,clock(t.duration),t.file).filter{it.isNotBlank()}.joinToString(" · ")){choose(t.id)}}
                    item{Option("保留空位","补齐本地音乐后再匹配"){choose(null)}}
                }
                TextButton(onClick={focus=-1;filter=""}){Text("返回预览")}
            }
            current==null->Column(Modifier.verticalScroll(rememberScrollState())){
                Option("选择歌单文件","TXT、CSV、XLSX、M3U 或 M3U8",I.FolderOpen){pick.launch(arrayOf("*/*"))}
                Rule()
                OutlinedTextField(input,{if(it.length<=120000){input=it;error=""}else{error="文字过长，请用文件导入"}},Modifier.fillMaxWidth().padding(top=12.dp),label={Text("粘贴歌曲列表")},placeholder={Text("每行一首，歌手 - 歌名")},minLines=3,maxLines=7)
                Text("只与本地音乐匹配，不下载歌曲。缺少的曲目会按顺序留位。",Modifier.padding(vertical=12.dp),color=Mist,fontSize=13.sp)
                Button(onClick={read()},enabled=input.isNotBlank(),modifier=Modifier.fillMaxWidth()){Text("预览匹配结果")}
            }
            else->{
                if(existing==null)OutlinedTextField(name,{name=it.take(96)},Modifier.fillMaxWidth(),singleLine=true,label={Text("歌单名称")})
                Row(verticalAlignment=Alignment.CenterVertically){
                    Text("已匹配 "+(current.size-unmatched)+"  ·  待补 "+unmatched,Modifier.weight(1f),color=Ink,fontSize=14.sp)
                    TextButton(onClick={review=!review}){Text(if(review)"查看全部" else "只看待补")}
                }
                val visible=remember(review,current){current.indices.filter{!review||current[it].match==null}}
                LazyColumn(Modifier.weight(1f,false)){
                    items(visible,key={it}){i->
                        val r=current[i]
                        val t=lookup[r.match]
                        val label=if(t!=null)"已配 · "+t.title+"  "+t.artist else if(r.options.isEmpty())"缺少文件 · 点选本地歌曲" else "待确认 · "+r.options.size+" 个候选"
                        Option((r.index+1).toString()+"  "+r.song.name+"  "+r.song.by,label){focus=i}
                    }
                }
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
                    TextButton(onClick={if(existing==null){rows=null;review=false}else close()}){Text(if(existing==null)"重新选择" else "取消")}
                    Button(onClick=::save,enabled=name.isNotBlank()){Text(if(unmatched>0)"保存并保留待补" else "保存歌单")}
                }
            }
        }
    }
}
