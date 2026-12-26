package app.lingxi

import android.net.Uri
import com.google.android.gms.tasks.Task
import com.google.mlkit.nl.translate.*
import com.google.mlkit.common.model.DownloadConditions
import java.io.File
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.*
import org.json.JSONObject

private suspend fun <T> Task<T>.resultOnDevice():T=suspendCancellableCoroutine{continuation->
    addOnCompleteListener{task->
        if(continuation.isActive){
            if(task.isSuccessful)continuation.resume(task.result)
            else continuation.resumeWithException(task.exception?:IllegalStateException("模型服务未就绪"))
        }
    }
}

suspend fun Lingxi.bilingual(t:Track):List<Line> = withContext(Dispatchers.IO){
    val original=parseLrc(t.lyrics)
    if(original.isEmpty() || original.all{existingChinese(it)})return@withContext original
    val custom=File(filesDir,"zh-"+t.id+".lrc")
    val local=runCatching{
        if(custom.isFile)custom.readText() else {
            val files=neighbours(t,mutableMapOf())
            val stem=t.file.lowercase().substringBeforeLast('.')
            val file=listOf(".zh.lrc",".zh-cn.lrc",".zh-hans.lrc",".chs.lrc",".cn.lrc",".translated.lrc",".zh.txt")
                .firstNotNullOfOrNull{files[stem+it]}
            file?.let{contentResolver.openInputStream(it)?.use{f->decodeText(f.bounded(1024*1024))}}
        }
    }.getOrNull()
    completeRefrains(if(local.isNullOrBlank())original else joinChinese(original,parseSide(local)))
}
suspend fun Lingxi.importChinese(t:Track,uri:Uri)=withContext(Dispatchers.IO){
    val text=contentResolver.openInputStream(uri)!!.use{decodeText(it.bounded(1024*1024))}
    val original=parseLrc(t.lyrics)
    val combined=joinChinese(original,parseSide(text))
    val count=combined.zip(original).count{it.first.text!=it.second.text}
    require(count>0)
    File(filesDir,"zh-"+t.id+".lrc").writeText(text)
    count
}
suspend fun Lingxi.translateSong(t:Track,lines:List<Line>,position:Long,emit:(String,String)->Unit,notice:(String)->Unit){
    val jp=japaneseSong(lines)
    val first=lyricIndex(lines,position).coerceAtLeast(0)
    val jobs=(lines.drop(first)+lines.take(first)).mapNotNull{line->
        val lang=translationLanguage(line,jp)?:return@mapNotNull null
        val src=line.text.substringBefore('\n')
        if(src.length>1500)null else src to lang
    }.distinctBy{it.first}
    if(jobs.isEmpty()){notice("未检测到需要翻译的英日文");return}
    val file=File(cacheDir,"zh-"+UUID.nameUUIDFromBytes((t.id+t.lyrics).toByteArray())+".json")
    val cache=withContext(Dispatchers.IO){runCatching{JSONObject(file.readText())}.getOrDefault(JSONObject())}
    val missing=jobs.filter{(src,_)->
        val saved=cache.optString(src)
        if(saved.isNotBlank())emit(src,saved)
        saved.isBlank()
    }
    val clients=mutableMapOf<String,Translator>()
    val unavailable=mutableSetOf<String>()
    var failed=0
    try{
        for((src,lang) in missing){
            currentCoroutineContext().ensureActive()
            if(lang in unavailable)continue
            try{
                var engine=clients[lang]
                if(engine==null){
                    val options=TranslatorOptions.Builder().setSourceLanguage(lang).setTargetLanguage(TranslateLanguage.CHINESE).build()
                    engine=Translation.getClient(options)
                    val model=engine
                    notice("正在准备"+(if(lang=="ja")"日语" else "英语")+"与中文模型")
                    val conditions=DownloadConditions.Builder().apply{if(prefs.getBoolean("wifiTranslation",true))requireWifi()}.build()
                    val ready=try{withTimeoutOrNull(90000){model.downloadModelIfNeeded(conditions).resultOnDevice();true}}catch(e:Throwable){model.close();throw e}
                    if(ready!=true){model.close();unavailable+=lang;continue}
                    clients[lang]=model
                }
                val dest=engine.translate(src).resultOnDevice().trim()
                if(dest.isNotBlank() && dest!=src){
                    cache.put(src,dest)
                    emit(src,dest)
                    if(cache.length()%8==0)withContext(Dispatchers.IO){runCatching{file.writeText(cache.toString())}}
                }
                notice("已生成 "+cache.length()+" 行中文译文")
            }catch(e:CancellationException){throw e}
            catch(e:Exception){failed++;if(lang !in clients || failed>=3)unavailable+=lang}
        }
    }finally{
        clients.values.forEach{it.close()}
        if(cache.length()>0 && missing.isNotEmpty())withContext(NonCancellable+Dispatchers.IO){runCatching{file.writeText(cache.toString())}}
    }
    notice(if(unavailable.isNotEmpty() || failed>0)"部分译文未就绪，请连接可访问模型服务的网络后重试，或导入中文 LRC"
        else "本机译文 · "+cache.length()+" 行")
}
