package app.lingxi

import android.graphics.BitmapFactory
import android.os.Looper
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Lingxi::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ArtworkScreenCheck{
    @Test fun sessionMirrorsCurrentCover(){
        val app=RuntimeEnvironment.getApplication() as Lingxi
        val player=ExoPlayer.Builder(app).build()
        val session=MediaSession.Builder(app,player).build()
        val future=MediaController.Builder(app,session.token).buildAsync()
        val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main)
        val art=SessionArtwork(player,app.db,scope)
        fun until(what:String,ok:()->Boolean){
            repeat(350){
                shadowOf(Looper.getMainLooper()).idleFor(20,TimeUnit.MILLISECONDS)
                if(ok())return
                Thread.sleep(8)
            }
            fail(what)
        }
        try{
            until("controller"){future.isDone}
            val controller=future.get()
            val a=Track(location="file:///a.flac",file="a.flac",title="First",cover=app.picture("first",
                javaClass.getResourceAsStream("/tide-demo.flac")!!.use{Embedded().read(it).art!!}))
            val b=Track(location="file:///b.flac",file="b.flac",title="Second")
            fun save(t:Track)=runBlocking(Dispatchers.IO){app.db.save(t)}
            save(a);save(b)
            val one=a.item()
            val two=b.item()
            player.setMediaItems(listOf(one,two),0,12000L)
            art.follow(one.mediaId)
            until("controller did not receive art"){controller.mediaMetadata.artworkData!=null}
            val jpg=controller.mediaMetadata.artworkData!!
            assertArrayEquals(sessionJpeg(a.cover),jpg)
            assertTrue(jpg.size in 1..98304)
            val image=BitmapFactory.decodeByteArray(jpg,0,jpg.size)
            assertTrue(image.width in 1..512)
            java.io.File("build/frames").mkdirs()
            java.io.File("build/frames/session.jpg").writeBytes(jpg)
            assertEquals(12000L,player.currentPosition)
            val replacement=app.picture("replacement",app.assets.open("liora-play.png").use{it.readBytes()})
            val newArt=sessionJpeg(replacement)!!
            assertFalse(newArt.contentEquals(jpg))
            save(a.copy(title="Updated",cover=replacement))
            until("edited cover"){controller.mediaMetadata.title=="Updated" && newArt.contentEquals(controller.mediaMetadata.artworkData)}
            java.io.File("build/frames/session-edited.jpg").writeBytes(controller.mediaMetadata.artworkData!!)
            player.seekTo(1,1000L)
            art.follow(two.mediaId)
            until("cover leak"){controller.currentMediaItem?.mediaId==two.mediaId && controller.mediaMetadata.artworkData==null && player.getMediaItemAt(0).mediaMetadata.artworkData==null}
            save(b.copy(cover=a.cover))
            until("late scrape"){jpg.contentEquals(controller.mediaMetadata.artworkData)}
            save(b)
            until("undo"){controller.mediaMetadata.artworkData==null}
            assertEquals(2,player.mediaItemCount)
            assertEquals(1000L,player.currentPosition)
        }finally{
            scope.cancel()
            MediaController.releaseFuture(future)
            session.release()
            player.release()
        }
    }
}
