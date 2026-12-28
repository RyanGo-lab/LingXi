package app.lingxi

import kotlin.math.*

// Limit extra widening when difference energy approaches or exceeds centre energy.
// Never try to invert a channel or repair the source's original phase.
internal class StereoSafety(rate:Int){
    private val k=1-exp(-1.0/(rate*.022))
    private var mid=0.0
    private var side=0.0
    private var extent=0.0
    fun width(m:Double,s:Double,requested:Double):Double{
        mid+=k*(m*m-mid);side+=k*(s*s-side)
        val allowed=((mid-side)/(.65*mid+1e-8)).coerceIn(0.0,1.0)
        extent+=k*(allowed-extent)
        return 1+(requested-1)*extent
    }
}

// Hysteresis avoids tiny idle/reload cycles. Media3 still enforces its byte cap.
internal class BufferBudget(private val lowMemory:Boolean){
    @Volatile private var protectUntil=0L
    private var loading=true
    fun starved(now:Long){protectUntil=now+60000}
    fun allow(bufferedUs:Long,now:Long,speed:Float):Boolean{
        val longBuffer=now<protectUntil
        val high=if(lowMemory){if(longBuffer)12 else 7}else if(longBuffer)23 else 13
        val target=(high*1000000L*speed.coerceIn(1f,1.6f)).toLong().coerceAtMost(24000000L)
        if(bufferedUs>=target)loading=false
        if(bufferedUs<target/2)loading=true
        return loading
    }
}
