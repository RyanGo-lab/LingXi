package app.lingxi

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.os.PowerManager
import android.view.View
import android.widget.RemoteViews
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import java.io.File

data class TideTrack(val title:String,val artist:String,val cover:String,val favorite:Boolean)

internal object Tide {
    const val QUEUE="app.lingxi.SHOW_QUEUE"
    const val OPEN="app.lingxi.SHOW_PLAYBACK"
    private val mutex=Mutex()
    private val revision=java.util.concurrent.atomic.AtomicLong()
    @Volatile private var enabled:Boolean?=null
    private data class State(val id:String?,val playing:Boolean)
    @Volatile private var current:State?=null
    private fun ids(app:Context)=AppWidgetManager.getInstance(app)
        .getAppWidgetIds(ComponentName(app,TideWidget::class.java))
    fun active(value:Boolean){enabled=value}
    fun playback(app:Lingxi,p:Player?,refresh:Boolean=false){
        val next=p?.let{State(it.currentMediaItem?.mediaId?.substringBefore('/'),it.isPlaying)}
        if(current==next&&!refresh)return
        current=next
        update(app)
    }
    fun update(app:Lingxi){
        if(enabled==false)return
        val token=revision.incrementAndGet()
        app.scope.launch{
            delay(65) // Merge track and artwork callbacks from the same transition.
            if(token==revision.get())render(app)
        }
    }
    private fun saved(app:Lingxi):String?=runCatching{
        JSONArray(app.prefs.getString("queue","[]")).optString(app.prefs.getInt("index",0))
            .substringBefore('/').ifBlank{null}
    }.getOrNull()
    suspend fun render(app:Lingxi)=mutex.withLock {
        if(enabled==false)return@withLock
        val targets=ids(app)
        enabled=targets.isNotEmpty()
        if(targets.isEmpty())return@withLock
        val state=current?:State(saved(app),false)
        val track=state.id?.let{app.db.tideTrack(it)}
        val views=views(app,state.id,track,state.playing)
        AppWidgetManager.getInstance(app).updateAppWidget(targets,views)
    }
    private fun cover(stem:String):Bitmap? {
        if(stem.isBlank())return null
        val f=File(stem+"160.jpg")
        if(!f.isFile)return null
        val image=BitmapFactory.decodeFile(f.path)?:return null
        val side=minOf(160,image.width,image.height)
        val out=Bitmap.createBitmap(side,side,Bitmap.Config.ARGB_8888)
        val shader=BitmapShader(image,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP)
        val scale=side.toFloat()/minOf(image.width,image.height)
        shader.setLocalMatrix(Matrix().apply{setScale(scale,scale);postTranslate((side-scale*image.width)/2,(side-scale*image.height)/2)})
        Canvas(out).drawRoundRect(0f,0f,side.toFloat(),side.toFloat(),side*.22f,side*.22f,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).also{it.shader=shader})
        image.recycle()
        return out
    }
    internal fun views(app:Lingxi,id:String?,t:TideTrack?,playing:Boolean):RemoteViews{
        val prefs=app.prefs
        val theme=prefs.getInt("appearance",0).coerceIn(0,2)
        val dark=theme==2
        val animal=when(prefs.getInt("pet",0)){
            1->if(prefs.getBoolean("pet.dolphin",false))R.drawable.tide_pet3 else R.drawable.tide_pet1
            2->R.drawable.tide_pet2
            else->R.drawable.tide_pet0
        }
        val motion=prefs.getBoolean("pet.playful",true)&&android.animation.ValueAnimator.areAnimatorsEnabled()&&
            !app.getSystemService(PowerManager::class.java).isPowerSaveMode
        val liked=t?.favorite==true
        val flags=PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        fun open(action:String)=PendingIntent.getActivity(app,0,Intent(app,MainActivity::class.java)
            .setAction(action).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),flags)
        fun action(name:String)=if(t==null)open(OPEN) else PendingIntent.getBroadcast(app,0,
            Intent(app,TideWidget::class.java).setAction(name).putExtra("track",id),flags)
        return RemoteViews(app.packageName,R.layout.tide_widget).apply{
            setImageViewResource(R.id.tide_sea,intArrayOf(R.drawable.tide_bg0,R.drawable.tide_bg1,R.drawable.tide_bg2)[theme])
            setTextViewText(R.id.tide_title,t?.title?.take(100)?:"聆汐")
            setTextViewText(R.id.tide_artist,t?.artist?.take(100)?.ifBlank{"本地音乐"}?:"轻点选择音乐")
            setTextColor(R.id.tide_title,if(dark)0xffeff9ff.toInt() else 0xff122e51.toInt())
            setTextColor(R.id.tide_artist,if(dark)0xffc7dcee.toInt() else 0xff2b4666.toInt())
            val art=t?.let{cover(it.cover)}
            if(art==null)setImageViewResource(R.id.tide_cover,R.drawable.tide_cover) else setImageViewBitmap(R.id.tide_cover,art)
            for(view in intArrayOf(R.id.tide_rest,R.id.tide_nod,R.id.tide_still))setImageViewResource(view,animal)
            setViewVisibility(R.id.tide_still,if(motion)View.GONE else View.VISIBLE)
            setViewVisibility(R.id.tide_motion,if(motion)View.VISIBLE else View.GONE)
            // Only the host animates the state change. No auto-flip, polling or delayed wakeups.
            if(motion)setDisplayedChild(R.id.tide_motion,if(liked)1 else 0)
            for(view in intArrayOf(R.id.tide_rest,R.id.tide_nod,R.id.tide_still))setInt(view,"setImageAlpha",if(playing)255 else 220)
            setImageViewResource(R.id.tide_fav_icon,if(liked)R.drawable.tide_fav_liked else if(dark)R.drawable.tide_fav_dark else R.drawable.tide_fav_light)
            setImageViewResource(R.id.tide_next_icon,if(dark)R.drawable.tide_next_dark else R.drawable.tide_next_light)
            setImageViewResource(R.id.tide_prev_icon,if(dark)R.drawable.tide_prev_dark else R.drawable.tide_prev_light)
            setImageViewResource(R.id.tide_queue_icon,if(dark)R.drawable.tide_queue_dark else R.drawable.tide_queue_light)
            setImageViewResource(R.id.tide_play_icon,when{
                dark&&playing->R.drawable.tide_pause_dark
                dark->R.drawable.tide_play_dark
                playing->R.drawable.tide_pause_light
                else->R.drawable.tide_play_light
            })
            setContentDescription(R.id.tide_play,if(playing)"暂停" else "播放")
            setContentDescription(R.id.tide_fav,if(liked)"取消收藏" else "收藏")
            setOnClickPendingIntent(R.id.tide_open,open(OPEN))
            setOnClickPendingIntent(R.id.tide_queue,open(QUEUE))
            setOnClickPendingIntent(R.id.tide_fav,action("like"))
            setOnClickPendingIntent(R.id.tide_play,action("toggle"))
            setOnClickPendingIntent(R.id.tide_prev,action("prev"))
            setOnClickPendingIntent(R.id.tide_next,action("next"))
        }
    }
}

class TideWidget:AppWidgetProvider(){
    override fun onDisabled(context:Context){Tide.active(false)}
    override fun onReceive(context:Context,intent:Intent){
        val a=intent.action
        val refresh=a==AppWidgetManager.ACTION_APPWIDGET_UPDATE||a==AppWidgetManager.ACTION_APPWIDGET_OPTIONS_CHANGED
        if(!refresh&&a !in listOf("like","toggle","prev","next"))return super.onReceive(context,intent)
        val app=context.applicationContext as Lingxi
        Tide.active(true)
        val result=goAsync()
        app.scope.launch{
            try{
                withTimeout(8000){
                    if(a=="like")intent.getStringExtra("track")?.let{app.db.like(it)}
                    else if(!refresh)withContext(Dispatchers.Main.immediate){command(app,a)}
                    if(refresh||a=="like")Tide.render(app)
                }
            }catch(e:Exception){android.util.Log.w("TideWidget","Widget update failed",e)}
            finally{result?.finish()}
        }
    }
    private suspend fun command(app:Lingxi,action:String?){
        val future=MediaController.Builder(app,SessionToken(app,ComponentName(app,Playback::class.java))).buildAsync()
        try{
            val controller=suspendCancellableCoroutine<MediaController>{cont->
                future.addListener({if(cont.isActive)cont.resumeWith(runCatching{future.get()})},app.mainExecutor)
            }
            // On a cold start the service restores the saved queue asynchronously.
            Playback.ready.first{it}
            if(controller.mediaItemCount==0)withTimeoutOrNull(1000){while(controller.mediaItemCount==0)delay(30)}
            if(controller.mediaItemCount==0)return
            when(action){
                "toggle"->if(controller.playWhenReady&&controller.playbackState!=Player.STATE_ENDED)controller.pause()
                    else{
                        if(controller.playbackState==Player.STATE_ENDED)controller.seekToDefaultPosition(0)
                        controller.prepare();controller.play()
                    }
                "prev"->if(controller.hasPreviousMediaItem())controller.seekToPreviousMediaItem() else controller.seekTo(0)
                "next"->if(controller.hasNextMediaItem())controller.seekToNextMediaItem()
            }
        }finally{MediaController.releaseFuture(future)}
    }
}
