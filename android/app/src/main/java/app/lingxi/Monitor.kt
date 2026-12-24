package app.lingxi

import android.content.Context
import androidx.media3.common.*
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.*
import java.nio.*
import java.util.concurrent.atomic.*
import java.util.concurrent.Semaphore
import kotlin.math.*

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class SoundFactory(context:Context):DefaultRenderersFactory(context){
 override fun buildAudioSink(context:Context,enableFloatOutput:Boolean,enableAudioTrackPlaybackParams:Boolean):AudioSink {
    val output=DefaultAudioSink.Builder(context).setEnableFloatOutput(true).build()
    return object:ForwardingAudioSink(output){
        var rate=0;var channels=0;var encoding=0
        private var streamOffset=0L
        private var professional=false
        private var chain:FilterBank?=null
        private var stage:StereoStage?=null
        private var converted=ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
        private var pending=false
        private fun pipeline(input:ByteBuffer,pts:Long,count:Int):Boolean{
            if(!pending){
                val cfg=Studio.eq
                val dsp=chain?:FilterBank(rate,channels).also{chain=it}
                dsp.configure(cfg,Studio.replayDb)
                val destSize=input.remaining()/bytesPerSample(encoding)*4
                if(converted.capacity()<destSize)converted=ByteBuffer.allocateDirect(max(262144,destSize)).order(ByteOrder.nativeOrder())
                converted.clear()
                val start=input.position()
                if(Monitor.visible)Monitor.offer(input,start,input.limit(),pts-streamOffset,rate,channels,encoding)
                input.position(start)
                var channel=0
                while(input.remaining()>=bytesPerSample(encoding)){
                    converted.putFloat(dsp.process(pcmSample(input,encoding),channel))
                    channel=(channel+1)%channels
                }
                input.position(start)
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
            super.configure(sinkFormat,specifiedBufferSize,outputChannels)
            Studio.active=professional
            pending=false;stage=null;chain=null
            Monitor.format=if(encoding==0)"无 PCM 数据" else "$rate Hz · $channels 声道 · "+when(encoding){
                C.ENCODING_PCM_16BIT->"16 bit"
                C.ENCODING_PCM_24BIT->"24 bit"
                C.ENCODING_PCM_32BIT->"32 bit"
                C.ENCODING_PCM_FLOAT->"Float32"
                else->"精度未知"
            }
        }
        override fun handleBuffer(buffer:ByteBuffer,presentationTimeUs:Long,encodedAccessUnitCount:Int):Boolean{
            if(professional)return pipeline(buffer,presentationTimeUs,encodedAccessUnitCount)
            val start=buffer.position()
            val ok=super.handleBuffer(buffer,presentationTimeUs,encodedAccessUnitCount)
            val end=buffer.position()
            if(end>start && rate>0 && channels>0 && Monitor.visible)
                Monitor.offer(buffer,start,end,presentationTimeUs-streamOffset,rate,channels,encoding)
            return ok
        }
        override fun flush(){pending=false;stage=null;chain=null;Monitor.clear();super.flush()}
        override fun reset(){pending=false;stage=null;chain=null;Studio.active=false;Monitor.clear();super.reset()}
    }
 }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
fun bytesPerSample(enc:Int)=when(enc){
    C.ENCODING_PCM_FLOAT,C.ENCODING_PCM_32BIT->4
    C.ENCODING_PCM_24BIT->3
    C.ENCODING_PCM_16BIT->2
    C.ENCODING_PCM_8BIT->1
    else->0
}
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
fun pcmSample(b:ByteBuffer,enc:Int):Float=when(enc){
    C.ENCODING_PCM_FLOAT->b.float
    C.ENCODING_PCM_32BIT->b.int/2147483648f
    C.ENCODING_PCM_24BIT->((b.get().toInt() and 255) or ((b.get().toInt() and 255) shl 8) or (b.get().toInt() shl 16))/8388608f
    C.ENCODING_PCM_8BIT->((b.get().toInt() and 255)-128)/128f
    else->b.short/32768f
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
 private val slots=Array(32){Block()}
 private val epoch=AtomicInteger()
 val generation get()=epoch.get()
 @Volatile private var write=0L
 @Volatile private var read=0L
 private val results=AtomicReferenceArray<Pair<Int,Spectrum>>(256)
 @Volatile private var head=0L
 fun clear(){epoch.incrementAndGet()}
 // Keep a pending signal even if the analysis thread is still starting. Never block the audio producer.
 private val wake=Semaphore(0)
 private val worker=kotlin.concurrent.thread(isDaemon=true,name="Lingxi Spectrum"){
    val fft=Analyzer()
    val samples=FloatArray(2048)
    var loaded=0;var previous=-1;var expected=0L
    while(true){
        if(read>=write){wake.acquireUninterruptibly();continue}
        val b=slots[(read%32).toInt()]
        if(previous!=b.generation || abs(expected-b.time)>5000){
            loaded=0;fft.reset();previous=b.generation
        }
        expected=b.time+1000000L*b.frames/b.rate
        if(previous==generation)for(i in 0 until b.frames){
            var v=0f
            repeat(b.channels){
                v+=pcmSample(b.raw,b.encoding)
            }
            samples[loaded++]=v/b.channels
            if(loaded==2048){
                val s=fft.analyze(samples,b.rate,b.time/1000+(i-1023)*1000L/b.rate)
                Diagnostics.pcm++
                results.set((head%256).toInt(),previous to s);head++
                samples.copyInto(samples,0,1024);loaded=1024
            }
        }
        read++
    }
 }
 fun offer(src:ByteBuffer,start:Int,end:Int,us:Long,rate:Int,ch:Int,enc:Int){
    val stride=ch*when(enc){
        C.ENCODING_PCM_8BIT->1
        C.ENCODING_PCM_16BIT->2
        C.ENCODING_PCM_24BIT->3
        C.ENCODING_PCM_32BIT,C.ENCODING_PCM_FLOAT->4
        else->return
    }
    var pos=start
    while(write-read<32 && pos+stride<=end){
        val b=slots[(write%32).toInt()]
        b.frames=min(end-pos,b.raw.capacity())/stride
        b.channels=ch;b.rate=rate;b.encoding=enc;b.generation=generation
        b.time=us+pos/stride*1000000L/rate
        val next=pos+b.frames*stride; val limit=src.limit()
        b.raw.clear()
        src.position(pos);src.limit(next)
        b.raw.put(src);b.raw.flip()
        src.limit(limit);src.position(end)
        pos=next;write++
    }
    if(wake.availablePermits()==0)wake.release()
 }
 fun at(time:Long):Spectrum?{
    val g=generation;val hi=head
    for(i in hi-1 downTo max(0L,hi-256)){
        val (id,s)=results.get((i%256).toInt())?:continue
        if(id==g && s.ms<=time+12 && s.ms>=time-125)return s
    }
    return null
 }
}