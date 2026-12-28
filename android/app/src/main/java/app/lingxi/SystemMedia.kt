package app.lingxi

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import androidx.media3.session.*
import com.google.common.collect.ImmutableList

internal const val SHOW_MEDIA="system.media"
internal const val SHOW_LOCK="system.lock"

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class SystemMedia(private val service:android.content.Context,private val prefs:SharedPreferences):MediaNotification.Provider {
    private val standard=DefaultMediaNotificationProvider(service).apply{setSmallIcon(R.drawable.tide_mark_dark)}
    private val quiet="playback_minimal"
    private val launch=PendingIntent.getActivity(service,0,Intent(service,MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    init {
        val channel=NotificationChannel(quiet,"后台播放",NotificationManager.IMPORTANCE_LOW).apply{
            setShowBadge(false);setSound(null,null);enableVibration(false)
            lockscreenVisibility=Notification.VISIBILITY_SECRET
        }
        service.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }
    override fun handleCustomCommand(session:MediaSession,action:String,extras:Bundle)=
        standard.handleCustomCommand(session,action,extras)

    override fun createNotification(session:MediaSession,layout:ImmutableList<CommandButton>,
        factory:MediaNotification.ActionFactory,callback:MediaNotification.Provider.Callback):MediaNotification{
        if(!prefs.getBoolean(SHOW_MEDIA,false)){
            // Keep the required foreground-service notice, without song details or artwork.
            val minimal=Notification.Builder(service,quiet).setSmallIcon(R.drawable.tide_mark_dark)
                .setContentTitle("聆汐").setContentText("后台播放服务").setContentIntent(launch)
                .setShowWhen(false).setOnlyAlertOnce(true).setOngoing(session.player.playWhenReady)
                .setVisibility(Notification.VISIBILITY_SECRET).build()
            return MediaNotification(DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID,minimal)
        }
        fun visible(n:MediaNotification)=n.apply{
            notification.visibility=if(prefs.getBoolean(SHOW_LOCK,false))Notification.VISIBILITY_PUBLIC else Notification.VISIBILITY_SECRET
        }
        return visible(standard.createNotification(session,layout,factory){n->
            if(prefs.getBoolean(SHOW_MEDIA,false))callback.onNotificationChanged(visible(n))
        })
    }
}
