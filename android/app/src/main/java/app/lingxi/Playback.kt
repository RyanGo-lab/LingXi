package app.lingxi

import android.app.PendingIntent
import android.content.Intent
import android.os.SystemClock
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.*
import kotlinx.coroutines.*
import org.json.JSONArray
import kotlin.math.*

object Transport {
 var userVolume=1f
 var sleepUntil=0L
 var stopAfter=false
 var error=androidx.compose.runtime.mutableStateOf("")
 private var fade:Job?=null
 fun move(player:Player,action:()->Unit){
    val old=fade
    fade=CoroutineScope(Dispatchers.Main.immediate).launch{
        old?.cancelAndJoin()
        try{
            if(player.isPlaying){
                for(i in 4 downTo 0){player.volume=i/5f*userVolume;delay(9)}
            }
            action()
        }finally{player.volume=userVolume}
    }
 }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class Playback:MediaSessionService(),Player.Listener{
 private lateinit var session:MediaSession
 private lateinit var artwork:SessionArtwork
 private lateinit var player:ExoPlayer
 private val app get()=application as Lingxi
 private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
 private var listened=0L
 private var counted=false
 private var lastTime=0L
 private var fading=false
 private var restored=false
 override fun onCreate(){
    super.onCreate()
    Studio.eq=Eq.decode(app.prefs.getString("eq","").orEmpty())
    Studio.enabled=app.prefs.getBoolean("pro",false)
    player=ExoPlayer.Builder(this,SoundFactory(this))
        .setAudioAttributes(AudioAttributes.DEFAULT,true)
        .setHandleAudioBecomingNoisy(true).build()
    Transport.userVolume=app.prefs.getFloat("volume",1f);player.volume=Transport.userVolume
    artwork=SessionArtwork(player,app.db,scope)
    player.addListener(this)
    session=MediaSession.Builder(this,player)
        .setSessionActivity(PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        .build()
    scope.launch{
        val prefs=app.prefs
        val q=JSONArray(prefs.getString("queue","[]"))
        val aliases=app.fileIndex.await()
        val byId=if(q.length()>0)app.db.snapshot().associateBy{it.id} else emptyMap()
        val ids=List(q.length()){q.optString(it).substringBefore('/')}
        val kept=remapIds(ids,aliases).filter{it.second in byId}
        val songs=kept.map{(i,id)->byId.getValue(id).item(q.getString(i).substringAfter('/',java.util.UUID.randomUUID().toString()))}
        val oldIndex=prefs.getInt("index",0)
        val oldId=ids.getOrNull(oldIndex)?.let{aliases[it]?:it}
        val cursor=kept.indexOfFirst{it.first==oldIndex}.takeIf{it>=0}?:kept.indexOfFirst{it.second==oldId}
        if(player.mediaItemCount==0 && songs.isNotEmpty()){
            player.repeatMode=prefs.getInt("repeat",0)
            player.shuffleModeEnabled=prefs.getBoolean("shuffle",false)
            player.setMediaItems(songs,cursor.coerceIn(songs.indices),if(cursor>=0)prefs.getLong("position",0) else 0)
            player.prepare()
        }
        restored=true;save(true)
        var ticks=0
        while(isActive){
            delay(250)
            val now=SystemClock.elapsedRealtime()
            if(player.isPlaying){
                if(!counted && lastTime!=0L)listened+=min(now-lastTime,400L)
                val threshold=if(player.duration>0)min(30000L,player.duration/2) else 30000L
                val id=player.currentMediaItem?.mediaId?.substringBefore('/')
                if(!counted && id!=null && listened>=threshold){
                    counted=true
                    app.scope.launch{app.db.heard(id,System.currentTimeMillis())}
                }
                if(++ticks%16==0)save(false)
            }
            lastTime=if(player.isPlaying)now else 0L
            val remain=when{
                Transport.sleepUntil>0L->Transport.sleepUntil-now
                Transport.stopAfter && player.duration>0->player.duration-player.currentPosition
                else->Long.MAX_VALUE
            }
            if(remain<=0){
                player.pause();resetSleep()
            }else if(remain<10000 && player.isPlaying){
                player.volume=remain/10000f*Transport.userVolume;fading=true
            }else if(fading){player.volume=Transport.userVolume;fading=false}
        }
    }
 }
 private fun resetSleep(){
    Transport.stopAfter=false;Transport.sleepUntil=0
    if(fading)player.volume=Transport.userVolume
    fading=false
 }
 override fun onGetSession(controllerInfo:MediaSession.ControllerInfo):MediaSession? =
    if(controllerInfo.uid==android.os.Process.myUid() || controllerInfo.isTrusted)session else null
 override fun onPlayerError(error:PlaybackException){
    Transport.error.value="播放失败 · "+error.errorCodeName+"，请检查访问权限和音频格式"
 }
 override fun onMediaItemTransition(mediaItem:MediaItem?,reason:Int){
    if(Transport.stopAfter && reason in listOf(Player.MEDIA_ITEM_TRANSITION_REASON_AUTO,Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)){
        player.pause();resetSleep()
    }
    artwork.follow(mediaItem?.mediaId)
    Studio.replayDb=0.0
    mediaItem?.mediaId?.let{id->
        scope.launch{
            val t=app.db.find(id.substringBefore('/'))?:return@launch
            if(player.currentMediaItem?.mediaId==id){
                val gain=when(Studio.eq.replay){1->t.trackGain;2->t.albumGain;else->null}
                if(gain!=null)Studio.replayDb=minOf(gain.toDouble(),t.peak?.takeIf{it>0}?.let{-20*log10(it.toDouble())}?:12.0)
            }
        }
    }
    Monitor.clear();counted=false;listened=0;lastTime=0
    Transport.error.value=""
 }
 override fun onPositionDiscontinuity(oldPosition:Player.PositionInfo,newPosition:Player.PositionInfo,reason:Int){
    if(reason==Player.DISCONTINUITY_REASON_SEEK)Monitor.clear()
 }
 override fun onEvents(player:Player,events:Player.Events){
    if(events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED) && player.playbackState==Player.STATE_ENDED)resetSleep()
    if(player.playbackState==Player.STATE_READY && player.duration>0L){
        val id=player.currentMediaItem?.mediaId?.substringBefore('/')
        val dur=player.duration
        if(id!=null)app.scope.launch{app.db.fixDuration(id,dur)}
    }
    save(events.contains(Player.EVENT_TIMELINE_CHANGED))
 }
 private fun save(queue:Boolean){
    if(!restored)return
    val edit=app.prefs.edit().putLong("position",player.currentPosition.coerceAtLeast(0))
        .putInt("index",player.currentMediaItemIndex).putBoolean("shuffle",player.shuffleModeEnabled).putInt("repeat",player.repeatMode)
    if(queue){
        val a=JSONArray()
        repeat(player.mediaItemCount){a.put(player.getMediaItemAt(it).mediaId)}
        edit.putString("queue",a.toString())
    }
    edit.apply()
 }
 override fun onDestroy(){
    save(true);scope.cancel();session.release();player.release();super.onDestroy()
 }
}