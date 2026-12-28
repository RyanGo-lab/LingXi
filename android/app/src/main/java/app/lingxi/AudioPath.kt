package app.lingxi

import android.media.AudioDeviceInfo
import android.media.AudioTrack
import android.media.AudioManager
import android.content.SharedPreferences
import java.lang.ref.WeakReference
import androidx.compose.runtime.mutableIntStateOf

internal object AudioPath{
    @Volatile private var track=WeakReference<AudioTrack>(null)
    val responseRevision=mutableIntStateOf(0)
    @Volatile var route=ListeningRoute()
        private set(value){
            if(field!=value){
                field=value
                responseRevision.intValue++
            }
        }
    fun effectiveRoute(boundToProfile:Boolean=bound || songBound):ListeningRoute{
        val r=route
        return if(boundToProfile && r.correction!=null)r.copy(correction=null) else r
    }
    private var radio=Radio.CLASSIC
    var requested=BluetoothUse.AUTO
        private set
    fun select(prefs:SharedPreferences,id:String,use:BluetoothUse):Boolean{
        if(id.isEmpty() || key!=id || route.kind!=OutputKind.BLUETOOTH)return false
        val editor=prefs.edit()
        if(use==BluetoothUse.AUTO)editor.remove("bt.use.$id") else editor.putString("bt.use.$id",use.name)
        editor.apply()
        requested=use
        val profile=BluetoothProfiles.resolve(device.substringAfter(" · ",""),radio,use)
        val previous=route
        route=previous.copy(bluetooth=profile,cabinet=profile.cabinet,
            correction=previous.correction?.takeIf{profile.allowMatch})
        return true
    }
    @Volatile var device=""
    @Volatile var key=""
    @Volatile var output="等待播放"
    @Volatile var speed=1f
    @Volatile var bound=false
    @Volatile var songKey=""
    @Volatile var songBound=false
    private fun storageKey()=when{
        songBound && songKey.isNotEmpty()->songKey
        bound && key.isNotEmpty()->key
        else->"eq"
    }
    fun follow(prefs:SharedPreferences,id:String?){
        val next=id?.substringBefore('/')?.let{"song.eq.$it"}.orEmpty()
        if(next==songKey)return
        songKey=next
        if(songBound || (next.isNotEmpty() && prefs.contains(next)))refresh(prefs)
    }
    val revision=mutableIntStateOf(0)
    @Volatile var routeChanged:(()->Unit)?=null
    private val listener=android.media.AudioRouting.OnRoutingChangedListener{source->
        if(track.get()===source)routeChanged?.invoke()
    }
    fun attach(t:AudioTrack){
        if(t.state!=AudioTrack.STATE_INITIALIZED)return
        val previous=track.get()
        if(previous!==t){
            runCatching{previous?.removeOnRoutingChangedListener(listener)}
            track=WeakReference(t)
            runCatching{t.addOnRoutingChangedListener(listener,android.os.Handler(android.os.Looper.getMainLooper()))}
        }
        val type=when(t.audioFormat){
            android.media.AudioFormat.ENCODING_PCM_FLOAT->"Float32"
            android.media.AudioFormat.ENCODING_PCM_16BIT->"16 bit"
            else->"编码 "+t.audioFormat
        }
        output="${t.sampleRate} Hz · ${t.channelCount} 声道 · $type"
    }
    fun load(prefs:SharedPreferences){
        clear()
        // A previous manual sound, explicit bypass or device binding is never overwritten.
        if(!prefs.contains("eq") && !prefs.contains("graphic")){

            prefs.edit().putString("eq",defaultSound.encode())
                .putString("graphic",defaultSound.encode())
                .putString("graphic.name",musicStyles.first().title).apply()
        }
        Studio.enabled=prefs.getBoolean("pro",true)
        refresh(prefs)
    }
    fun clear(){
        requested=BluetoothUse.AUTO
        route=ListeningRoute()
        runCatching{track.get()?.removeOnRoutingChangedListener(listener)}
        track.clear()
        songKey="";songBound=false
        device="";key="";output="等待播放";bound=false
    }
    // Android may hide the transport address. Bind to output type and visible model only.
    fun poll(prefs:SharedPreferences,manager:AudioManager):Boolean{
        val dev=runCatching{track.get()?.takeIf{it.state==AudioTrack.STATE_INITIALIZED}?.routedDevice}.getOrNull()?:return false
        val kind=when(dev.type){
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE->OutputKind.SPEAKER
            AudioDeviceInfo.TYPE_WIRED_HEADSET,AudioDeviceInfo.TYPE_WIRED_HEADPHONES->OutputKind.HEADPHONES
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,AudioDeviceInfo.TYPE_BLE_HEADSET,AudioDeviceInfo.TYPE_BLE_BROADCAST,AudioDeviceInfo.TYPE_BLE_SPEAKER->OutputKind.BLUETOOTH
            AudioDeviceInfo.TYPE_USB_DEVICE,AudioDeviceInfo.TYPE_USB_HEADSET,AudioDeviceInfo.TYPE_USB_ACCESSORY->OutputKind.USB
            else->OutputKind.UNKNOWN
        }
        val type=when(kind){
            OutputKind.SPEAKER->"扬声器"
            OutputKind.HEADPHONES->"有线"
            OutputKind.BLUETOOTH->"蓝牙"
            OutputKind.USB->"USB"
            else->"输出"
        }
        val model=dev.productName.toString().trim().take(100)
        val id="route.eq.${dev.type}.$model"
        val level=if(Studio.enabled && Studio.eq.style.isNotEmpty())runCatching{
            val stream=AudioManager.STREAM_MUSIC
            val fraction=manager.getStreamVolume(stream).toFloat()/manager.getStreamMaxVolume(stream).coerceAtLeast(1)
            listeningLevel(fraction,if(key==id)route.level else Level.NORMAL)
        }.getOrDefault(Level.NORMAL) else Level.NORMAL
        if(key==id){
            if(level!=route.level)route=route.copy(level=level)
            return false
        }
        radio=if(android.os.Build.VERSION.SDK_INT<31)Radio.CLASSIC else when(dev.type){
            AudioDeviceInfo.TYPE_BLE_HEADSET->Radio.LE_HEADSET
            AudioDeviceInfo.TYPE_BLE_SPEAKER->Radio.LE_SPEAKER
            AudioDeviceInfo.TYPE_BLE_BROADCAST->Radio.BROADCAST
            else->Radio.CLASSIC
        }
        // Keep the previous device preference when a known model switches
        // between LE and classic. Never copy settings across ambiguous names.
        if(kind==OutputKind.BLUETOOTH && radio!=Radio.BROADCAST && model.length>=5 &&
            android.os.Build.VERSION.SDK_INT>=31 && !prefs.contains(id) && !prefs.contains("bt.use.$id")){
            val detected=BluetoothProfiles.detect(model,Radio.CLASSIC)
            val alt=when(detected){
                BluetoothUse.HEADSET->AudioDeviceInfo.TYPE_BLE_HEADSET
                BluetoothUse.SPEAKER->AudioDeviceInfo.TYPE_BLE_SPEAKER
                else->null
            }
            if(alt!=null && (dev.type==alt || radio==Radio.CLASSIC)){
                val previous=if(radio==Radio.CLASSIC)alt else AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                val other="route.eq.$previous.$model"
                val once="bt.paired.$id"
                if(!prefs.contains(once) && (prefs.contains(other) || prefs.contains("bt.use.$other"))){
                    val edit=prefs.edit().putBoolean(once,true)
                    prefs.getString(other,null)?.let{edit.putString(id,it)}
                    prefs.getString("bt.use.$other",null)?.let{edit.putString("bt.use.$id",it)}
                    edit.apply()
                }
            }
        }
        requested=BluetoothProfiles.choice(prefs.getString("bt.use.$id",null))
        val profile=if(kind==OutputKind.BLUETOOTH)BluetoothProfiles.resolve(model,radio,requested) else null
        route=ListeningRoute(kind,level,cabinet=profile?.cabinet?:Cabinet.NONE,bluetooth=profile)
        key=id
        device="$type · $model"
        return refresh(prefs)
    }
    fun acceptCorrection(id:String,eq:HeadphoneEq?){
        if(key==id && route.headphoneCandidate)route=route.copy(correction=eq)
    }
    fun refresh(prefs:SharedPreferences):Boolean{
        bound=key.isNotEmpty() && prefs.contains(key)
        songBound=songKey.isNotEmpty() && prefs.contains(songKey)
        val eq=Eq.decode(prefs.getString(storageKey(),"").orEmpty())
        val changed=Studio.eq!=eq
        if(changed)Studio.eq=eq
        revision.intValue++
        return changed
    }
    fun store(prefs:SharedPreferences,eq:Eq){
        prefs.edit().putString(storageKey(),eq.encode()).apply()
    }
    fun summary(interactive:Boolean=false):String=listOfNotNull(
        "解码  "+Monitor.format,
        "AudioTrack  "+output,
        device.takeIf{it.isNotBlank()}?.let{
            val bt=route.bluetooth
            val label=if(bt==null)it else {
                val use=if(route.correction!=null)BluetoothUse.HEADSET else bt.use
                use.title+" · "+it.substringAfter(" · ")+(if(interactive)"  ›" else "")
            }
            label+if(bound)" · 已绑定" else ""
        },
        if(songBound)"使用本曲调音" else null,
        if(Studio.active && !bound && !songBound && Studio.eq.musicStyle!=null)
            route.correction?.let{"耳机校正 · "+it.model} else null,
        if(Studio.active)Studio.eq.musicStyle?.let{
            it.title+(if(Studio.eq.stockStyle==null)" · 微调" else "")+when{
                it.id=="instrument"->" · 保留动态"
                route.vehicle->" · 车载低频控制"
                route.externalSpeaker && route.level==Level.SOFT->" · 音箱低音量补偿"
                route.externalSpeaker->" · 音箱动态低频保护"
                route.kind==OutputKind.UNKNOWN->""
                route.kind==OutputKind.SPEAKER->if(route.level==Level.LOUD)" · 外放低频保护" else " · 外放适配"
                route.level==Level.LOUD->" · 高音量柔化"
                route.level==Level.SOFT->" · 低音量补偿"
                else->" · 标准音量"
            }
        } else null,
        OutputPolicy.note.takeIf{it.isNotBlank()},
        if(OutputPolicy.recovery)"本次播放已回退兼容模式" else null,
        if(Studio.active && Studio.eq.replay!=0)when{
            Studio.measured!=null && Studio.eq.replay==1->"整曲响度  %.1f LUFS · %+.1f dB".format(Studio.measured?.lufs?:0.0,Studio.replayDb)
            Studio.fallback && Studio.eq.replay==1 && Studio.eq.style!="instrument" ->
                "动态响度  %.1f dB".format(OutputPolicy.autoDb)
            else->"ReplayGain  %+.1f dB".format(Studio.replayDb)
        } else null,
        if(interactive || OutputPolicy.underruns>0){
            val count=if(Studio.overlap)" · 交叉淡化 ${OutputPolicy.blends} 次" else ""
            "缓冲欠载  ${OutputPolicy.underruns} 次$count"
        }else null,
        if(Studio.active && Studio.eq.limit && OutputPolicy.limiter>.001f &&
            System.nanoTime()-OutputPolicy.measuredAt<1_200_000_000L)
            "峰值限幅  %.1f dB".format(20*kotlin.math.log10((1-OutputPolicy.limiter).coerceAtLeast(.00001f))) else null,
        if(route.kind==OutputKind.BLUETOOTH)"蓝牙编码由系统协商，以上为应用输出" else "系统混音后的实际精度未知"
    ).joinToString("\n")
}
