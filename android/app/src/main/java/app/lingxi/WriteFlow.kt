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
import android.provider.MediaStore
import android.provider.Settings
import android.Manifest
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
    var usedFolder by rememberSaveable{mutableStateOf(false)}
    var usedMedia by rememberSaveable{mutableStateOf(false)}
    var offer by rememberSaveable{mutableStateOf(false)}
    var restore by rememberSaveable{mutableStateOf(false)}
    fun stop(message:String){
        Transport.error.value=(if(ids.size>1)"已写入 "+index+"/"+ids.size+" 首。 " else "")+message
        ids=arrayListOf();waiting=false;offer=false
    }
    fun resume(granted:Boolean){
        if(!granted)stop("已取消，后续文件未写入")
        else waiting=false
    }
    // Optional Android 12+ media management. The system still grants each concrete
    // MediaStore URI via createWriteRequest. Never request all-files access.
    val location=rememberLauncherForActivityResult(RequestPermission()){waiting=false}
    val manage=rememberLauncherForActivityResult(StartActivityForResult()){
        if(Build.VERSION.SDK_INT>=31 && MediaStore.canManageMedia(app) &&
            app.checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
            runCatching{location.launch(Manifest.permission.ACCESS_MEDIA_LOCATION)}.onFailure{waiting=false}
        }else waiting=false
    }
    if(offer && Build.VERSION.SDK_INT>=31){
        AlertDialog(onDismissRequest={stop("已取消，未写入此文件")},containerColor=Snow,
            title={Text("允许直接写入歌曲？",color=Ink)},
            text={Text("开启系统媒体管理后，聆汐可在你点写入时修改原文件。系统还可能请求媒体位置信息权限来减少确认，聆汐不读取位置。也可以只授权本次。",color=Mist)},
            confirmButton={TextButton(onClick={
                offer=false
                app.prefs.edit().putBoolean("write.manage.offered",true).apply()
                val intent=Intent(Settings.ACTION_REQUEST_MANAGE_MEDIA,Uri.parse("package:"+app.packageName))
                runCatching{manage.launch(intent)}.onFailure{waiting=false}
            }){Text("去授权",color=Blue)}},
            dismissButton={TextButton(onClick={
                app.prefs.edit().putBoolean("write.manage.offered",true).apply()
                offer=false;waiting=false
            }){Text("仅本次",color=Mist)}})
    }
    val consent=rememberLauncherForActivityResult(StartIntentSenderForResult()){resume(it.resultCode==Activity.RESULT_OK)}
    val folder=rememberLauncherForActivityResult(FolderGrantContract()){uri->
        if(uri!=null)app.grant(uri)
        resume(uri!=null)
    }
    LaunchedEffect(ids,index,waiting,usedFolder,usedMedia){
        if(waiting || ids.isEmpty())return@LaunchedEffect
        if(index>=ids.size){
            android.widget.Toast.makeText(app,if(restore)"已恢复原文件" else "已写入并校验 "+ids.size+" 首",android.widget.Toast.LENGTH_SHORT).show()
            ids=arrayListOf()
            return@LaunchedEffect
        }
        try{
            val t=app.db.find(ids[index])?:return@LaunchedEffect stop("找不到原曲目")
            val access=withContext(Dispatchers.IO){app.probe(t.uri(),usedFolder)}
            if(access is Access.Ready){
                withContext(Dispatchers.IO){app.writeOriginal(t,access.uri,restore)}
                usedFolder=false;usedMedia=false;index++
            }else if(access is Access.Consent){
                if(usedMedia)return@LaunchedEffect stop("系统未授予写入权限，请检查存储是否只读")
                if(Build.VERSION.SDK_INT>=31 && !app.prefs.getBoolean("write.manage.offered",false) &&
                    !MediaStore.canManageMedia(app)){
                    waiting=true;offer=true
                    return@LaunchedEffect
                }
                waiting=true;usedMedia=true
                consent.launch(IntentSenderRequest.Builder(access.sender).build())
            }else if(access is Access.Folder){
                if(usedFolder || usedMedia)return@LaunchedEffect stop("无法写入，请选择原歌曲所在的可写文件夹")
                waiting=true;usedFolder=true
                folder.launch(access.hint)
            }
        }catch(e:CancellationException){throw e}
        catch(e:RestoreNeeded){stop("已保留备份。请从这首歌的「写入并覆盖原文件」恢复")}
        catch(e:UnsupportedContainer){stop("这首歌的实际封装或索引暂不支持安全写入，原文件未修改")}
        catch(e:NoWriteSpace){stop("存储空间不足，无法备份原文件")}
        catch(e:SourceChanged){stop("原文件已变动，请重新扫描后再写入")}
        catch(e:SecurityException){stop("没有获得文件写入权限，请重新授权歌曲所在文件夹")}
        catch(e:java.io.FileNotFoundException){stop(if(e.message=="cover")"封面文件已丢失，请重新选择封面" else "原文件不可用，请重新扫描曲库")}
        catch(e:IllegalArgumentException){stop("标签或文件格式不支持安全写入，原文件未修改")}
        catch(e:IllegalStateException){stop("文件校验未通过，已停止写入")}
        catch(e:Exception){stop("写入失败，请检查文件是否只读或被占用")}
    }
    return {tracks,recover->
        if(ids.isNotEmpty())Transport.error.value="正在处理第 "+(index+1)+" 首，共 "+ids.size+" 首"
        else{index=0;usedFolder=false;usedMedia=false;waiting=false;restore=recover;ids=ArrayList(tracks.distinct())}
    }
}
