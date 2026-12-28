package app.lingxi

import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import androidx.media3.exoplayer.ExoPlayer
import androidx.core.app.NotificationCompat
import com.google.common.collect.ImmutableList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Lingxi::class,qualifiers="zh-rCN-w393dp-h852dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TideCheck {
 @Test fun mediaPrivacy(){
    val app=RuntimeEnvironment.getApplication() as Lingxi
    val standard=SystemMedia(app,app.prefs)
    val player=ExoPlayer.Builder(app).build()
    val session=MediaSession.Builder(app,player).build()
    val pi=PendingIntent.getActivity(app,1,Intent(app,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE)
    val factory=java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader,arrayOf(MediaNotification.ActionFactory::class.java)){_,method,_->
        if(method.returnType==PendingIntent::class.java)pi else NotificationCompat.Action.Builder(R.drawable.tide_mark_dark,"action",pi).build()
    } as MediaNotification.ActionFactory
    try{
        player.setMediaItem(Track(title="Test title",file="unit.flac",location="content://test").item())
        fun build()=standard.createNotification(session,ImmutableList.of(),factory){}.notification
        val initial=build()
        assertEquals(Notification.VISIBILITY_SECRET,initial.visibility)
        assertFalse(initial.extras.containsKey(Notification.EXTRA_MEDIA_SESSION))
        assertNotEquals("Test title",initial.extras.getCharSequence(Notification.EXTRA_TITLE))
        app.prefs.edit().putBoolean(SHOW_MEDIA,true).apply()
        val media=build()
        assertTrue(media.extras.containsKey(Notification.EXTRA_MEDIA_SESSION))
        assertEquals(Notification.VISIBILITY_SECRET,media.visibility)
        app.prefs.edit().putBoolean(SHOW_LOCK,true).apply()
        assertEquals(Notification.VISIBILITY_PUBLIC,build().visibility)
        app.prefs.edit().putBoolean(SHOW_MEDIA,false).apply()
        assertFalse(build().extras.containsKey(Notification.EXTRA_MEDIA_SESSION))
    }finally{session.release();player.release()}
 }
 @Test fun states(){
    val app=RuntimeEnvironment.getApplication() as Lingxi
    assertFalse(app.prefs.getBoolean(SHOW_MEDIA,false))
    assertFalse(app.prefs.getBoolean(SHOW_LOCK,false))
    val row=Track(id="widget-check",title="潮声入梦",artist="聆汐 · 原声集",location="content://test",file="test.flac")
    runBlocking(Dispatchers.IO){app.db.save(row)}
    val host=FrameLayout(app)
    val folder=File("build/tide").apply{mkdirs()}
    fun current()=runBlocking(Dispatchers.IO){app.db.tideTrack(row.id)!!}
    for(i in 0..3){
        app.prefs.edit().putInt("appearance",listOf(2,1,0,2)[i]).putInt("pet",i.coerceAtMost(2).let{if(i==3)1 else it}).putBoolean("pet.dolphin",i==3).apply()
        val liked=current().favorite
        val card=Tide.views(app,row.id,current(),true).apply(app,host)
        assertEquals(row.title,card.findViewById<TextView>(R.id.tide_title).text.toString())
        runBlocking(Dispatchers.IO){app.db.like(row.id)}
        assertEquals(!liked,current().favorite)
        Tide.views(app,row.id,current(),true).reapply(app,card)
        val flip=card.findViewById<ViewFlipper>(R.id.tide_motion)
        assertEquals(if(liked)0 else 1,flip.displayedChild)
        assertFalse(flip.isFlipping)
        assertNotNull(flip.inAnimation)
        flip.currentView.clearAnimation()
        val w=if(i==2)520 else 704
        val h=if(i==2)220 else 320
        card.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY))
        card.layout(0,0,w,h)
        val b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        card.draw(Canvas(b))
        File(folder,"widget$i.png").outputStream().use{b.compress(Bitmap.CompressFormat.PNG,100,it)}
        assertTrue(card.findViewById<View>(R.id.tide_fav).hasOnClickListeners())
    }
    app.prefs.edit().putBoolean("pet.playful",false).apply()
    val view=Tide.views(app,null,null,false).apply(app,host)
    assertEquals(View.GONE,view.findViewById<View>(R.id.tide_motion).visibility)
    assertEquals("聆汐",view.findViewById<TextView>(R.id.tide_title).text.toString())
 }
}
