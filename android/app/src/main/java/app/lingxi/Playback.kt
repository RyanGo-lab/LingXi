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
 internal var blendLevel:((Float)->Unit)?=null
 internal val moving get()=fade?.isActive==true
 fun level(player:Player,value:Float){
    val volume=value.coerceIn(0f,1f)
    blendLevel?.invoke(volume)?:run{player.volume=volume}
 }
 fun move(player:Player,action:()->Unit){
    val old=fade
    fade=CoroutineScope(Dispatchers.Main.immediate).launch{
        old?.cancelAndJoin()
        try{
            if(player.isPlaying){
                val from=if(blendLevel!=null)userVolume else min(userVolume,player.volume)
                for(i in 4 downTo 0){level(player,i/5f*from);delay(9)}
            }
            action()
        }finally{level(player,userVolume)}
    }
 }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class Playback:MediaSessionService(),Player.Listener{
 internal companion object { val ready=kotlinx.coroutines.flow.MutableStateFlow(false) }
 private val visibilityEvents=object:android.content.BroadcastReceiver(){
    override fun onReceive(context:android.content.Context,intent:Intent){
        if(app.prefs.getBoolean(SHOW_MEDIA,false) && !app.prefs.getBoolean(SHOW_LOCK,false))refreshCard()
    }
 }
 private fun shareDetails()=app.prefs.getBoolean(SHOW_MEDIA,false) &&
    (app.prefs.getBoolean(SHOW_LOCK,false) ||
        (getSystemService(android.os.PowerManager::class.java).isInteractive &&
         !getSystemService(android.app.KeyguardManager::class.java).isDeviceLocked))
 private fun refreshCard(){
    if(!ready.value || player.currentMediaItem==null)return
    artwork.follow(player.currentMediaItem?.mediaId)
    onUpdateNotification(session,player.playWhenReady&&player.playbackState in listOf(Player.STATE_READY,Player.STATE_BUFFERING))
 }
 private val systemPrefs=android.content.SharedPreferences.OnSharedPreferenceChangeListener{_,key->
    when(key){
        SHOW_MEDIA,SHOW_LOCK->refreshCard()
        "appearance","pet","pet.dolphin","pet.playful"->Tide.update(app)
    }
 }
 private lateinit var session:MediaSession
 private lateinit var artwork:SessionArtwork
 private var deck=PlaybackDeck()
 private var upcoming:ExoPlayer?=null
 private var priming:PlaybackDeck?=null
 private var outgoing:ExoPlayer?=null
 private var overlapStart=0L
 private var window=0L
 private var mixingId:String?=null
 private var attempted:String?=null
 private var generation=0
 private var baseGeneration=0
 private var preloadRoute=""
 private var mixVolume=0f
 private lateinit var player:ExoPlayer
 private val app get()=application as Lingxi
 private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
 private var listened=0L
 private var counted=false
 private var lastTime=0L
 private var fading=false
 private var restored=false
 private var replayJob:Job?=null
 private var replayMode=0
 private val checkedTags=android.util.LruCache<String,Boolean>(512)
 override fun onCreate(){
    super.onCreate()
    OutputPolicy.mode=Precision.entries.getOrElse(app.prefs.getInt("pcm.mode",0)){Precision.AUTO}
    OutputPolicy.recovery=false
    AudioPath.load(app.prefs)
    Studio.overlap=app.prefs.getBoolean("pcm.blend",false)
    OutputPolicy.underruns=0;OutputPolicy.blends=0
    AudioPath.speed=app.prefs.getFloat("pcm.speed",1f).coerceIn(.5f,2f)
    OutputPolicy.normalSpeed=AudioPath.speed==1f
    player=localPlayer(this,deck)
    player.setPlaybackSpeed(AudioPath.speed)
    Transport.userVolume=app.prefs.getFloat("volume",1f);player.volume=Transport.userVolume
    artwork=SessionArtwork(player,app.db,scope,::shareDetails)
    player.addListener(this)
    setMediaNotificationProvider(SystemMedia(this,app.prefs))
    app.prefs.registerOnSharedPreferenceChangeListener(systemPrefs)
    androidx.core.content.ContextCompat.registerReceiver(this,visibilityEvents,android.content.IntentFilter().apply{
        addAction(Intent.ACTION_SCREEN_OFF);addAction(Intent.ACTION_SCREEN_ON);addAction(Intent.ACTION_USER_PRESENT)
    },androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
    session=MediaSession.Builder(this,player)
        .setSessionActivity(PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        .build()
    scope.launch{
        val prefs=app.prefs
        val aliases=app.fileIndex.await()
        // Only restore the rows actually referenced. Keep long embedded lyrics
        // off the main thread and below SQLite's cursor and bind limits.
        val (songs,cursor)=withContext(Dispatchers.IO){
            val q=try{JSONArray(prefs.getString("queue","[]"))}catch(e:org.json.JSONException){
                withContext(Dispatchers.Main){Transport.error.value="上次播放队列无法读取，曲库已保留"}
                JSONArray()
            }
            val ids=List(q.length()){q.optString(it).substringBefore('/')}
            val mapped=remapIds(ids,aliases)
            val byId=HashMap<String,QueueEntry>()
            for(batch in mapped.map{it.second}.distinct().chunked(400)){
                ensureActive()
                app.db.queueRows(batch).associateByTo(byId){it.id}
            }
            val kept=mapped.filter{it.second in byId}
            val oldIndex=prefs.getInt("index",0)
            val oldId=ids.getOrNull(oldIndex)?.let{aliases[it]?:it}
            val cursor=kept.indexOfFirst{it.first==oldIndex}.takeIf{it>=0}?:kept.indexOfFirst{it.second==oldId}
            kept.map{(i,id)->
                val raw=q.getString(i)
                byId.getValue(id).item(if('/' in raw)raw.substringAfter('/') else java.util.UUID.randomUUID().toString())
            } to cursor
        }
        if(player.mediaItemCount==0 && songs.isNotEmpty()){
            player.repeatMode=prefs.getInt("repeat",0).coerceIn(0,2)
            player.shuffleModeEnabled=prefs.getBoolean("shuffle",false)
            player.setMediaItems(songs,cursor.coerceIn(songs.indices),if(cursor>=0)prefs.getLong("position",0).coerceAtLeast(0) else 0)
            player.prepare()
        }
        restored=true;save(true);ready.value=true;Tide.playback(app,player)
        val audio=getSystemService(android.media.AudioManager::class.java)
        AudioPath.routeChanged={
            if(AudioPath.poll(prefs,audio))updateReplay(player.currentMediaItem?.mediaId)
        }
        val index by lazy {HeadphoneEq.Companion.Index(resources.openRawResource(R.raw.headphone_eq))}
        val matches=android.util.LruCache<String,HeadphoneEq>(12)
        val unmatched=android.util.LruCache<String,Boolean>(32)
        var checkedDevice=""
        var checkedCandidate=false
        var lookup:Job?=null
        var nextPoll=0L
        var nextSave=0L
        var nextService=0L
        while(isActive){
            // A single clock for housekeeping and fades. High frequency work
            // is limited to the overlap window and never wakes an idle player.
            delay(when{
                outgoing!=null->16L
                upcoming!=null->45L
                !player.isPlaying && !fading && Transport.sleepUntil==0L->850L
                Studio.overlap && player.isPlaying && player.duration-player.currentPosition<6000L->180L
                fading || Transport.stopAfter || Transport.sleepUntil>0L->200L
                else->500L
            })
            if(Studio.overlap || upcoming!=null || outgoing!=null)blendTick()
            val now=SystemClock.elapsedRealtime()
            if(now<nextService && outgoing!=null)continue
            nextService=now+170
            if(player.isPlaying){
                if((now>=nextPoll || AudioPath.key.isEmpty()) && AudioPath.poll(prefs,audio))updateReplay(player.currentMediaItem?.mediaId)
                if(now>=nextPoll)nextPoll=now+950
                if(replayMode!=Studio.eq.replay)updateReplay(player.currentMediaItem?.mediaId)
                val deviceKey=AudioPath.key
                val candidate=AudioPath.route.headphoneCandidate
                if(deviceKey!=checkedDevice || candidate!=checkedCandidate){
                    checkedCandidate=candidate
                    checkedDevice=deviceKey
                    lookup?.cancel()
                    if(candidate){
                        val model=AudioPath.device.substringAfter(" · ","")
                        lookup=launch{
                            val eq=matches.get(model)?:if(unmatched.get(model)!=null)null else withContext(Dispatchers.IO){
                                runCatching{index.find(model){resources.openRawResource(R.raw.headphone_eq)}}.getOrNull()
                            }
                            if(eq==null)unmatched.put(model,true) else matches.put(model,eq)
                            AudioPath.acceptCorrection(deviceKey,eq)
                        }
                    }
                }
                if(!counted && lastTime!=0L)listened+=min(now-lastTime,700L)
                val threshold=if(player.duration>0)min(30000L,player.duration/2) else 30000L
                val id=player.currentMediaItem?.mediaId?.substringBefore('/')
                if(!counted && id!=null && listened>=threshold){
                    counted=true
                    app.scope.launch{app.db.heard(id,System.currentTimeMillis())}
                }
                if(now>=nextSave){save(false);nextSave=now+6000}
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
 private fun discardNext(){
    val next=upcoming
    upcoming=null;priming=null
    next?.release()
 }
 private fun endBlend(){
    val tail=outgoing?:return
    Transport.blendLevel=null
    outgoing=null;mixingId=null
    tail.volume=0f
    tail.release()
    player.volume=mixVolume
 }
 private fun blendTick(){
    val now=SystemClock.elapsedRealtime()
    val sleep=if(Transport.sleepUntil==0L)Long.MAX_VALUE else Transport.sleepUntil-now
    val tail=outgoing
    val allowed=Studio.overlap && Studio.enabled && !Transport.stopAfter && sleep>11000L &&
        !OutputPolicy.recovery && player.isPlaying && player.playbackParameters.speed==1f &&
        !player.shuffleModeEnabled && player.repeatMode!=Player.REPEAT_MODE_ONE
    if(tail!=null){
        val elapsed=now-overlapStart
        if(!allowed || elapsed>=window || !tail.isPlaying || player.currentMediaItem?.mediaId!=mixingId){
            endBlend()
        }else{
            val t=FadeWindow.incoming(elapsed,window)
            tail.volume=mixVolume*(1f-t)
            player.volume=mixVolume*t
        }
        return
    }
    if(Transport.moving)return
    if(!allowed || fading){
        if(upcoming!=null){discardNext();attempted=null}
        return
    }
    val left=player.duration-player.currentPosition
    val nextIndex=player.nextMediaItemIndex
    if(nextIndex !in 0 until player.mediaItemCount || nextIndex==player.currentMediaItemIndex ||
        !FadeWindow.permitted(player.duration,left,sleep)){
        if(upcoming!=null)discardNext()
        return
    }
    val item=player.getMediaItemAt(nextIndex)
    val id=item.mediaId
    if(upcoming!=null && (generation!=baseGeneration || attempted!=id || preloadRoute!=AudioPath.key)){
        discardNext();attempted=null
    }
    if(upcoming==null){
        if(attempted==id || left<1350 || player.mediaItemCount>2000)return
        attempted=id
        // Keep the original ExoPlayer and queue alive until the other decoder is ready.
        // Strip the previous track's cached artwork from the copied queue.
        try{
            val pending=PlaybackDeck(false)
            priming=pending
            preloadRoute=AudioPath.key
            val song="song.eq."+id.substringBefore('/')
            val storage=when{
                app.prefs.contains(song)->song
                AudioPath.bound->preloadRoute
                else->"eq"
            }
            val config=Eq.decode(app.prefs.getString(storage,"").orEmpty())
            pending.previewEq=config
            pending.previewBound=storage!="eq"
            if(config.replay!=0)scope.launch{
                val row=app.db.find(id.substringBefore('/'))?:return@launch
                val analysis=measuredGain(row,config.replay)
                if(priming===pending)pending.previewGain=analysis?.db?:replayFor(config.replay,
                    row.trackGain?.toDouble(),row.albumGain?.toDouble(),row.peak?.toDouble())
            }
            baseGeneration=generation
            val next=localPlayer(this,pending)
            upcoming=next
            next.volume=0f
            next.repeatMode=player.repeatMode
            val items=List(player.mediaItemCount){i->
                val row=player.getMediaItemAt(i)
                if(row.mediaMetadata.artworkData==null)row else
                    row.buildUpon().setMediaMetadata(row.mediaMetadata.buildUpon().setArtworkData(null,null).build()).build()
            }
            next.setMediaItems(items,nextIndex,0L)
            next.prepare()
        }catch(_:RuntimeException){discardNext()}
        return
    }
    val next=upcoming?:return
    val pending=priming?:return
    if(next.playerError!=null || (next.duration>0 && next.duration<8000)){
        discardNext();return
    }
    if(left>FadeWindow.span || next.playbackState!=Player.STATE_READY || next.duration<8000 ||
        next.currentMediaItem?.mediaId!=id || next.bufferedPosition<left)return
    val old=player
    mixVolume=old.volume
    // Both players run on the service looper. Only the incoming one owns focus.
    old.removeListener(this)
    old.pauseAtEndOfMediaItems=true
    old.setAudioAttributes(AudioAttributes.DEFAULT,false)
    next.repeatMode=old.repeatMode
    next.setAudioAttributes(AudioAttributes.DEFAULT,true)
    next.play()
    if(!next.isPlaying){
        discardNext()
        old.pauseAtEndOfMediaItems=false
        old.setAudioAttributes(AudioAttributes.DEFAULT,true)
        old.addListener(this)
        return
    }
    deck.retire()
    artwork.cancel()
    deck=pending;player=next;deck.activate()
    upcoming=null;priming=null
    outgoing=old;mixingId=id
    Transport.blendLevel={volume->
        mixVolume=volume
        val t=FadeWindow.incoming(SystemClock.elapsedRealtime()-overlapStart,window)
        old.volume=volume*(1f-t)
        player.volume=volume*t
    }
    window=(left-100).coerceIn(350L,FadeWindow.span)
    overlapStart=SystemClock.elapsedRealtime()
    artwork=SessionArtwork(player,app.db,scope,::shareDetails)
    player.addListener(this)
    session.setPlayer(player)
    onMediaItemTransition(item,Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
    OutputPolicy.blends++
    save(true)
 }
 private fun resetSleep(){
    Transport.stopAfter=false;Transport.sleepUntil=0
    if(fading)player.volume=Transport.userVolume
    fading=false
 }
 override fun onGetSession(controllerInfo:MediaSession.ControllerInfo):MediaSession? =
    if(controllerInfo.uid==android.os.Process.myUid() || controllerInfo.isTrusted)session else null
 override fun onPlayerError(error:PlaybackException){
    if(!OutputPolicy.recovery && (error.errorCode in 4001..4005 || error.errorCode in 5001..5004 ||
        generateSequence<Throwable>(error){it.cause}.any{it is FrameFailure})){
        OutputPolicy.recovery=true
        val pos=player.currentPosition.coerceAtLeast(0)
        val id=player.currentMediaItem?.mediaId
        val play=player.playWhenReady
        scope.launch{
            yield()
            if(id!=null && player.currentMediaItem?.mediaId==id){
                player.stop();player.seekTo(pos);player.prepare();player.playWhenReady=play
            }
        }
        return
    }
    Transport.error.value="播放失败 · "+error.errorCodeName+"，请检查访问权限和音频格式"
 }
 override fun onMediaItemTransition(mediaItem:MediaItem?,reason:Int){
    if(Transport.stopAfter && reason in listOf(Player.MEDIA_ITEM_TRANSITION_REASON_AUTO,Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)){
        player.pause();resetSleep()
    }
    artwork.follow(mediaItem?.mediaId)
    Studio.replayDb=0.0;Studio.fallback=false;Studio.songEpoch++
    attempted=null
    AudioPath.follow(app.prefs,mediaItem?.mediaId)
    updateReplay(mediaItem?.mediaId)
    Monitor.clear();counted=false;listened=0;lastTime=0
    Transport.error.value=""
 }
 private suspend fun measuredGain(t:Track?,mode:Int):Measured?=
    if(t==null || mode!=1 || t.trackGain!=null)null else withContext(Dispatchers.IO){app.levels.read(t.levelSource())}

 private fun updateReplay(id:String?){
    replayJob?.cancel()
    val mode=Studio.eq.replay
    replayMode=mode;Studio.fallback=false;Studio.measured=null
    if(id==null || mode==0){
        Studio.replayDb=0.0
        return
    }
    fun current()=player.currentMediaItem?.mediaId==id && Studio.eq.replay==mode
    replayJob=scope.launch{
        val t=app.db.find(id.substringBefore('/'))
        if(!current())return@launch
        val analysis=measuredGain(t,mode)
        if(!current())return@launch
        Studio.measured=analysis
        Studio.fallback=mode==1 && t?.trackGain==null && analysis==null
        Studio.replayDb=analysis?.db?:replayFor(mode,t?.trackGain?.toDouble(),t?.albumGain?.toDouble(),t?.peak?.toDouble())
        if(t==null || !Studio.enabled || !needsReplayRead(t.file,mode,t.trackGain,t.albumGain))return@launch
        // Old scans could miss ID3, Opus and MP4 gain tags. Only inspect the selected
        // track, off the playback thread. Leave user edits and the source file intact.
        val stamp=t.id+"|"+t.location+"|"+t.size+"|"+t.changed
        if(checkedTags.get(stamp)!=null)return@launch
        val levels=withContext(Dispatchers.IO){
            try{
                contentResolver.openInputStream(t.uri())?.use{
                    val parsed=Embedded().read(it)
                    if(parsed.incomplete)null else replayLevels(parsed.tags)
                }
            }catch(e:CancellationException){throw e}
            catch(e:Exception){null}
        }?:return@launch
        if(!current())return@launch
        if(levels.track!=null || levels.album!=null){
            if(app.db.gainOnly(t.id,t.location,t.changed,t.size,levels.track,levels.album,levels.peak)==0)return@launch
            if(current() && levels.track!=null){Studio.fallback=false;Studio.measured=null}
            if(current())Studio.replayDb=Studio.measured?.db?:replayFor(mode,(levels.track?:t.trackGain)?.toDouble(),
                (levels.album?:t.albumGain)?.toDouble(),(levels.peak?:t.peak)?.toDouble())
        }
        checkedTags.put(stamp,true)
    }
 }
 override fun onPositionDiscontinuity(oldPosition:Player.PositionInfo,newPosition:Player.PositionInfo,reason:Int){
    if(reason==Player.DISCONTINUITY_REASON_SEEK){
        Monitor.clear()
        endBlend()
        if(player.duration-player.currentPosition>5000L)attempted=null
    }
 }
 override fun onEvents(player:Player,events:Player.Events){
    if(events.contains(Player.EVENT_TIMELINE_CHANGED) && playlistDirty)generation++
    if(outgoing!=null && (!player.isPlaying || player.currentMediaItem?.mediaId!=mixingId))endBlend()
    if(restored && events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION,Player.EVENT_IS_PLAYING_CHANGED,Player.EVENT_MEDIA_METADATA_CHANGED)){
        Tide.playback(app,player,events.contains(Player.EVENT_MEDIA_METADATA_CHANGED))
    }
    if(events.size()==1 && events.contains(Player.EVENT_VOLUME_CHANGED))return
    if(events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED) && player.playbackState==Player.STATE_ENDED)resetSleep()
    if((events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED) || events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION) ||
        events.contains(Player.EVENT_TIMELINE_CHANGED)) && player.playbackState==Player.STATE_READY && player.duration>0L){
        val id=player.currentMediaItem?.mediaId?.substringBefore('/')
        val dur=player.duration
        if(id!=null)app.scope.launch{app.db.fixDuration(id,dur)}
    }
    save(events.contains(Player.EVENT_TIMELINE_CHANGED))
 }
 private var playlistDirty=true
 override fun onTimelineChanged(timeline:Timeline,reason:Int){
    // Loading a duration/cover does not change the ordered IDs.
    if(reason==Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED)playlistDirty=true
 }
 private fun save(queue:Boolean){
    if(!restored)return
    val edit=app.prefs.edit().putLong("position",player.currentPosition.coerceAtLeast(0))
        .putInt("index",player.currentMediaItemIndex).putBoolean("shuffle",player.shuffleModeEnabled).putInt("repeat",player.repeatMode)
    if(queue && playlistDirty){
        playlistDirty=false
        val a=JSONArray()
        repeat(player.mediaItemCount){a.put(player.getMediaItemAt(it).mediaId)}
        edit.putString("queue",a.toString())
    }
    edit.apply()
 }
 override fun onDestroy(){
    ready.value=false
    unregisterReceiver(visibilityEvents)
    app.prefs.unregisterOnSharedPreferenceChangeListener(systemPrefs)
    Tide.playback(app,null)
    AudioPath.routeChanged=null
    save(true);scope.cancel();discardNext();endBlend();session.release();player.release();super.onDestroy()
 }
}