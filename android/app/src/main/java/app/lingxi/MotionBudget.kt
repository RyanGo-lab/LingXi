package app.lingxi

import kotlin.math.*

// Keep the cadence anchored to vsync rather than restarting a millisecond
// timeout at each draw. A missed frame never produces a burst of catch-up work.
internal class MotionClock {
    private var due=0L
    var period=16_666_667L
        private set
    fun refresh(hz:Float,emergency:Boolean=false){
        val rate=hz.takeIf{it in 48f..240f}?:60f
        val divisor=if(emergency)(rate/30).roundToInt().coerceAtLeast(1) else ceil(rate/96.0).toInt()
        val next=(1e9*divisor/rate).roundToLong()
        if(abs(period-next)>100_000L){period=next;due=0L}
    }
    fun ready(now:Long):Boolean{
        if(now+1_500_000L<due)return false
        due=if(due==0L || now-due>=period/2)now+period else due+period
        return true
    }
}

// Cap the transparent GL layer only. Text, cover and gesture coordinates stay native.
internal fun layerScale(w:Int,h:Int,limited:Boolean=false):Float{
    if(w<=0 || h<=0)return 1f
    val pixels=if(limited)1_600_000.0 else 4_200_000.0
    return minOf(1.0,2048.0/min(w,h),4096.0/max(w,h),sqrt(pixels/w/h)).toFloat()
}

internal class FrameLoad{
    var pressure=false;private set
    var emergency=false;private set
    private var bad=0
    private var good=0
    fun sample(late:Int){
        pressure=if(pressure)late>=3 else late>9
        bad=if(late>=30)bad+1 else 0
        good=if(late<=4)good+1 else 0
        if(bad>=3)emergency=true
        if(good>=3)emergency=false
        if(emergency)pressure=true
    }
}

// Keep the same field of view when the transport controls disappear.
internal fun partnerSpan(home:Boolean,w:Float,h:Float,normalW:Int,normalH:Int):Float {
    if(home)return minOf(w*.92f,h*1.32f)
    val width=if(normalW>0)minOf(w,normalW.toFloat()) else w
    val height=if(normalH>0)minOf(h,normalH.toFloat()) else h
    return minOf(width*1.08f,height*1.14f)
}
