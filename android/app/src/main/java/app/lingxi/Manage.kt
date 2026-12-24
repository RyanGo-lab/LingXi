package app.lingxi

import android.app.Activity
import android.app.RecoverableSecurityException
import android.net.Uri
import android.provider.MediaStore
import androidx.activity.result.IntentSenderRequest
import androidx.compose.foundation.selection.selectable
import androidx.compose.animation.animateContentSize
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

import java.text.Collator
import java.util.Locale
import java.io.File
import android.media.AudioManager

@Composable fun Option(title:String,sub:String="",icon:ImageVector=I.ChevronRight,action:()->Unit){
 Row(Modifier.fillMaxWidth().padding(vertical=4.dp).glass(19).clickable{action()}.padding(15.dp),verticalAlignment=Alignment.CenterVertically){
    Column(Modifier.weight(1f)){
        Label(title,15,Ink,true)
        if(sub.isNotEmpty())Text(sub,color=Mist,fontSize=13.sp)
    }
    Box(Modifier.size(35.dp).clip(CircleShape).background(Blue.copy(.08f)),contentAlignment=Alignment.Center){Icon(icon,title,tint=Blue,modifier=Modifier.size(19.dp))}
 }
}
@Composable fun Add(ui:Ui){
 val app=ui.app
 val scan by app.scan.collectAsState()
 var short by remember{mutableStateOf(ui.prefs.getBoolean("short",true))}
 Column(Modifier.padding(horizontal=16.dp).verticalScroll(ui.position("import"))){
    Heading("导入音乐",ui)
    LocalCheck(ui)
    Option("选择本地音频","可多选，直接播放",I.AudioFile){ui.pick()}
    Option("授权文件夹","包含子目录、同名 LRC 与 cover.jpg",I.FolderOpen){ui.tree()}
    val dirs by app.musicRoots.collectAsState()
    var removing by remember{mutableStateOf("")}
    if(dirs.size>1)Option("重新扫描全部目录","共 "+dirs.size+" 个，重叠目录仅扫描一次",I.Refresh){
        app.scanLibrary(null,dirs.sorted().map(Uri::parse))
    }
    dirs.sorted().forEach{dir->
        Row(verticalAlignment=Alignment.CenterVertically){
            Box(Modifier.weight(1f)){
                Option("重新扫描",Uri.parse(dir).lastPathSegment.orEmpty(),I.Refresh){app.scanLibrary(Uri.parse(dir))}
            }
            Btn(I.RemoveCircleOutline,"从扫描列表移除目录",Mist){removing=dir}
        }
        if(removing==dir){
            Text("只移出扫描列表，保留曲库、文件及播放所需的访问权限。",color=Mist,fontSize=13.sp)
            Row{
                TextButton(onClick={removing=""}){Text("取消")}
                TextButton(onClick={app.includeRoot(dir,false);removing=""}){Text("确认移出")}
            }
        }
    }
    Option("扫描系统音乐库","需要音频访问权限",I.LibraryMusic){ui.scan()}
    Option("过滤不足 30 秒的音频","只影响扫描",if(short)I.ToggleOn else I.ToggleOff){short=!short;ui.prefs.edit().putBoolean("short",short).apply()}
    if(scan.isNotEmpty())Text(scan,Modifier.padding(12.dp),color=Ink)
    if(app.job?.isActive==true)TextButton(onClick={app.job?.cancel()}){Text("停止扫描")}
 }
}
@Composable fun Collection(ui:Ui){
 val p=ui.p
 val sort=ui.pages.sort
 val reverse=ui.pages.reverse
 val seed=ui.pages.shuffleSeed
 val lists=ui.lists
 val selected=lists.find{it.id==ui.chosen}
 var selecting by ui.pages::selecting
 var checked by ui.pages::selected
 val order=listOf("入库日期","拼音","歌手","时长","大小","码率","专辑","目录")
 val g=ui.group
 val progress by ui.app.scraper.state.collectAsState()
 val check=if(g=="待核对")progress.review else emptyList()
 val reviews=remember(check){check.toSet()}
 val dir=if(g=="文件夹")ui.libraryFolder else null
 LaunchedEffect(g,ui.libraryFolder,ui.chosen){
    ui.prefs.edit().putString("library.group",g).putString("library.folder",ui.libraryFolder).putString("library.chosen",ui.chosen).apply()
 }
 val folders=g=="文件夹" && dir==null
 val pane=listOf(g,dir?:"/",if(g=="歌单")ui.chosen else "",ui.search.trim(),sort,reverse,seed).joinToString("\u0001")
 val all=ui.all
 val term=ui.search.trim()
 val result=remember(pane){mutableStateOf<LibraryFrame?>(null)}
 LaunchedEffect(pane,all,selected,reviews){
    result.value=withContext(Dispatchers.Default){
        val collator=Collator.getInstance(Locale.CHINA)
        val list=when(g){
            "收藏"->all.filter{it.favorite}
            "最近"->all.filter{it.played>0}.sortedByDescending{it.played}
            "常听"->all.filter{it.count>0}.sortedByDescending{it.count}
            "缺歌词"->all.filter{it.lyrics.isBlank() && !instrumentalTitle(it.title)}
            "缺封面"->all.filterNot{it.validArt()}
            "文件夹"->if(dir==null)all else all.filter{directoryKey(it.folder)==dir}
            "待核对"->all.filter{it.id in reviews}
            "待整理"->all.filter{it.artist.isBlank() || it.album.isBlank()}
            "歌单"->{val byId=all.associateBy{it.id};selected?.members()?.mapNotNull{byId[it]}.orEmpty()}
            else->all
        }.filter{term.isEmpty() || listOf(it.file,it.title,it.album,it.artist,it.folder).any{v->v.contains(term,true)}}
        val sorted=if(seed!=0L)shuffledTracks(list,seed) else if(g in listOf("最近","常听","歌单"))list else when(sort){
            1->list.sortedWith{a,b->collator.compare(a.title,b.title)}
            2->list.sortedWith{a,b->collator.compare(a.artist,b.artist)}
            3->list.sortedBy{it.duration}
            4->list.sortedBy{it.size}
            5->list.sortedBy{it.rate}
            6->list.sortedBy{it.album}
            7->list.sortedBy{it.folder}
            else->list
        }
        LibraryFrame(if(reverse && seed==0L)sorted.reversed() else sorted,if(folders)musicFolders(list) else emptyList())
    }
 }
 val frame=result.value
 val songs=frame?.songs.orEmpty()
 val groups=frame?.folders.orEmpty()
 val listKey=if(folders)"directories:"+term else "list:"+pane
 val listKeys=if(folders)groups.map{it.path} else frame?.keys.orEmpty()
 val listState=if(frame!=null && listKeys.isNotEmpty())ui.pageList(listKey,listKeys) else null
 Column(Modifier.padding(horizontal=15.dp)){
    Heading(if(dir!=null)dir.substringAfterLast('/').ifEmpty{"未提供目录"} else "曲库",ui){
        if(!folders)Btn(if(selecting)I.Close else I.Checklist,"批量选择"){selecting=!selecting;if(!selecting)checked=emptySet()}
        Btn(I.PlayCircle,"播放全部"){if(songs.isNotEmpty())ui.play(songs)}
        Btn(I.Add,"导入音乐"){ui.navigate("add")}
    }
    CollectionSearch(ui)
    if(dir!=null)Text(dir.ifEmpty{"系统未提供路径"},fontSize=12.sp,color=Mist,modifier=Modifier.padding(top=9.dp,start=4.dp))
    if(g=="歌单")Row(Modifier.horizontalScroll(ui.position("playlists"))){
        TextButton(onClick={ui.target=null;ui.sheet="list"}){Text("＋ 新建")}
        lists.forEach{l->TextButton(onClick={ui.chosen=l.id}){Text(l.name,color=if(selected==l)Blue else Mist)}}
        if(selected!=null)Btn(I.Edit,"编辑歌单"){ui.sheet="playlist"}
    }
    if(folders){
        if(frame==null)TideProgress(Modifier.fillMaxWidth().padding(top=14.dp))
        else{
            Label("${groups.size} 个文件夹    ·    ${songs.size} 首",14,Mist,false,Modifier.padding(vertical=14.dp))
            if(groups.isEmpty())Text("暂无匹配的文件夹",color=Mist)
            if(listState!=null)LazyColumn(Modifier.fillMaxSize(),state=listState,
                verticalArrangement=Arrangement.spacedBy(9.dp),contentPadding=PaddingValues(bottom=14.dp)){
                items(groups,key={it.path}){f->
                    Row(Modifier.fillMaxWidth().glass(19).clickable{ui.libraryFolder=f.path}
                        .padding(15.dp),verticalAlignment=Alignment.CenterVertically){
                        Box(Modifier.size(44.dp).clip(RoundedCornerShape(15.dp)).background(
                            Brush.linearGradient(listOf(Color(0xffd1f4ff),Color(0xffdcdcff)))),contentAlignment=Alignment.Center){
                            Icon(I.Folder,null,tint=Blue,modifier=Modifier.size(24.dp))
                        }
                        Column(Modifier.padding(horizontal=13.dp).weight(1f)){
                            Label(f.label,16,Ink,true)
                            if(f.path.contains('/'))Text(f.path,color=Mist,fontSize=12.sp,lineHeight=17.sp)
                            Text("${f.count} 首",color=Blue,fontSize=13.sp)
                        }
                        Icon(I.ChevronRight,null,tint=Mist)
                    }
                }
            }
        }
        return@Column
    }
    Row(verticalAlignment=Alignment.CenterVertically){
        Label(if(frame==null)"读取中" else songs.size.toString()+" 首",14,Mist,false,Modifier.weight(1f))
        TextButton(enabled=songs.isNotEmpty() || progress.total>0,onClick={
            ui.scrapeIds=songs.filter{!selecting || it.id in checked}.map{it.id}.distinct()
            ui.scrapeKind=if(selecting && g !in listOf("缺封面","缺歌词"))"已选" else g
            ui.sheet="batchScrape"
        }){Text(if(progress.done<progress.total)progress.done.toString()+"/"+progress.total else "一键刮削",fontSize=13.sp)}
        if(g=="最近" || g=="常听")TextButton(onClick={ui.sheet="clearHistory"}){Text("清空历史")}
        else if(g!="歌单")TextButton(onClick={
            ui.pages.setOrder(ui.prefs,(sort+1)%order.size,reverse,0L)
        }){Text(order[sort])}
        Btn(if(seed!=0L)I.Shuffle else if(reverse)I.South else I.North,
            if(seed!=0L)"随机，切换至正序" else if(reverse)"倒序，切换至随机" else "正序，切换至倒序",
            if(seed!=0L)Blue else Ink){
            ui.pages.cycleOrder(ui.prefs)
        }
    }
    if(selecting){
        val subset=songs.filter{it.id in checked}
        Row(verticalAlignment=Alignment.CenterVertically,modifier=Modifier.horizontalScroll(ui.position("selected"))){
            TextButton(onClick={
                checked=if(subset.size==songs.size)checked-songs.map{it.id}.toSet() else checked+songs.map{it.id}
            }){Text("全选 · "+subset.size)}
            if(subset.isNotEmpty()){
                Btn(I.QueueMusic,"加入队列"){p.addMediaItems(subset.map{it.item()});selecting=false;checked=emptySet()}
                Btn(I.PlaylistAdd,"批量加入歌单"){ui.target=null;ui.batch=subset.map{it.id};ui.sheet="list"}
                Btn(I.Favorite,"批量收藏"){ui.app.scope.launch{subset.filterNot{it.favorite}.forEach{ui.app.db.like(it.id)}}}
                Btn(I.FileDownload,"导出所选"){ui.batch=subset.map{it.id};ui.sheet="batchExport"}
            }
        }
    }
    if(frame==null){
        TideProgress()
    }else if(songs.isEmpty()){
        Text(if(all.isEmpty())"从「设置 → 导入音乐」添加本地音乐" else "暂无匹配曲目",color=Mist,modifier=Modifier.padding(vertical=24.dp))
    }else if(listState!=null)LazyColumn(Modifier.fillMaxSize(),state=listState){
        songItems(frame){i,t->
            fun select(){checked=if(t.id in checked)checked-t.id else checked+t.id}
            Row(verticalAlignment=Alignment.CenterVertically){
                if(selecting)Checkbox(t.id in checked,{select()})
                Box(Modifier.weight(1f)){Song(ui,t){if(selecting)select() else ui.play(songs,i)}}
                if(!selecting && g in listOf("缺歌词","缺封面","待整理","待核对"))Btn(I.ManageSearch,"资料诊断与刮削",Blue){ui.inspect(t)}
            }
        }
    }
 }
}
@Composable fun Dialogs(ui:Ui){
 val app=ui.app;val db=app.db;val p=ui.p
 val t=ui.target?.let{item->ui.stored.firstOrNull{it.id==item.id}?:item}
 val sheet=ui.sheet
 val playlist=ui.lists.find{it.id==ui.chosen}
 val translated=rememberLauncherForActivityResult(OpenDocument()){uri->
    if(t!=null && uri!=null)app.scope.launch{
        runCatching{app.importChinese(t,uri)}.onSuccess{count->
            withContext(Dispatchers.Main){ui.translationRetry++;ui.sheet="";Transport.error.value="已配对 "+count+" 行中文译文"}
        }.onFailure{Transport.error.value="译文未匹配，请检查中文 LRC 时间轴或纯文本行数"}
    }
 }
 val tagged=rememberLauncherForActivityResult(CreateDocument("audio/flac")){uri->
    if(t!=null && uri!=null && uri!=t.uri())app.scope.launch{
        val tmp=File.createTempFile("lingxi-",".flac",app.cacheDir)
        try{
            val edits=mapOf("TITLE" to t.title,"ARTIST" to t.artist,"ALBUM" to t.album,"DATE" to t.year,"TRACKNUMBER" to t.number,"COMPOSER" to t.author,"LYRICS" to t.lyrics).filterValues{it.isNotBlank()}
            require(app.cacheDir.usableSpace>t.size+16L*1024*1024)
            app.contentResolver.openInputStream(t.uri())!!.buffered().use{
                Flac.copyChecked(it,tmp,edits,if(t.cover.isEmpty())null else File(t.cover+"1000.jpg").readBytes())
            }
            app.contentResolver.openOutputStream(uri,"w")!!.use{out->tmp.inputStream().use{it.copyTo(out)}}
            Transport.error.value="已导出 FLAC 副本，原文件保持不变"
        }catch(e:Exception){Transport.error.value="导出失败，请检查空间、授权及文件格式"}finally{tmp.delete()}
    }
 }
 var pendingOverwrite by remember{mutableStateOf<Pair<Track,File>?>(null)}
 fun commitOverwrite(track:Track,tmp:File,destUri:Uri){
    app.scope.launch(Dispatchers.IO){
        try{
            app.contentResolver.openOutputStream(destUri,"wt")!!.use{out->tmp.inputStream().buffered().use{it.copyTo(out)}}
            val updatedSize=tmp.length()
            val current=db.find(track.id)
            if(current!=null && updatedSize>0L)db.save(current.copy(size=updatedSize,changed=System.currentTimeMillis()/1000L))
            withContext(Dispatchers.Main){
                android.widget.Toast.makeText(app,"已无损覆盖原文件，其他播放器可直接读取",android.widget.Toast.LENGTH_SHORT).show()
            }
        }catch(e:Exception){
            Transport.error.value="写入原文件失败，请检查存储权限与剩余空间"
        }finally{tmp.delete()}
    }
 }
 val writeConsent=rememberLauncherForActivityResult(StartIntentSenderForResult()){res->
    val job=pendingOverwrite
    pendingOverwrite=null
    if(job==null)return@rememberLauncherForActivityResult
    val (track,tmp)=job
    if(res.resultCode==Activity.RESULT_OK){
        val targetUri=if(Build.VERSION.SDK_INT>=31 && track.uri().authority=="com.android.externalstorage.documents")
            runCatching{MediaStore.getMediaUri(app,track.uri())}.getOrNull()?:track.uri() else track.uri()
        commitOverwrite(track,tmp,targetUri)
    }else{
        tmp.delete()
        Transport.error.value="已取消覆盖原文件"
    }
 }
 fun overwriteOriginal(track:Track){
    app.scope.launch(Dispatchers.IO){
        val ext=if(track.file.endsWith(".mp3",true))".mp3" else ".flac"
        val tmp=File.createTempFile("lingxi-ow-",ext,app.cacheDir)
        var keepTmp=false
        try{
            val edits=mapOf("TITLE" to track.title,"ARTIST" to track.artist,"ALBUM" to track.album,"DATE" to track.year,"TRACKNUMBER" to track.number,"COMPOSER" to track.author,"LYRICS" to track.lyrics).filterValues{it.isNotBlank()}
            require(app.cacheDir.usableSpace>track.size+16L*1024*1024)
            val pic=if(track.cover.isEmpty())null else File(track.cover+"1000.jpg").takeIf{it.exists()}?.readBytes()
            app.contentResolver.openInputStream(track.uri())!!.buffered().use{input->
                writeTagsChecked(track.file,input,tmp,edits,pic)
            }
            try{
                app.contentResolver.openOutputStream(track.uri(),"wt")!!.use{out->tmp.inputStream().buffered().use{it.copyTo(out)}}
                val updatedSize=tmp.length()
                val current=db.find(track.id)
                if(current!=null && updatedSize>0L)db.save(current.copy(size=updatedSize,changed=System.currentTimeMillis()/1000L))
                withContext(Dispatchers.Main){
                    android.widget.Toast.makeText(app,"已无损覆盖原文件，其他播放器可直接读取",android.widget.Toast.LENGTH_SHORT).show()
                }
            }catch(se:SecurityException){
                val sender=when{
                    Build.VERSION.SDK_INT>=30->{
                        val mediaUri=when{
                            track.uri().authority=="media"->track.uri()
                            Build.VERSION.SDK_INT>=31->runCatching{MediaStore.getMediaUri(app,track.uri())}.getOrNull()
                            else->null
                        }
                        mediaUri?.let{MediaStore.createWriteRequest(app.contentResolver,listOf(it)).intentSender}
                    }
                    Build.VERSION.SDK_INT>=29 && se is RecoverableSecurityException->se.userAction.actionIntent.intentSender
                    else->null
                }
                if(sender!=null){
                    keepTmp=true
                    withContext(Dispatchers.Main){
                        pendingOverwrite=track to tmp
                        writeConsent.launch(IntentSenderRequest.Builder(sender).build())
                    }
                }else{
                    Transport.error.value="原文件无写入权限，请在「导入音乐」授权所在文件夹后重试"
                }
            }
        }catch(e:Exception){
            Transport.error.value="覆盖原文件失败，请检查空间、授权及文件格式"
        }finally{if(!keepTmp)tmp.delete()}
    }
 }
 val export=rememberLauncherForActivityResult(CreateDocument("text/plain")){uri->
    if(uri!=null){
        val text=ui.exportText
        app.scope.launch{runCatching{app.contentResolver.openOutputStream(uri)!!.bufferedWriter().use{it.write(text)}}.onFailure{Transport.error.value="导出失败"}}
    }
 }
 val pick=rememberLauncherForActivityResult(OpenDocument()){uri->
    if(t!=null && uri!=null)app.scope.launch{
        runCatching{
            val bytes=app.contentResolver.openInputStream(uri)!!.use{it.bounded(if(ui.importLyrics)1024*1024 else 16*1024*1024)}
            val old=db.find(t.id)?:return@launch
            val edited=if(ui.importLyrics)old.copy(lyrics=decodeText(bytes).also{require(parseLrc(it).isNotEmpty())},offset=0)
                else old.copy(cover=app.picture(t.id,bytes).also{require(it.isNotBlank())})
            if(edited!=old && !db.revise(old,edited,if(ui.importLyrics)"导入歌词" else "导入封面"))
                Transport.error.value="资料已变更，请重新导入"
        }.onFailure{Transport.error.value="无法读取文件"}
    }
 }
 LaunchedEffect(sheet){if(sheet!="list" && sheet!="batchExport")ui.batch=emptyList()}
 if(sheet=="" || sheet=="queue")return
 if(sheet=="timing" && t!=null){key(t.id){TimingSheet(ui,t)};return}
 fun close(){ui.sheet=""}
 val title=when(sheet){
    "batchScrape"->"一键刮削";"overwrite"->"写入并覆盖原文件？";"lyricTools"->"歌词与译文";"inspect"->"资料诊断与刮削";"findLyrics"->"搜索歌词";"block"->"屏蔽所在文件夹？";"hidden"->"已屏蔽的文件夹";"stats"->"运行统计";"custom"->"自定义渐变";"lookup"->"在线补全";"more"->t?.title.orEmpty();"edit"->"曲目资料";"list"->"添加到歌单";"playlist"->"编辑歌单";"delete"->"从曲库移除？";"clearHistory"->"清空所有播放历史？";else->"聆汐"
 }
 androidx.compose.ui.window.Dialog(onDismissRequest={close()},properties=androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false)){
    val menu=sheet=="more"
    val fg=if(menu)White else Ink
    Surface(Modifier.widthIn(max=478.dp).fillMaxWidth(.94f).border(1.dp,White.copy(if(menu).22f else .8f),round),shape=round,color=Color.Transparent){
        Column(Modifier.background(if(menu)Brush.linearGradient(listOf(Color(0xff23476a),Color(0xff122746),Color(0xff101b38))) else Brush.verticalGradient(listOf(Snow,Color(0xffdfebff)))).padding(horizontal=17.dp,vertical=12.dp).fillMaxWidth().heightIn(max=622.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){if(menu){Cover(t,Modifier.size(50.dp).clip(RoundedCornerShape(13.dp)));Spacer(Modifier.width(12.dp))}
                Column(Modifier.weight(1f)){Text(title,color=fg,fontSize=18.sp,fontWeight=FontWeight.SemiBold,maxLines=3,overflow=TextOverflow.Ellipsis);if(menu){Label(t?.artist.orEmpty(),13,Dusk);Label(t?.badge().orEmpty(),11,Foam)}}
                Btn(I.Close,"关闭",fg){close()}}
            val sheetScroll=key(sheet){if(sheet in listOf("more","hidden","custom","lyricTools"))ui.position("sheet:"+sheet+(if(sheet=="more" || sheet=="lyricTools")t?.id else "")) else rememberScrollState()}
            Column(Modifier.verticalScroll(sheetScroll)){
                when(sheet){
                    "batchScrape"->BatchSheet(ui)
                    "overwrite"->if(t!=null){
                        Text("将当前歌名、歌手、专辑、封面与歌词无损写回原文件（先校验音频帧 SHA-256 一致、不损音质再覆盖），其他播放器也可直接读取这些信息。",color=Mist,fontSize=13.sp,lineHeight=20.sp,modifier=Modifier.padding(vertical=10.dp))
                        Option("确认覆盖原文件","不另存副本，直接写入原音频文件",I.Save){
                            overwriteOriginal(t);close()
                        }
                    }
                    "lyricTools"->if(t!=null){
                        if(t.lyrics.isNotBlank())Option("整首校时","对准一句，整首跟随",I.Timer){ui.sheet="timing"}
                        val shift=t.offset
                        Group{
                            Row(verticalAlignment=Alignment.CenterVertically){
                                Btn(I.Remove,"延后半秒",Blue){app.scope.launch{db.shift(t.id,-500)}}
                                Box(Modifier.weight(1f),contentAlignment=Alignment.Center){Label("歌词偏移  "+(shift/1000f)+" s",14,Ink,true)}
                                Btn(I.Add,"提前半秒",Blue){app.scope.launch{db.shift(t.id,500)}}
                            }
                            if(shift!=0)TextButton(onClick={app.scope.launch{db.shift(t.id,-shift)}}){Text("恢复原始时间")}
                            Rule()
                            Toggle("自动补充中文译文",ui.chinese){ui.chinese=it;ui.prefs.edit().putBoolean("chinese",it).apply()}
                            if(ui.languageNote.isNotBlank() && ui.chinese)Text(ui.languageNote,color=Mist,fontSize=13.sp,lineHeight=19.sp)
                            if(ui.chinese)TextButton(onClick={ui.translationRetry++;close()}){Text("重新检查译文")}
                        }
                        Option("搜索歌词","点右侧直接应用，可撤回",I.Lyrics){ui.sheet="findLyrics"}
                        Option("导入中文译文","同一时间轴的 LRC 或同行数 TXT",I.Translate){translated.launch(arrayOf("*/*"))}
                        val zh=File(app.filesDir,"zh-"+t.id+".lrc")
                        if(remember(t.id,ui.translationRetry){zh.exists()})Option("移除手动译文","保留原文与手机中的文件",I.Undo){if(zh.delete()){ui.translationRetry++;close()}}
                        Option("资料诊断与刮削","查看歌词来源与缺项",I.ManageSearch){ui.inspect(t)}
                        UndoOption(ui,t,false)
                        Option("编辑原文",icon=I.Edit){ui.sheet="edit"}
                    }
                    "inspect"->if(t!=null)Inspect(ui,t){ui.importLyrics=true;pick.launch(arrayOf("*/*"))}
                    "findLyrics"->if(t!=null)key(t.id){FindLyrics(ui,t,sheetScroll)}
                    "clearHistory"->Option("确认清空"){app.scope.launch{db.forget("")};close()}
                    "delete"->if(t!=null)Option("仅移除记录","保留手机里的原文件"){app.scope.launch{db.remove(t.id)};close()}
                    "block"->if(t!=null)BlockFolder(ui,t)
                    "hidden"->HiddenFolders(ui)
                    "stats"->{
                        var info by remember{mutableStateOf("")}
                        LaunchedEffect(Unit){while(isActive){info=Diagnostics.report(p.currentPosition);delay(500)}}
                        Text(info,color=Ink,fontSize=14.sp)
                        Text("窗口统计不含首帧。角色、频谱与颜色为上次舞台采样。重置后返回播放页采集。",color=Mist,fontSize=12.sp)
                        TextButton(onClick={Diagnostics.reset();close()}){Text("重置统计")}
                    }
                    "custom"->PalettePicker(ui)
                    "lookup"->if(t!=null)key(t.id){Lookup(ui,t,sheetScroll)}
                    "more"->if(t!=null){
                        Spacer(Modifier.height(12.dp))
                        Row(Modifier.fillMaxWidth().clip(round).background(White.copy(.07f)).padding(vertical=6.dp)){
                            Quick("下一首",I.QueuePlayNext){p.addMediaItem((p.currentMediaItemIndex+1).coerceIn(0,p.mediaItemCount),t.item());close()}
                            Quick("入队",I.QueueMusic){p.addMediaItem(t.item());close()}
                            Quick(if(t.favorite)"已收藏" else "收藏",if(t.favorite)I.Favorite else I.FavoriteBorder){ui.like(t);close()}
                            Quick("歌单",I.PlaylistAdd){ui.sheet="list"}
                        }
                        Spacer(Modifier.height(9.dp))
                        var section by remember(t.id){mutableIntStateOf(0)}
                        val groups=listOf("资料","文件","管理")
                        Row(Modifier.fillMaxWidth().clip(round).background(Ink.copy(.27f)).padding(3.dp)){
                            groups.forEachIndexed{index,name->
                                val active=section==index
                                val fill by animateFloatAsState(if(active).17f else 0f,tween(200),label="section")
                                Box(Modifier.weight(1f).height(44.dp).clip(round).background(Foam.copy(fill))
                                    .selectable(active,role=androidx.compose.ui.semantics.Role.Tab){section=index},
                                    contentAlignment=Alignment.Center){Label(name,14,if(active)Foam else Dusk,active)}
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        androidx.compose.animation.Crossfade(section,animationSpec=tween(190),label="song actions"){page->
                            Column(Modifier.fillMaxWidth().animateContentSize()){
                                when(page){
                                    0->{
                                        SongAction(if(t.lyrics.isBlank())"搜索歌词" else "重新搜索歌词",icon=I.Lyrics){ui.sheet="findLyrics"}
                                        if(t.lyrics.isNotBlank())SongAction("歌词与译文",icon=I.Lyrics){ui.sheet="lyricTools"}
                                        SongAction("资料诊断与刮削",icon=I.ManageSearch){ui.inspect(t)}
                                        SongAction("编辑资料与歌词",icon=I.Edit){ui.sheet="edit"}
                                        UndoOption(ui,t,true)
                                    }
                                    1->{
                                        SongAction("选择封面",icon=I.Image){ui.importLyrics=false;pick.launch(arrayOf("image/*"))}
                                        SongAction("导入歌词",icon=I.Lyrics){ui.importLyrics=true;pick.launch(arrayOf("*/*"))}
                                        if(t.lyrics.isNotBlank())SongAction("导出 LRC"){ui.exportText=t.lyrics;export.launch(t.title+".lrc")}
                                        if(supportsDirectTagWrite(t.file))SongAction("写入并覆盖原文件","保持原音质，直接覆盖保存名称、封面与歌词",I.Save){ui.sheet="overwrite"}
                                        if(t.file.endsWith(".flac",true))SongAction("另存带标签的 FLAC","写入非空资料、封面及歌词，保留原件"){tagged.launch(t.title+" - 聆汐.flac")}
                                        SongAction("重新读取本地资料",icon=I.Refresh){app.resetTrackToLocal(t.id);close()}
                                    }
                                    else->{
                                        SongAction("播放器设置",icon=I.Tune){ui.navigate("settings")}
                                        SongAction("屏蔽所在文件夹",t.folder.ifBlank{"未获得所在目录权限"},I.FolderOff){ui.sheet="block"}
                                        if(t.played>0)SongAction("清除本曲历史"){app.scope.launch{db.forget(t.id)};close()}
                                        SongAction("从曲库移除",icon=I.DeleteOutline){ui.sheet="delete"}
                                    }
                                }
                            }
                        }
                    }
                    "edit"->if(t!=null){
                        val fields=remember(t){mutableStateListOf(t.title,t.artist,t.album,t.year,t.author,t.number,t.lyrics)}
                        Text(t.file,color=Mist,fontSize=12.sp)
                        listOf("标题","歌手","专辑","年份","作者","曲目号","歌词 / LRC").forEachIndexed{i,s->
                            OutlinedTextField(fields[i],{fields[i]=it},label={Text(s)},modifier=Modifier.fillMaxWidth(),maxLines=if(i==6)6 else 1)
                        }
                        Button(onClick={
                            app.scope.launch{
                                val old=db.find(t.id)?:return@launch
                                db.save(old.copy(title=fields[0].ifBlank{t.title},artist=fields[1],album=fields[2],year=fields[3],author=fields[4],number=fields[5],lyrics=fields[6],locked=true))
                            };close()
                        }){Text("保存到曲库并锁定")}
                    }
                    "batchExport"->{
                        val tracks=ui.all.associateBy{it.id}
                        for(ext in listOf("m3u8","m3u"))Option("导出 "+ui.batch.size+" 首 · "+ext.uppercase()){
                            ui.exportText="#EXTM3U\n"+ui.batch.mapNotNull{tracks[it]?.location}.joinToString("\n")
                            export.launch("聆汐."+ext)
                        }
                    }
                    "list"->{
                        val addIds=if(t!=null)listOf(t.id) else ui.batch
                        var name by remember{mutableStateOf("")}
                        OutlinedTextField(name,{name=it},label={Text("新歌单名称")})
                        Button(enabled=name.isNotBlank(),onClick={
                            val l=Playlist(name=name.trim(),ids=addIds.joinToString(","));app.scope.launch{db.save(l)};ui.chosen=l.id;close()
                        }){Text("创建")}
                        if(addIds.isNotEmpty())ui.lists.forEach{l->Option(l.name){app.scope.launch{db.save(l.copy(ids=(l.members()+addIds).joinToString(",")))};close()}}
                    }
                    "playlist"->if(playlist!=null){
                        var name by remember{mutableStateOf(playlist.name)}
                        OutlinedTextField(name,{name=it},label={Text("歌单名称")})
                        Option("保存名称"){if(name.isNotBlank())app.scope.launch{db.save(playlist.copy(name=name))};close()}
                        val map=ui.all.associateBy{it.id}
                        val ids=playlist.members()
                        Option("导出 M3U8","使用授权的本机 URI"){
                            ui.exportText="#EXTM3U\n"+ids.mapNotNull{map[it]}.joinToString("\n"){it.location}
                            export.launch(playlist.name+".m3u8")
                        }
                        ids.forEachIndexed{i,id->
                            Row(verticalAlignment=Alignment.CenterVertically){
                                Label(map[id]?.title?:"已移除",14,Ink,false,Modifier.weight(1f))
                                Btn(I.ArrowUpward,"上移"){if(i>0){val next=ids.toMutableList();next.add(i-1,next.removeAt(i));app.scope.launch{db.save(playlist.copy(ids=next.joinToString(",")))}}}
                                Btn(I.Close,"移除"){val next=ids.toMutableList();next.removeAt(i);app.scope.launch{db.save(playlist.copy(ids=next.joinToString(",")))}}
                            }
                        }
                        var confirm by remember{mutableStateOf(false)}
                        Option(if(confirm)"再次点击确认删除" else "删除歌单"){if(confirm){app.scope.launch{db.delete(playlist)};close()}else confirm=true}
                    }
                }
            }
        }
    }
 }
}
