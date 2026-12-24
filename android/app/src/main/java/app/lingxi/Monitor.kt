package app.lingxi

import android.content.Context
import android.os.Handler
import androidx.media3.common.*
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.*
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import java.nio.*
import java.util.ArrayList
import java.util.concurrent.atomic.*
import java.util.concurrent.Semaphore
import kotlin.math.*

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class SoundFactory(context:Context):DefaultRenderersFactory(context){
 override fun buildAudioRenderers(
    context:Context,
    extensionRendererMode:Int,
    mediaCodecSelector:MediaCodecSelector,
    enableDecoderFallback:Boolean,
    audioSink:AudioSink,
    eventHandler:Handler,
    eventListener:AudioRendererEventListener,
    out:ArrayList<Renderer>
 ){
    out.add(AlacAudioRenderer(eventHandler,eventListener,audioSink))
    super.buildAudioRenderers(context,extensionRendererMode,mediaCodecSelector,enableDecoderFallback,audioSink,eventHandler,eventListener,out)
 }
 override fun buildAudioSink(context:Context,enableFloatOutput:Boolean,enableAudioTrackPlaybackParams:Boolean):AudioSink {
    // Keep float output disabled so MediaCodecAudioRenderer does not request KEY_PCM_ENCODING=PCM_FLOAT
    // from vendor decoders (e.g. Samsung c2.sec.flac.decoder) and AudioTrack uses stable PCM_16BIT
    // under Dolby speaker pipelines. Studio DSP still runs in full Float32/Double precision internally.
    val output=DefaultAudioSink.Builder(context).setEnableFloatOutput(false).build()
    return object:ForwardingAudioSink(output){
        var rate=0;var channels=0;var encoding=0
        private var streamOffset=0L
        private var professional=false
        private var chain:FilterBank?=null
        private var stage:StereoStage?=null
        private var converted=ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
        private var pending=false
        private var offered=false
        private fun pipeline(input:ByteBuffer,pts:Long,count:Int):Boolean{
            if(!pending){
                val bps=bytesPerSample(encoding)
                val cfg=Studio.eq
                val dsp=chain?:FilterBank(rate,channels).also{chain=it}
                dsp.configure(cfg,Studio.replayDb)
                val start=input.position()
                val end=input.limit()
                val destSize=(end-start)/bps*4
                if(converted.capacity()<destSize)converted=ByteBuffer.allocateDirect(max(262144,destSize)).order(ByteOrder.nativeOrder())
                converted.clear()
                if(Monitor.visible)Monitor.offer(input,start,end,pts-streamOffset,rate,channels,encoding)
                val view=input.duplicate().order(ByteOrder.LITTLE_ENDIAN)
                var channel=0
                while(view.remaining()>=bps){
                    converted.putFloat(dsp.process(pcmSample(view,encoding),channel))
                    channel=(channel+1)%channels
                }
                converted.flip()
                if(stage==null)stage=StereoStage(rate,channels)
                stage?.render(converted,cfg)
                pending=true
            }
            val done=super.handleBuffer(converted,pts,count)
            if(done){input.position(input.limit());pending=false}
            return done
        }
        override fun setOutputStreamOffsetUs(outputStreamOffsetUs:Long){
            streamOffset=outputStreamOffsetUs
            super.setOutputStreamOffsetUs(outputStreamOffsetUs)
        }
        override fun configure(inputFormat:Format,specifiedBufferSize:Int,outputChannels:IntArray?){
            channels=inputFormat.channelCount;rate=inputFormat.sampleRate
            encoding=if(inputFormat.sampleMimeType=="audio/raw") inputFormat.pcmEncoding else 0
            professional=Studio.enabled && rate>0 && channels in 1..2 && bytesPerSample(encoding)>0
            val sinkFormat=if(professional)inputFormat.buildUpon().setPcmEncoding(C.ENCODING_PCM_FLOAT).build() else inputFormat
            super.configure(sinkFormat,if(professional)0 else specifiedBufferSize,outputChannels)
            Studio.active=professional
            pending=false;offered=false;stage=null;chain=null
            Monitor.format=if(encoding==0)"无 PCM 数据" else "$rate Hz · $channels 声道 · "+when(encoding){
                C.ENCODING_PCM_16BIT,C.ENCODING_PCM_16BIT_BIG_ENDIAN->"16 bit"
                C.ENCODING_PCM_24BIT,C.ENCODING_PCM_24BIT_BIG_ENDIAN->"24 bit"
                C.ENCODING_PCM_32BIT,C.ENCODING_PCM_32BIT_BIG_ENDIAN->"32 bit"
                C.ENCODING_PCM_FLOAT->"Float32"
                else->"精度未知"
            }
        }
        override fun handleBuffer(buffer:ByteBuffer,presentationTimeUs:Long,encodedAccessUnitCount:Int):Boolean{
            if(professional)return pipeline(buffer,presentationTimeUs,encodedAccessUnitCount)
            if(!offered && buffer.hasRemaining() && rate>0 && channels>0 && Monitor.visible){
                Monitor.offer(buffer,buffer.position(),buffer.limit(),presentationTimeUs-streamOffset,rate,channels,encoding)
                offered=true
            }
            val ok=super.handleBuffer(buffer,presentationTimeUs,encodedAccessUnitCount)
            if(ok)offered=false
            return ok
        }
        override fun flush(){pending=false;offered=false;stage=null;chain=null;Monitor.clear();super.flush()}
        override fun reset(){pending=false;offered=false;stage=null;chain=null;Studio.active=false;Monitor.clear();super.reset()}
    }
 }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
fun bytesPerSample(enc:Int)=when(enc){
    C.ENCODING_PCM_FLOAT,C.ENCODING_PCM_32BIT,C.ENCODING_PCM_32BIT_BIG_ENDIAN->4
    C.ENCODING_PCM_24BIT,C.ENCODING_PCM_24BIT_BIG_ENDIAN->3
    C.ENCODING_PCM_16BIT,C.ENCODING_PCM_16BIT_BIG_ENDIAN->2
    C.ENCODING_PCM_8BIT->1
    else->0
}
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
fun pcmSample(b:ByteBuffer,enc:Int):Float{
    val need=bytesPerSample(enc)
    if(need<=0 || b.remaining()<need)return 0f
    val v=when(enc){
        C.ENCODING_PCM_FLOAT->b.float
        C.ENCODING_PCM_32BIT->b.int/2147483648f
        C.ENCODING_PCM_32BIT_BIG_ENDIAN->(((b.get().toInt() and 255) shl 24) or ((b.get().toInt() and 255) shl 16) or ((b.get().toInt() and 255) shl 8) or (b.get().toInt() and 255))/2147483648f
        C.ENCODING_PCM_24BIT->((b.get().toInt() and 255) or ((b.get().toInt() and 255) shl 8) or (b.get().toInt() shl 16))/8388608f
        C.ENCODING_PCM_24BIT_BIG_ENDIAN->((b.get().toInt() shl 16) or ((b.get().toInt() and 255) shl 8) or (b.get().toInt() and 255))/8388608f
        C.ENCODING_PCM_16BIT_BIG_ENDIAN->(((b.get().toInt() shl 8) or (b.get().toInt() and 255)).toShort())/32768f
        C.ENCODING_PCM_8BIT->((b.get().toInt() and 255)-128)/128f
        else->b.short/32768f
    }
    return if(v.isFinite())v else 0f
}

// Single producer (renderer), single consumer (FFT). Dropping visual data never blocks playback.
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
object Monitor {
 @Volatile var visible=false
 @Volatile var format="等待解码"
 private class Block {
    val raw=ByteBuffer.allocate(65536).order(ByteOrder.LITTLE_ENDIAN)
    var frames=0;var rate=0;var channels=0;var encoding=0;var generation=0;var time=0L
 }
 private val lock=Any()
 private val free=ArrayDeque<Block>(32).apply{repeat(32){addLast(Block())}}
 private val pending=ArrayDeque<Block>(32)
 private val epoch=AtomicInteger()
 val generation get()=epoch.get()
 private val results=AtomicReferenceArray<Pair<Int,Spectrum>>(256)
 @Volatile private var head=0L
 @Volatile private var lastProducedMs=0L
 fun clear(){
    epoch.incrementAndGet()
    lastProducedMs=0L
    synchronized(lock){
        while(pending.isNotEmpty())free.addLast(pending.removeFirst())
    }
 }
 // Keep a pending signal even if the analysis thread is still starting. Never block the audio producer.
 private val wake=Semaphore(0)
 private val worker=kotlin.concurrent.thread(isDaemon=true,name="Lingxi Spectrum"){
    val fft=Analyzer()
    val samples=FloatArray(2048)
    var loaded=0;var previous=-1;var expected=0L
    while(true){
        val b=synchronized(lock){pending.removeFirstOrNull()}
        if(b==null){wake.acquireUninterruptibly();continue}
        try{
            val bps=bytesPerSample(b.encoding)
            if(b.rate<=0 || b.channels<=0 || b.frames<=0 || bps<=0)continue
            val need=b.frames*b.channels*bps
            if(b.raw.remaining()<need)continue
            if(previous!=b.generation || abs(expected-b.time)>80_000L){
                loaded=0;fft.reset();previous=b.generation
            }
            expected=b.time+1000000L*b.frames/b.rate
            if(previous==generation)for(i in 0 until b.frames){
                var v=0f
                repeat(b.channels){
                    v+=pcmSample(b.raw,b.encoding)
                }
                val mono=v/b.channels
                samples[loaded++]=if(mono.isFinite())mono else 0f
                if(loaded==2048){
                    val s=fft.analyze(samples,b.rate,b.time/1000+(i-1023)*1000L/b.rate)
                    Diagnostics.pcm++
                    results.set((head%256).toInt(),previous to s);head++
                    lastProducedMs=System.nanoTime()/1_000_000L
                    samples.copyInto(samples,0,1024);loaded=1024
                }
            }
        }catch(_:Throwable){
            loaded=0;fft.reset()
        }finally{
            synchronized(lock){free.addLast(b)}
        }
    }
 }
 fun offer(src:ByteBuffer,start:Int,end:Int,us:Long,rate:Int,ch:Int,enc:Int){
    val bps=bytesPerSample(enc)
    if(rate<=0 || ch<=0 || bps<=0)return
    val stride=ch*bps
    val cap=src.capacity()
    val lo=start.coerceIn(0,cap)
    val hi=end.coerceIn(lo,cap)
    if(hi-lo<stride)return
    val view=src.duplicate()
    var pos=lo
    var enqueued=false
    while(pos+stride<=hi){
        val b=synchronized(lock){free.removeFirstOrNull()}?:break
        val frames=min(hi-pos,b.raw.capacity())/stride
        if(frames<=0){
            synchronized(lock){free.addLast(b)}
            break
        }
        val next=pos+frames*stride
        b.frames=frames
        b.channels=ch;b.rate=rate;b.encoding=enc;b.generation=generation
        b.time=us+(pos-lo).toLong()/stride*1000000L/rate
        b.raw.clear()
        b.raw.order(ByteOrder.LITTLE_ENDIAN)
        view.position(0);view.limit(next);view.position(pos)
        b.raw.put(view);b.raw.flip()
        synchronized(lock){pending.addLast(b)}
        pos=next;enqueued=true
    }
    if(enqueued && wake.availablePermits()==0)wake.release()
 }
 fun at(time:Long):Spectrum?{
    val g=generation;val hi=head
    for(i in hi-1 downTo max(0L,hi-256)){
        val (id,s)=results.get((i%256).toInt())?:continue
        if(id==g && s.ms<=time+12 && s.ms>=time-125)return s
    }
    return null
 }
 fun live(time:Long):Spectrum?{
    at(time)?.let{return it}
    val age=System.nanoTime()/1_000_000L-lastProducedMs
    if(lastProducedMs==0L || age<0L || age>650L)return null
    val g=generation;val hi=head
    var best:Spectrum?=null
    var bestGap=Long.MAX_VALUE
    for(i in hi-1 downTo max(0L,hi-256)){
        val (id,s)=results.get((i%256).toInt())?:continue
        if(id!=g)continue
        val gap=abs(s.ms-time)
        if(best==null || gap<bestGap){best=s;bestGap=gap}
        if(gap<=25L)break
    }
    return best
 }
}