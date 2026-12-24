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

@Composable fun BlockFolder(ui:Ui,t:Track){
 val root=directoryKey(t.folder)
 if(root.isBlank()){
    Text("这首歌未提供可确认的目录。请在导入页授权所在文件夹后再操作。",color=Mist)
    return
 }
 var recursive by remember{mutableStateOf(true)}
 val rule=(if(recursive)"+" else "=")+root
 val affected=remember(ui.all,rule){ui.all.count{isBlocked(it.folder,setOf(rule))}}
 Text(t.folder,Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Blue.copy(.08f)).padding(14.dp),color=Ink,fontSize=15.sp,fontWeight=FontWeight.SemiBold)
 Row(verticalAlignment=Alignment.CenterVertically){
    Checkbox(recursive,{recursive=it});Text("同时屏蔽子文件夹")
 }
 Text("将从首页和曲库隐藏 "+affected+" 首音频，以后扫描也会跳过。原文件、收藏、歌单和当前播放队列保留。可在设置中恢复。",color=Mist,fontSize=14.sp)
 Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End){
    TextButton(onClick={ui.sheet=""}){Text("取消")}
    Button(onClick={ui.app.setHidden(rule,true);ui.sheet="";ui.undone=rule}){Text("确认屏蔽")}
 }
}
@Composable fun HiddenFolders(ui:Ui){
 val rules by ui.app.blocked.collectAsState()
 if(rules.isEmpty())Text("暂无屏蔽目录。可从曲目菜单中添加。",color=Mist)
 rules.sorted().forEach{rule->
    Column(Modifier.fillMaxWidth().padding(vertical=6.dp)){
        Text(rule.drop(1),color=Ink,fontWeight=FontWeight.SemiBold)
        Row(verticalAlignment=Alignment.CenterVertically){
            Label(if(rule.startsWith("+"))"含子目录" else "仅此目录",13,Mist,false,Modifier.weight(1f))
            TextButton(onClick={ui.app.setHidden(rule,false);ui.undone=null}){Text("解除屏蔽")}
        }
        HorizontalDivider(color=Blue.copy(.12f))
    }
 }
 if(rules.isNotEmpty())Text("解除后会恢复已有曲目。屏蔽期间新增的文件需要重新扫描。",color=Mist,fontSize=13.sp)
}
@Composable fun LocalCheck(ui:Ui){
 val status by ui.app.recovery.collectAsState()
 val active=ui.app.repairTask?.isActive==true
 Option(if(active)"停止本地检查" else "检查已有封面与歌词",status.ifBlank{"只读本地文件，不联网、不修改原曲"},if(active)I.StopCircle else I.ManageSearch){
    if(active)ui.app.repairTask?.cancel() else ui.app.repair()
 }
}
