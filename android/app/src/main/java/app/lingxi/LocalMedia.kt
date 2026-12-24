package app.lingxi

import android.media.MediaMetadataRetriever as Tags
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract as Docs
import android.util.Size
import java.io.File
import kotlinx.coroutines.*

fun Track.validArt()=cover.isNotEmpty() && File(cover+"160.jpg").length()>0L && File(cover+"1000.jpg").length()>0L

fun <T> sideLyric(index:Map<String,T>,file:String):T?{
 val stem=file.lowercase().substringBeforeLast('.')
 val endings=listOf(".lrc",".zh.lrc",".zh-cn.lrc",".txt")
 endings.firstNotNullOfOrNull{index[stem+it]}?.let{return it}
 val tidy=cleanTitle(stem).replace(Regex("""^\d{1,3}[.、_-]\s+"""),"").trim()
 if(tidy==stem || tidy.isBlank())return null
 return endings.firstNotNullOfOrNull{index[tidy+it]}
}
fun <T> sideArt(index:Map<String,T>,file:String):T?{
 val stem=file.lowercase().substringBeforeLast('.')
 for(n in listOf(stem,"cover","folder","front","album","albumart"))for(e in listOf(".jpg",".jpeg",".png",".webp"))index[n+e]?.let{return it}
 return null
}

data class Found(val cover:String,val lyrics:String,val rate:String,val bits:String,val tags:Map<String,String>)
fun Lingxi.readLocal(t:Track,u:Uri,m:Tags?,lrc:Uri?,jpg:Uri?):Found{
 val raw=runCatching{contentResolver.openInputStream(u)?.use{Embedded().read(it)}}.getOrNull()?:Embedded()
 fun save(bytes:ByteArray?)=runCatching{bytes?.let{picture(t.id,it)}}.getOrNull().orEmpty()
 val cover=if(t.validArt())t.cover else save(raw.art)
    .ifEmpty{save(runCatching{m?.embeddedPicture}.getOrNull())}
    .ifEmpty{save(runCatching{jpg?.let{contentResolver.openInputStream(it)?.use{f->f.bounded(16*1024*1024)}}}.getOrNull())}
    .ifEmpty{
        if(Build.VERSION.SDK_INT>=29 && u.authority=="media")runCatching{storeImage(t.id,contentResolver.loadThumbnail(u,Size(1000,1000),null))}.getOrNull().orEmpty()
        else ""
    }
 val words=t.lyrics.ifBlank{raw.lyrics}.ifBlank{
    runCatching{lrc?.let{contentResolver.openInputStream(it)?.use{f->decodeText(f.bounded(1024*1024))}}}.getOrNull().orEmpty()
 }
 fun field(k:Int)=runCatching{m?.extractMetadata(k)?.toIntOrNull()?.takeIf{it>0}?.toString()}.getOrNull()
 val rate=raw.rate.takeIf{it>0}?.toString()?:if(Build.VERSION.SDK_INT>=31)field(Tags.METADATA_KEY_SAMPLERATE)?:t.sampleRate else t.sampleRate
 val bits=raw.bits.takeIf{it>0}?.toString()?:if(Build.VERSION.SDK_INT>=31)field(Tags.METADATA_KEY_BITS_PER_SAMPLE)?:t.bits else t.bits
 return Found(cover,words,rate,bits,raw.tags)
}

internal fun Lingxi.neighbours(t:Track,cache:MutableMap<String,Map<String,Uri>>):Map<String,Uri>{
 val original=t.uri()
 val u:Uri
 val parent:String
 if(Docs.isTreeUri(original)){
    u=original
    parent=Docs.getDocumentId(u).substringBeforeLast('/',Docs.getTreeDocumentId(u))
 }else{
    if(original.authority!="media" || t.folder.isBlank())return emptyMap()
    val dir=directoryKey(t.folder)
    parent="primary:"+dir
    u=musicRoots.value.asSequence().map(Uri::parse)
        .filter{it.authority=="com.android.externalstorage.documents" && containsDir(Docs.getTreeDocumentId(it),parent)}
        .maxByOrNull{Docs.getTreeDocumentId(it).length}?:return emptyMap()
 }
 return cache.getOrPut(u.authority+":"+parent){
    val files=mutableMapOf<String,Uri>()
    contentResolver.query(Docs.buildChildDocumentsUriUsingTree(u,parent),arrayOf("document_id","_display_name"),null,null,null)?.use{c->
        while(c.moveToNext())files[c.getString(1).orEmpty().lowercase()]=Docs.buildDocumentUriUsingTree(u,c.getString(0))
    }
    files
 }.takeIf{Docs.isTreeUri(original) || t.file.lowercase() in it}.orEmpty()
}

fun Lingxi.repair(automatic:Boolean=false,only:String?=null){
 if(repairTask?.isActive==true || automatic && prefs.getBoolean("readLocalV2",false))return
 repairTask=scope.launch{
    val cache=mutableMapOf<String,Map<String,Uri>>()
    var art=0;var lyrics=0;var failed=0
    val batch=mutableListOf<Pair<Track,Track>>()
    try{
        val exclusions=blocked.value
        val rows=db.snapshot().filter{(only==null || it.id==only) && !isBlocked(it.folder,exclusions) && (!it.validArt() || it.lyrics.isBlank() || it.sampleRate.isBlank() || it.bits.isBlank())}
        for((i,t) in rows.withIndex()){
            ensureActive()
            if(i%8==0)recovery.value="本地检查  "+(i+1)+" / "+rows.size
            val files=runCatching{neighbours(t,cache)}.getOrDefault(emptyMap())
            val m=Tags()
            try{
                val opened=runCatching{m.setDataSource(this@repair,t.uri())}.isSuccess
                val local=readLocal(t,t.uri(),if(opened)m else null,sideLyric(files,t.file),sideArt(files,t.file))
                if(!opened && local.cover.isBlank() && local.lyrics.isBlank())failed++
                if(local.cover.isNotBlank() && local.cover!=t.cover)art++
                if(t.lyrics.isBlank() && local.lyrics.isNotBlank())lyrics++
                val new=t.copy(cover=local.cover,lyrics=local.lyrics,bits=local.bits,sampleRate=local.rate)
                if(new!=t)batch+=t to new
            }catch(e:Exception){failed++}finally{runCatching{m.release()}}
            if(batch.size>=16){db.restoreAll(batch);batch.clear()}
            if(i%6==0)delay(24)
        }
        if(batch.isNotEmpty())db.restoreAll(batch)
        if(automatic)prefs.edit().putBoolean("readLocalV2",true).apply()
        recovery.value="已检查 "+rows.size+" 首 · 新增封面 "+art+" 张、歌词 "+lyrics+" 首"+if(failed>0)" · 无法读取 "+failed+" 首" else ""
    }catch(e:CancellationException){recovery.value="已停止本地检查"}catch(e:Exception){recovery.value="检查中断，请检查目录授权后重试"}
 }
}
