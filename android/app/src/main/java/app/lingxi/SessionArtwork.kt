package app.lingxi

import android.graphics.BitmapFactory
import android.graphics.Bitmap
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.ByteArrayOutputStream
import java.io.File

// The system cannot read our private files. Publish a bounded front cover only for
// the active queue occurrence, independent of whether the UI is currently visible.
internal fun sessionJpeg(stem:String):ByteArray? {
    if(stem.isBlank())return null
    for(edge in listOf(1000,160)){
        val file=File(stem+"$edge.jpg")
        if(!file.isFile)continue
        val result=runCatching{
            val opts=BitmapFactory.Options().apply{inJustDecodeBounds=true}
            BitmapFactory.decodeFile(file.path,opts)
            if(opts.outWidth<=0 || opts.outHeight<=0)return@runCatching null
            opts.inJustDecodeBounds=false
            while(maxOf(opts.outWidth,opts.outHeight)/opts.inSampleSize.coerceAtLeast(1)>512)
                opts.inSampleSize=opts.inSampleSize.coerceAtLeast(1)*2
            val image=BitmapFactory.decodeFile(file.path,opts)?:return@runCatching null
            try {
                val out=ByteArrayOutputStream()
                for(q in intArrayOf(90,77,60)){
                    out.reset()
                    if(image.compress(Bitmap.CompressFormat.JPEG,q,out) && out.size() in 1..98304)
                        return@runCatching out.toByteArray()
                }
                null
            }finally{image.recycle()}
        }.getOrNull()
        if(result!=null)return result
    }
    return null
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class SessionArtwork(private val player:Player,private val db:Library,private val scope:CoroutineScope,private val details:()->Boolean={true}){
    private var watch:Job?=null
    private var lastId:String?=null
    private var lastIndex=-1
    fun cancel(){watch?.cancel()}
    fun follow(id:String?){
        watch?.cancel()
        watch=scope.launch{
            yield() // Never modify the playlist from inside a transition callback.
            if(lastId!=null && lastId!=id){
                val i=if(lastIndex in 0 until player.mediaItemCount && player.getMediaItemAt(lastIndex).mediaId==lastId)
                    lastIndex else (0 until player.mediaItemCount).firstOrNull{player.getMediaItemAt(it).mediaId==lastId}
                if(i!=null && i!=player.currentMediaItemIndex){
                    val old=player.getMediaItemAt(i)
                    val clean=old.mediaMetadata.buildUpon().setArtworkData(null,null).build()
                    player.replaceMediaItem(i,old.buildUpon().setMediaMetadata(clean).build())
                }
                lastId=null
            }
            if(id==null)return@launch
            db.nowCard(id.substringBefore('/')).distinctUntilChanged().collectLatest{card->
                if(card==null)return@collectLatest
                val full=details()
                val bytes=if(full)withContext(Dispatchers.IO){sessionJpeg(card.cover)} else null
                val item=player.currentMediaItem?.takeIf{it.mediaId==id}?:return@collectLatest
                val metadata=if(!full)MediaMetadata.Builder().setTitle("聆汐").setArtist("本地播放").build()
                    else item.mediaMetadata.buildUpon().setTitle(card.title).setArtist(card.artist)
                    .setAlbumTitle(card.album).setArtworkData(bytes,if(bytes==null)null else MediaMetadata.PICTURE_TYPE_FRONT_COVER).build()
                if(metadata!=item.mediaMetadata){
                    val index=player.currentMediaItemIndex
                    player.replaceMediaItem(index,item.buildUpon().setMediaMetadata(metadata).build())
                    lastId=if(bytes!=null)id else null
                    lastIndex=index
                }
            }
        }
    }
}
