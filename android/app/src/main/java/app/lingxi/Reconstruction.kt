package app.lingxi

import kotlin.math.*
import java.nio.ByteBuffer

internal fun ByteBuffer.sample64(wide:Boolean,index:Int):Double=
    if(wide)getDouble(index) else getFloat(index).toDouble()
internal fun ByteBuffer.store64(wide:Boolean,index:Int,x:Double){
    if(wide)putDouble(index,x) else putFloat(index,x.toFloat())
}

// Polyphase, Blackman-windowed sinc. Each phase has unit DC gain.
internal class SincTable(val radius:Int,phases:Int,cutoff:Double){
    val taps=Array(phases){p->
        val kernel=DoubleArray(2*radius){i->
            val x=i-radius+1-p.toDouble()/phases
            val z=PI*x/radius
            val window=.42+.5*cos(z)+.08*cos(2*z)
            window*if(x==0.0)cutoff else sin(PI*cutoff*x)/(PI*x)
        }
        val norm=kernel.sum()
        DoubleArray(kernel.size){(kernel[it]/norm).toDouble()}
    }
}

// Sliding four-phase peak estimate, linked L/R control. Look ahead only in the
// current decoder buffer. Keep twelve previous input samples across boundaries.
internal class PeakGuard(rate:Int,private val channels:Int){
    companion object {
        private val taps=SincTable(6,4,1.0).taps
        // Triangle inequality bounds every phase, including zero-padded tails.
        private val safeInput=.889999/taps.maxOf{row->row.sumOf{abs(it)}}
    }
    private val history=Array(channels){DoubleArray(24)}
    private var cursor=0
    private var gain=1.0
    private val release=(1-exp(-1.0/(rate*.083))).toDouble()
    private val rise=1.0/(rate*.0015)
    private var levels=DoubleArray(8192)
    fun apply(data:ByteBuffer,wide:Boolean=false,blockPeak:Double=Double.POSITIVE_INFINITY):Double{
        val bytes=if(wide)8 else 4
        val start=data.position()
        val frames=data.remaining()/(bytes*channels)
        if(frames==0)return 0.0
        if(gain==1.0 && blockPeak<=safeInput && history.all{row->row.all{abs(it)<=safeInput}}){
            // The entire preview, including overlap, is provably below threshold.
            // Keep exactly the last twelve frames for the next transient.
            val stride=bytes*channels
            for(i in max(0,frames-12) until frames){
                val slot=(cursor+i)%12
                for(c in 0 until channels){
                    val v=data.sample64(wide,start+i*stride+c*bytes)
                    history[c][slot]=v;history[c][slot+12]=v
                }
            }
            cursor=(cursor+frames)%12
            return 0.0
        }
        if(levels.size<frames)levels=DoubleArray(frames)
        java.util.Arrays.fill(levels,0,frames,1.0)
        val stride=channels*bytes
        // Pad the block edge for the preview only, never insert samples in the stream.
        for(c in 0 until channels){
            val h=history[c]
            var k=cursor
            for(i in 0 until frames+6){
                val x=if(i<frames)data.sample64(wide,start+i*stride+c*bytes) else 0.0
                if(i<frames){
                    h[k]=x;h[k+12]=x
                    if(abs(x)>.89)levels[i]=min(levels[i],.89/abs(x))
                }
                if(++k==12)k=0
                var peak=0.0
                for(phase in 1..3){
                    val coef=taps[phase]
                    var y=0.0
                    val n=if(i<frames)12 else 11-(i-frames)
                    for(j in 0 until n)y+=coef[j]*h[k+j]
                    peak=max(peak,abs(y))
                }
                if(peak>.89){
                    val scale=.89/peak
                    val frame=(i-6).coerceIn(0,frames-1)
                    levels[frame]=min(levels[frame],scale)
                    if(frame+1<frames)levels[frame+1]=min(levels[frame+1],scale)
                }
            }
        }
        cursor=(cursor+frames)%12
        for(i in frames-2 downTo 0)levels[i]=min(levels[i],levels[i+1]+rise)
        var reduction=0.0
        for(i in 0 until frames){
            gain=min(levels[i],gain+release*(1.0-gain))
            if(gain>.99995 && levels[i]>=1.0)gain=1.0
            reduction=max(reduction,1.0-gain)
            val p=start+i*stride
            if(gain!=1.0)for(c in 0 until channels){
                val ix=p+c*bytes
                data.store64(wide,ix,data.sample64(wide,ix)*gain)
            }
        }
        return reduction
    }
}
