package app.lingxi

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Lingxi::class,qualifiers="zh-rCN-w393dp-h852dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlaylistThemeCheck{
 @Test fun sheets(){
    val host=Robolectric.buildActivity(ComponentActivity::class.java).setup()
    val activity=host.get()
    val player=ExoPlayer.Builder(activity).build()
    val session=MediaSession.Builder(activity,player).build()
    val control=MediaController.Builder(activity,session.token).buildAsync()
    val clock=shadowOf(Looper.getMainLooper())
    try{
        repeat(20){if(!control.isDone)clock.idleFor(20,TimeUnit.MILLISECONDS)}
        val ui=Ui(activity.application as Lingxi,control.get(3,TimeUnit.SECONDS))
        val sample=Track(location="content://demo",file="tide.flac",title="潮声入梦",artist="聆汐")
        ui.all=listOf(sample)
        val selected=Playlist(name="海",ids=listOf(sample.portable(),ImportSong("岸边","海风")).joinToString(","){it.pending()})
        ui.sheet="transfer"
        activity.setContent{
            MaterialTheme(colorScheme=if(Appearance.night)darkColorScheme() else lightColorScheme()){
                PlaylistSheet(ui,if(ui.sheet=="refill")selected else null)
            }
        }
        File("build/tide").mkdirs()
        for(i in 0..3){
            Appearance.mode=i.coerceAtMost(2)
            if(i==3)ui.sheet="refill"
            repeat(22){
                androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                clock.idleFor(25,TimeUnit.MILLISECONDS)
                Thread.sleep(6)
            }
            val view=ShadowDialog.getLatestDialog().window!!.decorView
            assertTrue(view.width>0&&view.height>0)
            val image=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
            view.draw(Canvas(image))
            File("build/tide/import$i.png").outputStream().use{image.compress(Bitmap.CompressFormat.PNG,100,it)}
        }
    }finally{
        MediaController.releaseFuture(control);session.release();player.release()
        host.pause().stop().destroy()
    }
 }
}
