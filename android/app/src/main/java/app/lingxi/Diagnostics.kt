package app.lingxi

import android.view.*
import android.os.*

object Diagnostics {
 private var load=FrameLoad()
 private var windowPressure=false
 private var observed=0;private var over=0
 @Volatile var emergency=false
 @Volatile var pressured=false
 @Volatile var frames=0L
 @Volatile var late=0L
 @Volatile var missed=0L
 @Volatile var budget=16.67
 @Volatile var pcm=0L
 @Volatile var matched=0L
 @Volatile var attempts=0L
 @Volatile var level=0f
 @Volatile var last:Spectrum?=null
 @Volatile var peak=0f
 @Volatile var theme=""
 @Volatile var spec="等待播放"
 @Volatile var gl=0L
 @Volatile var glBusy=0L
 @Volatile var layerW=0
 @Volatile var layerH=0
 @Volatile private var motionCount=0L
 @Volatile private var stutters=0L
 @Volatile private var worst=0L
 @Volatile private var motionPeriod=16_666_667L
 fun motion(now:Long,last:Long,period:Long){
    motionPeriod=period
    val dt=now-last
    if(last<=0 || dt !in 1L..500_000_000L)return
    motionCount++
    if(dt>period*3/2)stutters++
    worst=maxOf(worst,dt)
    // The OS window deadline can be 8 ms on a 120 Hz panel even when the
    // animation is paced at 60. Only missed animation slots justify halving it.
    observed++
    if(dt>period*3/2)over++
    if(observed>=120){
        load.sample(over)
        emergency=load.emergency
        pressured=windowPressure || load.pressure
        observed=0;over=0
    }
 }
 private var local=0
 private var slow=0
 fun reset(){observed=0;over=0;windowPressure=false;load=FrameLoad();emergency=false;motionCount=0;stutters=0;glBusy=0;worst=0;frames=0;late=0;missed=0;attempts=0;matched=0;pcm=0;gl=0;pressured=false;local=0;slow=0}
 fun report(position:Long):String{
    val a=last
    return "窗口帧 "+frames+" · 超预算 "+late+" 帧 (%.2f%%)".format(100.0*late/maxOf(1L,frames))+
        "\n最近帧预算 %.2f ms · 丢失统计 %d 帧".format(budget,missed)+
        "\n角色提交 "+gl+" 帧 · "+(if(emergency)"持续高负载" else if(pressured)"背景减载" else "常规")+
        "\n动作目标 %.1f Hz · 长间隔 %d / %d · 最长 %.1f ms".format(1e9/motionPeriod,stutters,motionCount,worst/1e6)+
        "\n角色图层 ${layerW}×$layerH · 忙时跳过 $glBusy 帧"+
        "\n分析窗口 "+pcm+" · 播放时匹配 "+matched+" / "+attempts+
        "\n当前播放头 "+position+" ms · 上次特征 "+(a?.ms?.toString()?:"无")+" ms"+
        "\n低 / 中 / 高  %.3f  %.3f  %.3f".format(a?.bass?:0f,a?.mid?:0f,a?.high?:0f)+
        "\nRMS %.3f · 亮度驱动 %.3f · 侧波峰值 %.3f".format(a?.rms?:0f,level,peak)+
        "\n"+theme+"\n"+spec
 }
 val listener=Window.OnFrameMetricsAvailableListener{window,metrics,dropped->
    val ns=metrics.getMetric(FrameMetrics.TOTAL_DURATION)
    val deadline=if(Build.VERSION.SDK_INT>=31)metrics.getMetric(FrameMetrics.DEADLINE) else 0L
    val limit=if(deadline>0)deadline else (1e9/(window.decorView.display?.refreshRate?:60f)).toLong()
    if(ns>0 && metrics.getMetric(FrameMetrics.FIRST_DRAW_FRAME)==0L){
        frames++;local++;missed+=dropped;budget=limit/1e6
        if(ns>limit){late++;slow++}
        if(local>=120){windowPressure=if(windowPressure)slow>=3 else slow>9;pressured=windowPressure || load.pressure;slow=0;local=0}
    }
 }
}