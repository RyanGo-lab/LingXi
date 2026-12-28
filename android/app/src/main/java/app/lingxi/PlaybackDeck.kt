package app.lingxi

import android.media.AudioTrack
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import java.lang.ref.WeakReference

// A preparing or retiring renderer must never publish a device, a spectrum or
// a format over the foreground song. AudioTrack is owned by Media3.
class PlaybackDeck(active:Boolean=true){
    @Volatile var live=active; private set
    @Volatile var retired=false; private set
    internal var previewEq:Eq?=null
    internal var previewBound=false
    @Volatile internal var previewGain=0.0
    private var track=WeakReference<AudioTrack>(null)
    private var rate=0
    private var format=""
    private var note=""
    private var professional=false
    @Synchronized fun attach(t:AudioTrack){
        track=WeakReference(t)
        if(live)AudioPath.attach(t)
    }
    @Synchronized fun describe(hz:Int,description:String,policy:String,enabled:Boolean){
        rate=hz;format=description;note=policy;professional=enabled
        if(live)publish()
    }
    private fun publish(){
        if(rate>0)Monitor.sampleRate=rate
        Monitor.format=format;OutputPolicy.note=note;Studio.active=professional
        OutputPolicy.autoDb=0.0
    }
    @Synchronized fun activate(){
        live=true
        track.get()?.let{AudioPath.attach(it)}
        if(format.isNotEmpty())publish()
    }
    @Synchronized fun retire(){retired=true;live=false}
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun localPlayer(context:android.content.Context,deck:PlaybackDeck):ExoPlayer{
    val limited=context.getSystemService(android.app.ActivityManager::class.java).isLowRamDevice
    val budget=BufferBudget(limited)
    val load=object:DefaultLoadControl(
        androidx.media3.exoplayer.upstream.DefaultAllocator(true,65536),
        15000,25000,350,1300,DEFAULT_TARGET_BUFFER_BYTES,false,1200,false
    ){
        override fun shouldContinueLoading(parameters:LoadControl.Parameters):Boolean{
            val allowed=budget.allow(parameters.bufferedDurationUs,System.nanoTime()/1000000L,parameters.playbackSpeed)
            return allowed && super.shouldContinueLoading(parameters)
        }
    }
    val standard=androidx.media3.extractor.DefaultExtractorsFactory()
    val formats=object:androidx.media3.extractor.ExtractorsFactory{
        override fun createExtractors()=arrayOf<androidx.media3.extractor.Extractor>(
            AiffExtractor(),*standard.createExtractors())
        override fun createExtractors(uri:android.net.Uri,responseHeaders:Map<String,List<String>>)=
            arrayOf<androidx.media3.extractor.Extractor>(AiffExtractor(),*standard.createExtractors(uri,responseHeaders))
    }
    return ExoPlayer.Builder(context,SoundFactory(context,deck))
        .setMediaSourceFactory(androidx.media3.exoplayer.source.DefaultMediaSourceFactory(context,formats))
        .setLoadControl(load)
        .setWakeMode(androidx.media3.common.C.WAKE_MODE_LOCAL)
        .setAudioAttributes(androidx.media3.common.AudioAttributes.DEFAULT,deck.live)
        .setHandleAudioBecomingNoisy(true).build().also{
            it.addAnalyticsListener(object:AnalyticsListener{
                override fun onAudioUnderrun(eventTime:AnalyticsListener.EventTime,bufferSize:Int,bufferSizeMs:Long,elapsedSinceLastFeedMs:Long){
                    if(deck.live){OutputPolicy.underruns++;budget.starved(System.nanoTime()/1000000L)}
                }
            })
        }
}

internal object FadeWindow{
    const val span=2000L
    fun permitted(length:Long,left:Long,sleepLeft:Long)=length>=8000 && left in 500..4800 && sleepLeft>11000
    // Smoothstep keeps the sum <= 1 even with correlated full scale tracks.
    fun incoming(elapsed:Long,window:Long):Float{
        val t=(elapsed.toFloat()/window.coerceAtLeast(1)).coerceIn(0f,1f)
        return t*t*(3f-2f*t)
    }
}
