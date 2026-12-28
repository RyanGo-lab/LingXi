package app.lingxi

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*

@Composable internal fun FingerPanel(ui:Ui,worker:Scraper,ids:List<String>){
    var client by remember{mutableStateOf("")}
    var user by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    FingerFields(ui,worker,ids,client,user,{client=it},{user=it},busy){busy=it}
}

@Composable internal fun LocalProbe(ui:Ui,id:String,onTesting:(Boolean)->Unit={}){
    var note by remember(id){mutableStateOf("")}
    var testing by remember{mutableStateOf(false)}
    val scope=rememberCoroutineScope()

    TextButton(enabled=!testing,onClick={
        testing=true;onTesting(true)
        scope.launch{
            try{
                val row=withContext(Dispatchers.IO){ui.app.db.find(id)}?:error("file")
                val print=localPrint(ui.app,row)
                note="已在本机生成指纹 · "+print.seconds+" 秒 · 未联网"
            }catch(e:CancellationException){throw e}
            catch(_:Exception){note="此文件无法提取指纹"}
            catch(_:LinkageError){note="本机指纹组件不可用"}
            finally{testing=false;onTesting(false)}
        }
    }){Text(if(testing)"正在检测…" else "仅在本机测试第一首歌曲")}
    if(note.isNotEmpty())Text(note,color=Mist,fontSize=13.sp)
}

@Composable private fun FingerFields(ui:Ui,worker:Scraper,ids:List<String>,client:String,user:String,
    setClient:(String)->Unit,setUser:(String)->Unit,testing:Boolean,onTesting:(Boolean)->Unit){
    val vault=worker.vault
    val scope=rememberCoroutineScope()
    val state by worker.state.collectAsState()
    var saved by remember{mutableStateOf(vault.saved)}
    var enabled by remember{mutableStateOf(vault.enabled)}
    var note by remember{mutableStateOf("")}
    var editing by remember{mutableStateOf(!saved)}
    Text("普通刮削后仍缺封面且歌名或歌手未知时，自动向 AcoustID 查询指纹和时长。不上传音频。密钥加密保存在本机。",fontSize=13.sp,color=Mist)
    if(saved){
        Toggle("自动指纹补查",enabled){enabled=it;vault.enable(it)}
        TextButton(onClick={editing=!editing}){Text(if(editing)"收起" else "更换密钥")}
        TextButton(enabled=!testing,onClick={vault.clear();saved=false;enabled=false;editing=true;setClient("");setUser("");note="已清除本机密钥"}){Text("清除密钥")}
    }
    if(editing){
        val colors=OutlinedTextFieldDefaults.colors(focusedTextColor=Ink,unfocusedTextColor=Ink,focusedLabelColor=Blue,unfocusedLabelColor=Mist,unfocusedBorderColor=Mist.copy(alpha=.5f))
        OutlinedTextField(client,{setClient(it.trim())},colors=colors,singleLine=true,label={Text("应用密钥 · client")},visualTransformation=PasswordVisualTransformation())
        OutlinedTextField(user,{setUser(it.trim())},colors=colors,singleLine=true,label={Text("个人密钥 · 服务要求时填写")},visualTransformation=PasswordVisualTransformation())
        val valid=Regex("[a-zA-Z0-9_-]{5,128}")
        Button(enabled=!testing && client.matches(valid) && (user.isEmpty() || user!=client && user.matches(valid)),onClick={
            onTesting(true)
            scope.launch{
                try{vault.save(PrintKeys(client,user));saved=true;enabled=true;editing=false;setClient("");setUser("");note="已保存并开启，首次查询时验证"}
                catch(e:Exception){note="保存失败，请检查系统密钥库"}
                finally{onTesting(false)}
            }
        }){Text("保存并开启自动补查")}
    }
    if(note.isNotEmpty())Text(note,color=Mist)
    if(ids.isEmpty() || state.running || state.done<state.total && !worker.resumingPrint)return
    LocalProbe(ui,ids.first(),onTesting)
    Button(enabled=!testing && saved && !editing,onClick={
        scope.launch{
            val keys=vault.read()
            if(keys==null){note="请重新保存密钥";return@launch}
            val next=if(worker.resumingPrint)null else WorkPlan(ids,Goal.BOTH,true,false,broad=true,fingerprint=true)
            worker.start(next,keys)
        }
    }){Text(if(worker.resumingPrint)"继续指纹补查" else "单独补查 "+ids.size+" 首")}
}