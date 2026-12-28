package app.lingxi

import android.os.Handler
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.decoder.CryptoConfig
import androidx.media3.decoder.DecoderException
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.decoder.SimpleDecoder
import androidx.media3.decoder.SimpleDecoderOutputBuffer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DecoderAudioRenderer
import java.nio.ByteBuffer
import java.nio.ByteOrder


@androidx.annotation.OptIn(UnstableApi::class)
internal class FrameFailure(message:String,cause:Throwable):DecoderException(message,cause)

@UnstableApi
internal class PrecisionFlacDecoder(val channels:Int,val rate:Int,depth:Int,private val maxFrames:Int):
    SimpleDecoder<DecoderInputBuffer,SimpleDecoderOutputBuffer,FrameFailure>(
        Array(3){DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_NORMAL)},
        Array(3){SimpleDecoderOutputBuffer{}}
    ){
    private val reader=Flac24(channels,rate,depth,maxFrames)
    override fun getName()="LingxiFlac24"
    override fun createInputBuffer()=DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_NORMAL)
    override fun createOutputBuffer()=SimpleDecoderOutputBuffer(::releaseOutputBuffer)
    override fun createUnexpectedDecodeException(error:Throwable)=FrameFailure("FLAC frame",error)
    override fun decode(inputBuffer:DecoderInputBuffer,outputBuffer:SimpleDecoderOutputBuffer,reset:Boolean):FrameFailure?{
        val src=inputBuffer.data
        if(src==null || !src.hasRemaining()){outputBuffer.init(inputBuffer.timeUs,0);return null}
        return try{
            val out=outputBuffer.init(inputBuffer.timeUs,maxFrames*channels*3)
            out.clear()
            reader.frame(src,out)
            // A few taggers append padding after the last frame. A valid frame CRC
            // identifies the exact end. Never discard a second sync word.
            if(src.hasRemaining()){
                require(src.remaining()<=128)
                for(i in src.position() until src.limit()-1)
                    require(src.get(i).toInt()!=-1 || (src.get(i+1).toInt() and 254)!=248)
                src.position(src.limit())
            }
            out.flip()
            null
        }catch(ex:Exception){FrameFailure("FLAC frame",ex)}
    }
}

@UnstableApi
internal class FlacRenderer(handler:Handler?,events:AudioRendererEventListener?,sink:AudioSink):
    DecoderAudioRenderer<PrecisionFlacDecoder>(handler,events,sink){
    override fun getName()="LingxiFlac24"
    override fun supportsFormatInternal(format:Format):Int{
        if(format.sampleMimeType!=MimeTypes.AUDIO_FLAC)return C.FORMAT_UNSUPPORTED_TYPE
        if(format.cryptoType!=C.CRYPTO_TYPE_NONE)return C.FORMAT_UNSUPPORTED_DRM
        val info=format.initializationData.firstOrNull()
        if(OutputPolicy.recovery || OutputPolicy.mode==Precision.SAFE ||
           info==null || info.size<42 || info[0]!=102.toByte() || info[1]!=76.toByte() ||
           info[2]!=97.toByte() || info[3]!=67.toByte() || info[4].toInt() and 127!=0 ||
           format.sampleRate !in 1..655350 || format.channelCount !in 1..2)return C.FORMAT_UNSUPPORTED_SUBTYPE
        val depth=1+((info[20].toInt() and 1)*16+(info[21].toInt() and 255)/16)
        if(depth!=24 && depth!=20 && depth!=12)return C.FORMAT_UNSUPPORTED_SUBTYPE
        val pcm=Util.getPcmFormat(C.ENCODING_PCM_24BIT,format.channelCount,format.sampleRate)
        return if(sinkSupportsFormat(pcm))C.FORMAT_HANDLED else C.FORMAT_UNSUPPORTED_SUBTYPE
    }
    override fun createDecoder(format:Format,cryptoConfig:CryptoConfig?):PrecisionFlacDecoder{
        val info=format.initializationData.first()
        val depth=1+((info[20].toInt() and 1)*16+(info[21].toInt() and 255)/16)
        val maxBlock=((info[10].toInt() and 255) shl 8) or (info[11].toInt() and 255)
        return PrecisionFlacDecoder(format.channelCount,format.sampleRate,depth,if(maxBlock>=16)maxBlock else 65535)
    }
    override fun getOutputFormat(decoder:PrecisionFlacDecoder):Format=
        Util.getPcmFormat(C.ENCODING_PCM_24BIT,decoder.channels,decoder.rate)
}
