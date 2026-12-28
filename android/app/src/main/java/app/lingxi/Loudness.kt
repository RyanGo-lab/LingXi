package app.lingxi

import kotlin.math.*

// Mono and stereo K-weighting with a shelf and RLB high-pass. 400 ms blocks,
// 100 ms hop. The second gate is relative to the absolute-gated energy.
internal class IntegratedLevel(private val rate:Int,private val channels:Int){
    init{require(rate in 8000..384000 && channels in 1..2)}
    private class Section(rate:Int,hz:Double,q:Double,shelf:Boolean){
        private val k=tan(PI*hz/rate)
        private val a=1+k/q+k*k
        private val v=10.0.pow(3.999843853973347/20)
        private val mid=v.pow(.4996667741545416)
        private val b0=if(shelf)(v+mid*k/q+k*k)/a else 1.0
        private val b1=if(shelf)2*(k*k-v)/a else -2.0
        private val b2=if(shelf)(v-mid*k/q+k*k)/a else 1.0
        private val a1=2*(k*k-1)/a
        private val a2=(1-k/q+k*k)/a
        private val u=DoubleArray(2)
        private val w=DoubleArray(2)
        fun run(x:Double,c:Int):Double{
            val y=x*b0+u[c]
            u[c]=x*b1-y*a1+w[c]
            w[c]=x*b2-y*a2
            return y
        }
    }
    private val shelf=Section(rate,1681.974450955533,.7071752369554196,true)
    private val high=Section(rate,38.13547087602444,.5003270373238773,false)
    private val recent=DoubleArray(4)
    private var energies=DoubleArray(1024)
    private var n=0
    private var hops=0
    private var sum=0.0
    private var peak=0.0
    private var last=0L
    private var stop=(rate+5L)/10
    var frames=0L;private set
    fun sample(x:Double,c:Int){
        require(x.isFinite())
        peak=max(peak,abs(x))
        val y=high.run(shelf.run(x,c),c)
        sum+=y*y
        if(c==channels-1 && ++frames>=stop){
            recent[hops++ and 3]=sum/(frames-last)
            sum=0.0;last=frames
            stop=((hops+1L)*rate+5)/10
            if(hops>=4){
                val energy=recent.sum()*.25
                if(energy>1.1724653e-7){
                    if(n==energies.size)energies=energies.copyOf(n*2)
                    energies[n++]=energy
                }
            }
        }
    }
    fun finish():Measured?{
        if(n==0 || peak<=0.0)return null
        var avg=0.0
        for(i in 0 until n)avg+=energies[i]
        val gate=.1*avg/n
        var total=0.0;var count=0
        for(i in 0 until n)if(energies[i]>gate){total+=energies[i];count++}
        if(count==0)return null
        return Measured(-.691+10*log10(total/count),peak)
    }
}
internal data class Measured(val lufs:Double,val peak:Double){
    // Never bring up silence or a distant recording. Leave a dB of peak reserve.
    val db get()=min((-16.0-lufs).coerceIn(-15.0,3.0),-1-20*log10(peak))
}
