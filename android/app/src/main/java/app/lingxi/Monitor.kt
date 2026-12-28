package app.lingxi

import android.content.Context
import android.media.AudioDeviceInfo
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
class SoundFactory(context:Context,private val deck:PlaybackDeck=PlaybackDeck()):DefaultRenderersFactory(context){
 init{setEnableDecoderFallback(true)}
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
    out.add(FlacRenderer(eventHandler,eventListener,audioSink))
    out.add(AlacAudioRenderer(eventHandler,eventListener,audioSink))
    super.buildAudioRenderers(context,extensionRendererMode,mediaCodecSelector,enableDecoderFallback,audioSink,eventHandler,eventListener,out)
 }
 override fun buildAudioSink(context:Context,enableFloatOutput:Boolean,enableAudioTrackPlaybackParams:Boolean):AudioSink {
    val output=DefaultAudioSink.Builder(context).setEnableFloatOutput(true)
        .setAudioTrackProvider { cfg, attrs, id ->
            DefaultAudioSink.AudioTrackProvider.DEFAULT.getAudioTrack(cfg,attrs,id).also{deck.attach(it)}
        }.build()
    return object:ForwardingAudioSink(output){
        var rate=0;var channels=0;var encoding=0
        private var streamOffset=0L
        private var professional=false
        private var transform=false
        private var floating=false
        private val quantizer=Quantizer()
        // Do not force vendor codecs into optional float decoding in Auto.
        override fun getFormatSupport(format:Format):Int{
            if(format.sampleMimeType==MimeTypes.AUDIO_RAW && format.pcmEncoding==C.ENCODING_PCM_FLOAT &&
                (OutputPolicy.mode!=Precision.FLOAT || OutputPolicy.recovery || !OutputPolicy.normalSpeed))
                return AudioSink.SINK_FORMAT_SUPPORTED_WITH_TRANSCODING
            return super.getFormatSupport(format)
        }
        private val plan=ListeningPlan()
        private var meter:Comfort?=null
        private var epoch=-1
        private var lastGain=0.0
        private var chain:FilterBank?=null
        private var stage:StereoStage?=null
        private var converted=ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
        private var resampler:SpeakerRate?=null
        private var sinkData=converted
        private var sinkPts=0L
        private var lastEnd=0L
        private var bridge:ByteBuffer?=null
        private var bridgePts=0L
        private fun finishBridge():Boolean{
            val tail=bridge?:return true
            if(tail.hasRemaining() && !super.handleBuffer(tail,bridgePts,1))return false
            bridge=null
            return true
        }
        private var lastConfig=Eq()
        private var lastRoute=ListeningRoute()
        private var draining=false
        private var drained=false
        private var pending=false
        private var offered=false
        // Only preconvert for an unambiguous 48 kHz path. Never upsample CD
        // sources over Bluetooth, or assume the final radio codec from this rate.
        private fun useMixerRate():Boolean{
            if(!professional || !floating || OutputPolicy.mode!=Precision.AUTO ||
                Studio.eq.musicStyle==null || !SpeakerRate.supported(rate))return false
            return runCatching{
                val manager=context.getSystemService(android.media.AudioManager::class.java)
                val devices=manager.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)
                if(manager.getProperty(android.media.AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)!="48000")return@runCatching false
                val other=devices.filterNot{it.type in localTypes}
                if(other.isEmpty())return@runCatching devices.any{it.type==AudioDeviceInfo.TYPE_BUILTIN_SPEAKER}
                val target=other.singleOrNull()?:return@runCatching false
                val bluetooth=target.type==AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    (android.os.Build.VERSION.SDK_INT>=31 &&
                        (target.type==AudioDeviceInfo.TYPE_BLE_HEADSET || target.type==AudioDeviceInfo.TYPE_BLE_SPEAKER))
                bluetooth && BluetoothProfiles.convertTo48(rate,target.sampleRates,
                    android.media.AudioTrack.getNativeOutputSampleRate(android.media.AudioManager.STREAM_MUSIC),
                    cabinetFor(target.productName.toString())==Cabinet.AURA4)
            }.getOrDefault(false)
        }
        private val localTypes=setOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE,
            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE,AudioDeviceInfo.TYPE_TELEPHONY)
        private fun pipeline(input:ByteBuffer,pts:Long,count:Int):Boolean{
            if(!pending){
                val bps=bytesPerSample(encoding)
                val live=deck.live
                val route=when{
                    live->AudioPath.effectiveRoute()
                    deck.retired->lastRoute
                    else->AudioPath.effectiveRoute(deck.previewBound)
                }
                val eq=if(live)Studio.eq else deck.previewEq?:Studio.eq
                val cfg=if(deck.retired)lastConfig else plan.resolve(eq,route)
                if(!deck.retired)lastGain=if(live)Studio.replayDb else deck.previewGain
                if(!deck.retired && epoch!=Studio.songEpoch){meter=null;epoch=Studio.songEpoch}
                val adapt=live && professional && cfg.replay==1 && Studio.fallback && cfg.style!="instrument"
                if(adapt && meter==null)meter=Comfort(rate,channels)
                val auto=meter
                val dsp=if(professional)chain?:FilterBank(rate,channels).also{chain=it} else null
                dsp?.configure(cfg,lastGain)
                val start=input.position()
                val end=input.limit()
                val destSize=(end-start)/bps*8
                if(converted.capacity()<destSize)converted=ByteBuffer.allocateDirect(max(262144,destSize)).order(ByteOrder.nativeOrder())
                converted.clear()
                if(live && Monitor.visible)Monitor.offer(input,start,end,pts-streamOffset,rate,channels,encoding)
                // Restore the input view for Media3 when the sink applies backpressure.
                val originalOrder=input.order()
                val view=input.order(ByteOrder.LITTLE_ENDIAN)
                var channel=0
                while(view.remaining()>=bps){
                    // Preserve all signed PCM32 bits through gain, filters and the ramp.
                    val rawSample=if(encoding==C.ENCODING_PCM_32BIT || encoding==C.ENCODING_PCM_32BIT_BIG_ENDIAN){
                        val raw=view.int
                        val v=if(encoding==C.ENCODING_PCM_32BIT)raw else Integer.reverseBytes(raw)
                        v/2147483648.0
                    }else pcmSample(view,encoding).toDouble()
                    val v=auto?.process(rawSample,channel,adapt)?:rawSample
                    converted.putDouble(dsp?.precise(v,channel)?:v)
                    if(++channel==channels)channel=0
                }
                input.position(start);input.order(originalOrder)
                converted.flip()
                val src=resampler
                sinkPts=pts-(src?.delayUs?:0L)
                lastEnd=pts+converted.remaining().toLong()*1_000_000L/(8*channels*rate)
                sinkData=src?.run(converted)?:converted
                if(professional){
                    if(stage==null)stage=StereoStage(if(src==null)rate else SpeakerRate.output,channels)
                    lastConfig=cfg;lastRoute=route
                    stage?.render(sinkData,cfg,route,live,true)
                    if(live)OutputPolicy.autoDb=auto?.db?:0.0
                }
                quantizer.output(sinkData,floating)
                pending=true
            }
            val done=!sinkData.hasRemaining() || super.handleBuffer(sinkData,sinkPts,count)
            if(done){input.position(input.limit());pending=false}
            return done
        }
        override fun setOutputStreamOffsetUs(outputStreamOffsetUs:Long){
            streamOffset=outputStreamOffsetUs
            super.setOutputStreamOffsetUs(outputStreamOffsetUs)
        }
        override fun configure(inputFormat:Format,specifiedBufferSize:Int,outputChannels:IntArray?){
            val oldChannels=channels
            val continuous=!drained && !draining && !pending &&
                channels==inputFormat.channelCount && rate==inputFormat.sampleRate
            channels=inputFormat.channelCount;rate=inputFormat.sampleRate
            encoding=if(inputFormat.sampleMimeType=="audio/raw") inputFormat.pcmEncoding else 0
            professional=Studio.enabled && rate>0 && channels in 1..2 && bytesPerSample(encoding)>0
            val high=bytesPerSample(encoding)>2
            val trim=inputFormat.encoderDelay>0 || inputFormat.encoderPadding>0
            floating=encoding!=0 && OutputPolicy.useFloat(high,professional,trim,channels)
            transform=rate>0 && channels>0 && bytesPerSample(encoding)>0 && (professional || high || floating)
            val previous=resampler
            resampler=if(!useMixerRate())null else if(continuous && previous!=null)previous else SpeakerRate(rate,channels,true)
            // Media3 can replace the source format without an EOS callback.
            // Preserve the previous FIR tail across compatible 48 kHz output.
            if(previous!=null && previous!==resampler && !draining && !drained && !pending &&
                previous.delayUs>0L && oldChannels==channels && floating &&
                (resampler!=null || rate==SpeakerRate.output)){
                bridgePts=lastEnd-previous.delayUs
                val tail=previous.run(null,true)
                stage?.render(tail,lastConfig,lastRoute,deck.live,true)
                quantizer.output(tail,true)
                bridge=tail
            }
            draining=false;drained=false
            val sinkFormat=if(transform)inputFormat.buildUpon().setSampleRate(
                if(resampler!=null)SpeakerRate.output else rate).setPcmEncoding(
                if(floating)C.ENCODING_PCM_FLOAT else C.ENCODING_PCM_16BIT).build() else inputFormat
            super.configure(sinkFormat,if(transform)0 else specifiedBufferSize,outputChannels)
            val note=when{
                resampler!=null->"64 位调音 · 混音前重采样 48 kHz"
                floating->if(professional)"64 位调音 · 浮点输出" else "原音 · 浮点输出"
                transform->"TPDF 降位"+when{trim->" · 首尾修剪"; !OutputPolicy.normalSpeed->" · 变速";else->" · 兼容输出"}
                else->"原音 · 跳过调音"
            }
            meter=null
            pending=false;offered=false
            if(!continuous || previous!==resampler || !professional){stage=null;chain=null}
            val format=if(encoding==0)"无 PCM 数据" else "$rate Hz · $channels 声道 · "+when(encoding){
                C.ENCODING_PCM_16BIT,C.ENCODING_PCM_16BIT_BIG_ENDIAN->"16 bit"
                C.ENCODING_PCM_24BIT,C.ENCODING_PCM_24BIT_BIG_ENDIAN->"24 bit"
                C.ENCODING_PCM_32BIT,C.ENCODING_PCM_32BIT_BIG_ENDIAN->"32 bit"
                C.ENCODING_PCM_FLOAT->"Float32"
                else->"精度未知"
            }
            deck.describe(rate,format,note,professional)
        }
        override fun handleBuffer(buffer:ByteBuffer,presentationTimeUs:Long,encodedAccessUnitCount:Int):Boolean{
            if(!finishBridge())return false
            if(transform)return pipeline(buffer,presentationTimeUs,encodedAccessUnitCount)
            if(deck.live && !offered && buffer.hasRemaining() && rate>0 && channels>0 && Monitor.visible){
                Monitor.offer(buffer,buffer.position(),buffer.limit(),presentationTimeUs-streamOffset,rate,channels,encoding)
                offered=true
            }
            val ok=super.handleBuffer(buffer,presentationTimeUs,encodedAccessUnitCount)
            if(ok)offered=false
            return ok
        }
        override fun playToEndOfStream(){
            if(!finishBridge())return
            val src=resampler
            if(src!=null && !drained && !pending){
                if(!draining){
                    sinkPts=lastEnd-src.delayUs
                    sinkData=src.run(null,true)
                    stage?.render(sinkData,lastConfig,lastRoute,deck.live,true)
                    quantizer.output(sinkData,floating)
                    draining=true
                }
                if(sinkData.hasRemaining() && !super.handleBuffer(sinkData,sinkPts,1))return
                drained=true
            }
            super.playToEndOfStream()
        }
        override fun flush(){bridge=null;resampler?.clear();drained=false;draining=false;pending=false;offered=false;stage=null;chain=null;meter=null;if(deck.live)Monitor.clear();super.flush()}
        override fun reset(){bridge=null;resampler=null;draining=false;drained=false;pending=false;offered=false;stage=null;chain=null;meter=null;if(deck.live){Studio.active=false;Monitor.clear()};super.reset()}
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
    val graphRate=androidx.compose.runtime.mutableIntStateOf(48000)
    @Volatile var sampleRate=48000
        set(value){
            field=value
            if(graphRate.intValue!=value)graphRate.intValue=value
        }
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