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
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import kotlinx.coroutines.*
import kotlin.math.*

import android.app.Activity
import android.content.Intent
import android.content.Context
import androidx.activity.result.IntentSenderRequest

private fun Intent.documentAccess()=addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
internal class FolderGrantContract:OpenDocumentTree(){
    override fun createIntent(context:Context,input:Uri?)=super.createIntent(context,input).documentAccess()
}
internal class MusicFiles:OpenMultipleDocuments(){
    override fun createIntent(context:Context,input:Array<String>)=super.createIntent(context,input).documentAccess()
}

@Composable internal fun rememberWriteQueue(ui:Ui):(List<String>,Boolean)->Unit{
    val app=ui.app
    var ids by rememberSaveable{mutableStateOf<List<String>>(emptyList())}
    var index by rememberSaveable{mutableIntStateOf(0)}
    var waiting by rememberSaveable{mutableStateOf(false)}
    var retried by rememberSaveable{mutableStateOf(false)}
    var restore by rememberSaveable{mutableStateOf(false)}
    fun stop(message:String){
        Transport.error.value=(if(ids.size>1)"已写入 "+index+"/"+ids.size+" 首。 " else "")+message
        ids=arrayListOf();waiting=false
    }
    fun resume(granted:Boolean){
        if(!granted)stop("已取消，后续文件未写入")
        else{retried=true;waiting=false}
    }
    val consent=rememberLauncherForActivityResult(StartIntentSenderForResult()){resume(it.resultCode==Activity.RESULT_OK)}
    val folder=rememberLauncherForActivityResult(FolderGrantContract()){uri->
        if(uri!=null)app.grant(uri)
        resume(uri!=null)
    }
    LaunchedEffect(ids,index,waiting){
        if(waiting || ids.isEmpty())return@LaunchedEffect
        if(index>=ids.size){
            android.widget.Toast.makeText(app,if(restore)"已恢复原文件" else "已写入并校验 "+ids.size+" 首",android.widget.Toast.LENGTH_SHORT).show()
            ids=arrayListOf()
            return@LaunchedEffect
        }
        try{
            val t=app.db.find(ids[index])?:return@LaunchedEffect stop("找不到原曲目")
            val access=withContext(Dispatchers.IO){app.probe(t.uri())}
            if(access is Access.Ready){
                withContext(Dispatchers.IO){app.writeOriginal(t,access.uri,restore)}
                retried=false;index++
            }else if(retried)stop("仍然无法写入，请确认已授权歌曲所在目录且存储可写")
            else{
                waiting=true
                if(access is Access.Consent)consent.launch(IntentSenderRequest.Builder(access.sender).build())
                else folder.launch(t.uri())
            }
        }catch(e:CancellationException){throw e}
        catch(e:RestoreNeeded){stop("已保留备份。请从这首歌的「写入并覆盖原文件」恢复")}
        catch(e:Exception){stop("未完成写入，请检查文件格式、存储空间和授权")}
    }
    return {tracks,recover->
        if(ids.isNotEmpty())Transport.error.value="正在处理第 "+(index+1)+" 首，共 "+ids.size+" 首"
        else{index=0;retried=false;waiting=false;restore=recover;ids=ArrayList(tracks.distinct())}
    }
}
