package app.lingxi

import android.content.SharedPreferences
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

private val portableFlags=setOf("pet.dolphin","pet.ambient","pet.bars","liora.notes","pet.playful","pet.extras","awake","dim","pen")
private fun portableSettings(p:SharedPreferences)=JSONObject().apply{
    for((k,v) in p.all)if(k in portableFlags||k in setOf("appearance","pet","scene")||k.startsWith("user.eq."))put(k,v)
}
private fun ImportSong.json()=JSONArray().put(name).put(by).put(time).put(album)
internal fun exportPortable(rows:List<Track>,lists:List<Playlist>,prefs:SharedPreferences):String {
    val map=rows.associateBy{it.id}
    val favorites=JSONArray()
    rows.filter{it.favorite}.forEach{favorites.put(it.portable().json())}
    val all=JSONArray()
    lists.forEach{list->
        val tracks=JSONArray()
        list.members().forEach{id->
            val song=map[id]?.portable()?:ImportSong.read(id)?:ImportSong("已移除的本地歌曲")
            tracks.put(song.json())
        }
        all.put(JSONObject().put("name",list.name).put("songs",tracks))
    }
    return JSONObject().put("lingxi",1).put("lists",all).put("favorites",favorites)
        .put("preferences",portableSettings(prefs)).toString()
}
internal data class TransferPlan(val lists:List<Playlist>,val likes:List<String>,val gaps:Int,val settings:JSONObject)
internal fun planRestore(data:String,tracks:List<Track>,taken:List<String>):TransferPlan {
    val source=JSONObject(data)
    require(source.optInt("lingxi")==1){"请选择聆汐备份文件"}
    val index=SongIndex(tracks)
    val names=taken.toMutableSet()
    var gaps=0
    var total=0
    val output=mutableListOf<Playlist>()
    fun resolve(a:JSONArray):List<String>{
        total+=a.length()
        require(total<=50000){"备份过大"}
        return List(a.length()){i->
            val entry=a.getJSONArray(i)
            val song=ImportSong(entry.getString(0).take(240),entry.optString(1).take(160),entry.optLong(2).coerceIn(0,86400000),entry.optString(3).take(160))
            index.match(song).match?:song.pending().also{gaps++}
        }
    }
    val lists=source.optJSONArray("lists")?:JSONArray()
    require(lists.length()<=2000){"歌单数量过多"}
    for(i in 0 until lists.length()){
        val list=lists.getJSONObject(i)
        val name=playlistName(list.optString("name"),names)
        names+=name
        output+=Playlist(name=name,ids=savedSlots(resolve(list.getJSONArray("songs"))))
    }
    val (pending,likes)=resolve(source.optJSONArray("favorites")?:JSONArray()).partition{it.startsWith("~1")}
    if(pending.isNotEmpty())output+=Playlist(name=playlistName("待补收藏",names),ids=savedSlots(pending))
    return TransferPlan(output,likes.distinct(),gaps,source.optJSONObject("preferences")?:JSONObject())
}
internal fun restorePrefs(prefs:SharedPreferences,s:JSONObject){
    val edit=prefs.edit()
    for(k in s.keys()){
        val v=s.opt(k)
        when{
            k in portableFlags&&v is Boolean->edit.putBoolean(k,v)
            k in setOf("appearance","pet")&&v is Int&&v in 0..2->edit.putInt(k,v)
            k=="scene"&&v is String&&Scene.entries.any{it.name==v}->edit.putString(k,v)
            k.startsWith("user.eq.")&&k.length in 9..90&&!prefs.contains(k)&&v is String&&v.length<4096&&Eq.decode(v).graphic()->edit.putString(k,v)
        }
    }
    edit.apply()
}
private fun Ui.applyPortable(s:JSONObject){
    restorePrefs(prefs,s)
    Appearance.mode=prefs.getInt("appearance",Appearance.mode).coerceIn(0,2)
    pet=prefs.getInt("pet",pet).coerceIn(0,2);dolphin=prefs.getBoolean("pet.dolphin",dolphin)
    playful=prefs.getBoolean("pet.playful",playful);ambient=prefs.getBoolean("pet.ambient",ambient)
    sideBars=prefs.getBoolean("pet.bars",sideBars);seaNotes=prefs.getBoolean("liora.notes",seaNotes)
    extras=prefs.getBoolean("pet.extras",extras);pen=prefs.getBoolean("pen",pen)
    dim=prefs.getBoolean("dim",dim);awake=prefs.getBoolean("awake",awake)
    Scene.entries.find{it.name==s.optString("scene")}?.let{show(it)}
}
@Composable internal fun PortableSheet(ui:Ui){
    val app=ui.app
    val scope=rememberCoroutineScope()
    var busy by remember{mutableStateOf(false)}
    var status by remember{mutableStateOf("")}
    var plan by remember{mutableStateOf<TransferPlan?>(null)}
    var options by remember{mutableStateOf(false)}
    fun task(body:suspend ()->Unit){
        if(busy)return
        status="";busy=true
        scope.launch{
            try{body()}catch(e:CancellationException){throw e}
            catch(e:Exception){status="未完成，请检查备份文件、可用空间及读写权限"}
            finally{busy=false}
        }
    }
    val output=rememberLauncherForActivityResult(CreateDocument("application/json")){uri->if(uri!=null)task{
        withContext(Dispatchers.IO){
            val text=exportPortable(ui.stored,app.db.allLists(),app.prefs).toByteArray()
            require(text.size<=12*1024*1024)
            requireNotNull(app.contentResolver.openOutputStream(uri,"wt")).use{it.write(text)}
        }
        status="备份已保存"
    }}
    val input=rememberLauncherForActivityResult(OpenDocument()){uri->if(uri!=null)task{
        plan=withContext(Dispatchers.IO){
            val bytes=requireNotNull(app.contentResolver.openInputStream(uri)).use{it.bounded(12*1024*1024)}
            planRestore(decodeText(bytes),ui.all,app.db.allLists().map{it.name})
        }
        options=false
    }}
    TransferPanel("迁移与备份",{if(!busy)ui.sheet=""}){
        Column(Modifier.verticalScroll(rememberScrollState())){
            val preview=plan
            if(busy)TideProgress(Modifier.fillMaxWidth().padding(vertical=15.dp))
            else if(preview==null){
                Option("备份到文件","保存歌单、收藏、常用界面设置和自定义均衡预设",I.Save){output.launch("聆汐备份.json")}
                Rule()
                Option("从文件恢复","请先在新手机扫描本地音乐",I.Restore){input.launch(arrayOf("*/*"))}
                Text("备份不含音频文件、路径或授权信息。可自行将文件传到另一台手机。",fontSize=13.sp,color=Mist)
            }else{
                Text("新增 "+preview.lists.size+" 个歌单，匹配 "+preview.likes.size+" 首收藏，待补 "+preview.gaps+" 首。",color=Ink)
                if(preview.settings.length()>0)Toggle("一并恢复界面设置和预设",options){options=it}
                Text("同名歌单另存，收藏合并。缺少的设置保持原样，通知、锁屏与设备音量不变。未匹配收藏单独留在「待补收藏」。",color=Mist,fontSize=13.sp)
                Row{
                    TextButton(onClick={plan=null}){Text("取消")}
                    Button(onClick={task{
                        withContext(Dispatchers.IO){app.db.restorePortable(preview.lists,preview.likes)}
                        if(options)ui.applyPortable(preview.settings)
                        Tide.update(app);plan=null;status="已恢复，原有歌单已保留"
                    }}){Text("确认恢复")}
                }
            }
            if(status.isNotBlank())Text(status,color=Blue,modifier=Modifier.padding(top=12.dp))
        }
    }
}
