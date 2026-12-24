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

data class PageMark(val index:Int,val offset:Int,val anchor:String?)
fun PageMark.locate(keys:List<String>):Int{
    val i=if(anchor==null)-1 else keys.indexOf(anchor)
    return if(i>=0 && !(index>=6 && i<2 && keys.size>index))i else index.coerceIn(0,keys.lastIndex.coerceAtLeast(0))
}
internal fun encodePageMarks(marks:Map<String,PageMark>):String{
    fun esc(s:String)=java.net.URLEncoder.encode(s,"UTF-8")
    return marks.entries.filter{(k,_)->k.startsWith("list:") || k.startsWith("directories:") || k=="home"}
        .takeLast(48)
        .joinToString("\n"){(k,v)->
            "${v.index}\t${v.offset}\t${esc(k)}\t${v.anchor?.let(::esc).orEmpty()}"
        }
}
internal fun decodePageMarks(raw:String):Map<String,PageMark>{
    if(raw.isBlank())return emptyMap()
    val out=LinkedHashMap<String,PageMark>()
    for(line in raw.lineSequence()){
        val parts=line.split('\t')
        if(parts.size<3)continue
        val idx=parts[0].toIntOrNull()?.coerceAtLeast(0)?:continue
        val off=parts[1].toIntOrNull()?.coerceAtLeast(0)?:continue
        val key=runCatching{java.net.URLDecoder.decode(parts[2],"UTF-8")}.getOrNull()?.takeIf{it.isNotEmpty()}?:continue
        val anchor=parts.getOrNull(3)?.takeIf{it.isNotEmpty()}?.let{runCatching{java.net.URLDecoder.decode(it,"UTF-8")}.getOrNull()}
        out[key]=PageMark(idx,off,anchor)
    }
    return out
}
fun occurrenceKeys(ids:List<String>):List<String>{
    val counts=mutableMapOf<String,Int>()
    return ids.map{id->val n=counts.getOrDefault(id,0);counts[id]=n+1;id+"#"+n}
}
// Rank by a stable per-file random key. Requeries and filtering preserve relative order.
internal fun shuffledTracks(rows:List<Track>,seed:Long):List<Track>{
    fun rank(id:String):Long{
        var x=seed
        for(c in id)x=(x xor c.code.toLong())*1099511628211L
        x=(x xor (x ushr 30))*-4658895280553007687L
        x=(x xor (x ushr 27))*-7723592293110705685L
        return x xor (x ushr 31)
    }
    return rows.map{rank(it.id) to it}.sortedWith(compareBy<Pair<Long,Track>>{it.first}.thenBy{it.second.id}).map{it.second}
}
class PageMemory(private val prefs:android.content.SharedPreferences?=null){
    val marks=object:LinkedHashMap<String,PageMark>(40,.75f,true){
        override fun removeEldestEntry(eldest:MutableMap.MutableEntry<String,PageMark>?)=size>64
    }.apply{
        prefs?.getString("page.marks","")?.let{putAll(decodePageMarks(it))}
    }
    val offsets=mutableMapOf<String,Int>()
    var sort by mutableIntStateOf((prefs?.getInt("library.sort",0)?:0).coerceIn(0,7))
    var reverse by mutableStateOf(prefs?.getBoolean("library.reverse",false)?:false)
    var shuffleSeed by mutableLongStateOf(prefs?.getLong("library.seed",0L)?:0L)
    fun rememberMark(name:String,mark:PageMark){
        if(marks[name]==mark)return
        marks[name]=mark
        if(name.startsWith("list:") || name.startsWith("directories:") || name=="home"){
            prefs?.edit()?.putString("page.marks",encodePageMarks(marks))?.apply()
        }
    }
    fun cycleOrder(prefs:android.content.SharedPreferences){
        when{
            shuffleSeed!=0L->setOrder(prefs,sort,false,0L)
            !reverse->setOrder(prefs,sort,true,0L)
            else->setOrder(prefs,sort,false,kotlin.random.Random.nextLong(1L,Long.MAX_VALUE))
        }
    }
    fun setOrder(prefs:android.content.SharedPreferences,index:Int,desc:Boolean,seed:Long){
        sort=index;reverse=desc;shuffleSeed=seed
        prefs.edit().putInt("library.sort",index).putBoolean("library.reverse",desc).putLong("library.seed",seed).apply()
    }
    var selected by mutableStateOf(setOf<String>())
    var selecting by mutableStateOf(false)
}
@Composable fun Ui.position(id:String):ScrollState{
    val scroller=remember(id){ScrollState(pages.offsets[id]?:0)}
    DisposableEffect(id,scroller){onDispose{pages.offsets[id]=scroller.value}}
    return scroller
}
@Composable fun Ui.pageList(name:String,keys:List<String>,first:Int=0):LazyListState{
    // Never let the temporary empty-state row overwrite a saved position during async loading.
    if(keys.isEmpty())return remember(name){LazyListState()}
    val state=remember(name){
        val mark=pages.marks[name]
        LazyListState(mark?.locate(keys)?:first,mark?.offset?:0)
    }
    val rows by key(name){rememberUpdatedState(keys)}
    LaunchedEffect(name,state){
        snapshotFlow{if(state.isScrollInProgress)null else state.layoutInfo.visibleItemsInfo.firstOrNull{it.index==state.firstVisibleItemIndex}?.let{
            PageMark(it.index,state.firstVisibleItemScrollOffset,it.key as? String)
        }}.collect{if(it!=null)pages.rememberMark(name,it)}
    }
    DisposableEffect(name,state){
        onDispose{
            val index=state.firstVisibleItemIndex
            val anchor=state.layoutInfo.visibleItemsInfo.firstOrNull{it.index==index}?.key as? String
            if(anchor!=null || rows.isNotEmpty() && state.layoutInfo.totalItemsCount>0)
                pages.rememberMark(name,PageMark(index,state.firstVisibleItemScrollOffset,anchor?:rows.getOrNull(index)))
        }
    }
    return state
}
