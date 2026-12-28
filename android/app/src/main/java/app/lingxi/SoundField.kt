package app.lingxi

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import java.nio.ByteBuffer
import kotlin.math.*

// Four damped delay lines with an orthogonal feedback matrix. The dry path has no delay.
// Parameters slew independently of buffer boundaries. No allocations in the frame loop.
internal class StereoStage(rate:Int,private val channels:Int){
    private var guard:PeakGuard?=null
    private var control:AdaptiveBands?=null
    private var guardEq:Eq?=null
    private var needsGuard=false
    private val sampleRate=rate
    private val deEsser=if(rate>=22050)Sibilance(rate) else null
    private var activeEss=false
    private val lines=Array(4){i->DoubleArray(max(1,(rate*doubleArrayOf(.0271,.0317,.0383,.0439)[i]).roundToInt()))}
    private val idx=IntArray(4)
    private val smooth=DoubleArray(4)
    private val step=(1-exp(-1.0/(rate*.012))).toDouble()
    private val damping=(1-exp(-2*PI*5700/rate)).toDouble()
    private var ceilingGain=1.0
    private val release=(1-exp(-1.0/(rate*.068))).toDouble()
    private var wet=0.0
    private var tail=false
    private var balance=0.0
    private var spread=1.0
    private val stability=StereoSafety(rate)
    private fun feed(i:Int,v:Double){
        val b=lines[i]
        val k=idx[i]
        b[k]=v
        idx[i]=if(k+1==b.size)0 else k+1
    }
    private fun tap(i:Int):Double{
        val v=smooth[i]+damping*(lines[i][idx[i]]-smooth[i])
        smooth[i]=if(abs(v)<1e-16)0.0 else v
        return smooth[i]
    }
    fun render(buffer:ByteBuffer,eq:Eq,route:ListeningRoute=ListeningRoute(),report:Boolean=true,wide:Boolean=false){
        val bytes=if(wide)8 else 4
        val style=eq.musicStyle
        if(style!=null && style.id!="instrument"){
            if(control==null)control=AdaptiveBands(sampleRate)
            control?.configure(style.id,route)
        }else control=null
        val bands=control
        val amount=(style?.deEss?.toDouble()?:0.0)*when{
            route.headphones && route.level==Level.LOUD->1.18
            route.headphones->1.07
            else->1.0
        }
        val target=eq.room.toDouble()
        val pan=eq.pan.toDouble()
        val width=eq.width.toDouble()
        // Include boosted manual/parametric configurations; a flat chain stays transparent.
        if(guardEq!==eq){
            guardEq=eq
            needsGuard=eq.limit && (style!=null || eq.preamp>0 || eq.width>1.0 || eq.room>0 ||
                eq.bands.any{it.shape.hasGain && it.gain>0.0})
        }
        if(needsGuard){
            if(guard==null)guard=PeakGuard(sampleRate,channels)
        }else guard=null
        val ceiling=if(style!=null).94406 else .9999
        val threshold=if(style!=null)ceiling else 1.0
        val stride=channels*bytes
        var p=buffer.position()
        var maxReduction=0.0
        var blockPeak=0.0
        while(p+stride<=buffer.limit()){
            wet+=step*(target-wet)
            balance+=step*(pan-balance)
            spread+=step*(width-spread)
            if(target==0.0 && wet<.00001)wet=0.0
            if(abs(balance-pan)<.00001)balance=pan
            if(abs(spread-width)<.00001)spread=width
            var l=buffer.sample64(wide,p)
            var r=if(channels==2)buffer.sample64(wide,p+bytes) else l
            if(!l.isFinite() || !r.isFinite()){l=0.0;r=0.0}
            if(bands!=null){
                bands.process(l,r)
                l=bands.left64;r=bands.right64
            }
            if(deEsser!=null && (amount>0.0 || activeEss)){
                deEsser.process(l,r,amount)
                l=deEsser.left64;r=deEsser.right64
                activeEss=deEsser.reduction>.00001
            }
            if(wet>.00001 || target>0.0){
                tail=true
                val a=tap(0);val b=tap(1);val c=tap(2);val d=tap(3)
                val sum=(a+b+c+d)*.5
                // In listening presets reverberate only stereo ambience. Keep centre vocals dry.
                val side=(l-r)*.5
                val sendL=if(style!=null)side else l
                val sendR=if(style!=null)-side else r
                feed(0,sendL*.45+.69*(a-sum))
                feed(1,sendR*.45+.69*(b-sum))
                feed(2,-sendR*.37+.69*(c-sum))
                feed(3,-sendL*.37+.69*(d-sum))
                val dry=if(style!=null)1.0 else 1.0-.36*wet
                l=l*dry+wet*(a-c)*.40
                r=r*dry+wet*(b-d)*.40
            }
            if(target==0.0 && wet<=.00001 && tail){
                for(line in lines)line.fill(0.0)
                smooth.fill(0.0)
                tail=false
            }
            if(channels==2 && (spread!=1.0 || balance!=0.0)){
                val middle=(l+r)*.5
                val rawSide=(l-r)*.5
                val safe=if(style!=null && spread>1.0)stability.width(middle,rawSide,spread) else spread
                val side=rawSide*safe
                val trim=1.0/(1.0+.44*max(0.0,safe-1.0))
                l=(middle+side)*trim*(1.0-max(0.0,balance))
                r=(middle-side)*trim*(1.0+min(0.0,balance))
            }else if(channels==1 && l!=r)l=(l+r)*.5
            // Peak protection belongs after the last summing stage. Link both
            // channels so a loud transient cannot drag the stereo image sideways.
            val peak=if(channels==1)abs(l) else max(abs(l),abs(r))
            if(!peak.isFinite()){l=0.0;r=0.0}
            else if(guard!=null){
                blockPeak=max(blockPeak,peak)
                buffer.store64(wide,p,l)
                if(channels==2)buffer.store64(wide,p+bytes,r)
                p+=stride
                continue
            }else if(eq.limit && peak>threshold){
                ceilingGain=min(ceilingGain+release*(1.0-ceilingGain),ceiling/peak)
            }else if(ceilingGain!=1.0){
                ceilingGain+=release*(1.0-ceilingGain)
                if(ceilingGain>.99995)ceilingGain=1.0
            }
            maxReduction=max(maxReduction,1.0-ceilingGain)
            buffer.store64(wide,p,(l*ceilingGain).coerceIn(-1.0,1.0))
            if(channels==2)buffer.store64(wide,p+bytes,(r*ceilingGain).coerceIn(-1.0,1.0))
            p+=stride
        }
        guard?.let{maxReduction=it.apply(buffer,wide,blockPeak)}
        if(!report)return
        val now=System.nanoTime()
        if(maxReduction>=OutputPolicy.limiter || now-OutputPolicy.measuredAt>700_000_000L){
            OutputPolicy.limiter=maxReduction.toFloat()
            OutputPolicy.measuredAt=now
        }
    }
}

// Use the same presentation timestamps as the player. No independent animation oscillator.
class SoundMeter{
    val bands=FloatArray(10)
    // Short vs. long envelope produces a signed motion that settles on steady notes.
    private val mean=FloatArray(10)
    val travel=FloatArray(10)
    var level=0f;private set
    var impact=0f;private set
    var shimmer=0f;private set
    var phase=0f;private set
    var stamp by androidx.compose.runtime.mutableLongStateOf(0L)
    private var last=-1L
    fun clear(){
        mean.fill(0f);travel.fill(0f);bands.fill(0f);level=0f;impact=0f;shimmer=0f;phase=0f;last=-1L;stamp++
    }
    fun step(s:Spectrum?,seconds:Float){
        val dt=seconds.coerceIn(.001f,.08f)
        val up=1f-exp(-dt*23);val down=1f-exp(-dt*6)
        val signal=s?.takeIf{it.rms>.0003f}
        val fresh=signal!=null && signal.ms!=last
        if(fresh)last=signal!!.ms
        fun approach(now:Float,goal:Float):Float{
            val v=now+(goal-now)*(if(goal>now)up else down)
            return if(v<.0004f)0f else v
        }
        val follow=1f-exp(-dt*3.3f)
        val glide=1f-exp(-dt*16f)
        var diff=0f
        for(i in bands.indices){
            var pk=0f
            if(signal!=null)for(j in edges[i] until edges[i+1])pk=max(pk,signal.bins[j])
            val next=approach(bands[i],pk)
            diff+=abs(next-bands[i])
            bands[i]=next
            mean[i]+=(next-mean[i])*follow
            val motion=if(signal==null)0f else ((next-mean[i])*4.6f).coerceIn(-1f,1f)
            travel[i]+=(motion-travel[i])*glide
            if(abs(travel[i])<.0005f)travel[i]=0f
        }
        val power=signal?.let{sqrt(it.rms*3f).coerceIn(0f,1f)}?:0f
        level=approach(level,power)
        impact=max(if(fresh)signal!!.hit else 0f,impact*exp(-dt*7.5f))
        if(impact<.001f)impact=0f
        shimmer=approach(shimmer,signal?.let{(.7f*it.high+it.centroid/9500f).coerceIn(0f,1f)}?:0f)
        if(signal!=null)phase=(phase+diff*.29f+(if(fresh)signal.hit*.21f else 0f))%(2*PI.toFloat())
        stamp++
    }
    companion object{
        private val edges=IntArray(11){i->when(i){
            0->0;10->96
            else->(ln(sqrt(eqHz[i-1].toDouble()*eqHz[i])/30)/ln(20000.0/30)*96).roundToInt()
        }}
    }
}
