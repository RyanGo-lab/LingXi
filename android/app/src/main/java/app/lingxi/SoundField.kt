package app.lingxi

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import java.nio.ByteBuffer
import kotlin.math.*

// Four damped delay lines with an orthogonal feedback matrix. The dry path has no delay.
// Parameters slew independently of buffer boundaries. No allocations in the frame loop.
internal class StereoStage(rate:Int,private val channels:Int){
    private val lines=Array(4){i->FloatArray(max(1,(rate*doubleArrayOf(.0271,.0317,.0383,.0439)[i]).roundToInt()))}
    private val idx=IntArray(4)
    private val smooth=FloatArray(4)
    private val step=(1-exp(-1.0/(rate*.012))).toFloat()
    private val damping=(1-exp(-2*PI*5700/rate)).toFloat()
    private var ceilingGain=1f
    private val release=(1-exp(-1.0/(rate*.068))).toFloat()
    private var wet=0f
    private var tail=false
    private var balance=0f
    private var spread=1f
    private fun feed(i:Int,v:Float){
        val b=lines[i]
        val k=idx[i]
        b[k]=v
        idx[i]=if(k+1==b.size)0 else k+1
    }
    private fun tap(i:Int):Float{
        val v=smooth[i]+damping*(lines[i][idx[i]]-smooth[i])
        smooth[i]=if(abs(v)<1e-16f)0f else v
        return smooth[i]
    }
    fun render(buffer:ByteBuffer,eq:Eq){
        val target=eq.room.toFloat()
        val pan=eq.pan.toFloat()
        val width=eq.width.toFloat()
        val stride=channels*4
        var p=buffer.position()
        while(p+stride<=buffer.limit()){
            wet+=step*(target-wet)
            balance+=step*(pan-balance)
            spread+=step*(width-spread)
            if(target==0f && wet<.00001f)wet=0f
            if(abs(balance-pan)<.00001f)balance=pan
            if(abs(spread-width)<.00001f)spread=width
            var l=buffer.getFloat(p)
            var r=if(channels==2)buffer.getFloat(p+4) else l
            if(wet>.00001f || target>0f){
                tail=true
                val a=tap(0);val b=tap(1);val c=tap(2);val d=tap(3)
                val sum=(a+b+c+d)*.5f
                feed(0,l*.45f+.69f*(a-sum))
                feed(1,r*.45f+.69f*(b-sum))
                feed(2,-r*.37f+.69f*(c-sum))
                feed(3,-l*.37f+.69f*(d-sum))
                l=l*(1f-.36f*wet)+wet*(a-c)*.40f
                r=r*(1f-.36f*wet)+wet*(b-d)*.40f
            }
            if(target==0f && wet<=.00001f && tail){
                for(line in lines)line.fill(0f)
                smooth.fill(0f)
                tail=false
            }
            if(channels==2 && (spread!=1f || balance!=0f)){
                val middle=(l+r)*.5f
                val side=(l-r)*.5f*spread
                val trim=1f/(1f+.44f*max(0f,spread-1f))
                l=(middle+side)*trim*(1f-max(0f,balance))
                r=(middle-side)*trim*(1f+min(0f,balance))
            }else if(channels==1 && l!=r)l=(l+r)*.5f
            // Peak protection belongs after the last summing stage. Link both
            // channels so a loud transient cannot drag the stereo image sideways.
            val peak=if(channels==1)abs(l) else max(abs(l),abs(r))
            if(!peak.isFinite()){l=0f;r=0f}
            else if(eq.limit && peak>1f){
                ceilingGain=min(ceilingGain+release*(1f-ceilingGain),.9999f/peak)
            }else if(ceilingGain!=1f){
                ceilingGain+=release*(1f-ceilingGain)
                if(ceilingGain>.99995f)ceilingGain=1f
            }
            buffer.putFloat(p,(l*ceilingGain).coerceIn(-1f,1f))
            if(channels==2)buffer.putFloat(p+4,(r*ceilingGain).coerceIn(-1f,1f))
            p+=stride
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
