package app.lingxi

import kotlin.math.*
import java.nio.ByteBuffer

// Select an application output, never infer the final DAC resolution from the file.
internal enum class Precision { AUTO, FLOAT, SAFE }
internal object OutputPolicy {
    @Volatile var mode=Precision.AUTO
    @Volatile var recovery=false
    @Volatile var normalSpeed=true
    @Volatile var note=""
    @Volatile var autoDb=0.0
    @Volatile var underruns=0
    @Volatile var blends=0
    @Volatile var limiter=0f
    @Volatile var measuredAt=0L
    fun useFloat(high:Boolean, processed:Boolean, trimming:Boolean, channels:Int,
                 speed:Boolean=normalSpeed, policy:Precision=mode, safe:Boolean=recovery):Boolean =
        !safe && speed && policy!=Precision.SAFE && channels in 1..2 && !trimming &&
            (high || processed || policy==Precision.FLOAT)
}

// Triangular PDF with 2 LSB peak-to-peak. Only used when reducing precision;
// unprocessed signed PCM16 is never requantized.
internal class Quantizer {
    private var seed=0x6a09e667
    private fun uniform():Double {
        var x=seed
        x=x xor (x shl 13)
        x=x xor (x ushr 17)
        seed=x xor (x shl 5)
        return (seed ushr 8)/16777216.0
    }
    fun encode(x:Float):Short=encode(x.toDouble())
    private fun encode(x:Double):Short {
        if(!x.isFinite() || x==0.0)return 0
        val noise=uniform()-uniform()
        return floor(x.coerceIn(-1.0,1.0)*32768.0+.5+noise).toInt().coerceIn(-32768,32767).toShort()
    }
    // Narrow only at the Android output boundary. Source and destination
    // overlap safely because we always consume more bytes than we write.
    fun output(data:ByteBuffer,floating:Boolean){
        val count=data.remaining()/8
        require(data.position()==0)
        if(floating)for(i in 0 until count)data.putFloat(i*4,data.getDouble(i*8).toFloat())
        else for(i in 0 until count)data.putShort(i*2,encode(data.getDouble(i*8)))
        data.limit(count*(if(floating)4 else 2))
    }
    fun reduceInPlace(b:ByteBuffer){
        val frames=b.remaining()/4
        for(i in 0 until frames)b.putShort(i*2,encode(b.getFloat(i*4)))
        b.limit(frames*2)
    }
}
internal fun replayFor(mode:Int,track:Double?,album:Double?,peak:Double?):Double {
    val raw=when(mode){1->track;2->album?:track;else->null}?:return 0.0
    if(!raw.isFinite())return 0.0
    return min(raw.coerceIn(-60.0,12.0),peak?.takeIf{it>0 && it.isFinite()}?.let{-20*log10(it)}?:12.0)
}

// Keep tag decoding independent of the container. Peak values are linear,
// ReplayGain gains are dB and Opus R128 gains are signed Q7.8 (RFC 7845 §5.2.1).
internal data class ReplayLevels(val track:Float?,val album:Float?,val peak:Float?)
internal fun replayLevels(tags:Map<String,String>):ReplayLevels{
    fun db(key:String)=tags[key]?.trim()?.uppercase()?.removeSuffix("DB")?.trim()
        ?.toFloatOrNull()?.takeIf{it.isFinite()}
    fun r128(key:String)=tags[key]?.trim()?.toShortOrNull()?.let{it/256f}
    fun peak(key:String)=tags[key]?.trim()?.toFloatOrNull()?.takeIf{it.isFinite() && it>0}
    val track=db("REPLAYGAIN_TRACK_GAIN")?:r128("R128_TRACK_GAIN")
    val album=db("REPLAYGAIN_ALBUM_GAIN")?:r128("R128_ALBUM_GAIN")
    val albumPeak=peak("REPLAYGAIN_ALBUM_PEAK")
    val safeAlbum=if(album!=null && albumPeak!=null)
        min(album,(-20.0*log10(albumPeak.toDouble())).toFloat()) else album
    return ReplayLevels(track,safeAlbum,peak("REPLAYGAIN_TRACK_PEAK"))
}

internal fun needsReplayRead(file:String,mode:Int,track:Float?,album:Float?):Boolean{
    if(mode !in 1..2 || (if(mode==1)track else album)!=null)return false
    return when(file.substringAfterLast('.',"").lowercase()){
        "flac","mp3","ogg","opus","m4a","mp4","alac","aac"->true
        else->false
    }
}
