package app.lingxi

import kotlin.math.*

// A streaming estimate for untagged tracks, not an offline integrated LUFS scan.
// Feed dry samples. Use a high shelf + rumble filter, 400 ms windows and a
// relative gate so pauses and fades do not invite makeup gain.
internal class Comfort(rate:Int,private val channels:Int){
    private val weight=Filters(rate,channels,Eq(listOf(
        Band(1682.0,4.0,.707,ShapeEQ.HSC),Band(38.0,0.0,.5,ShapeEQ.HP))),0.0)
    private val hop=max(1,rate/10)
    private val bins=DoubleArray(4)
    private var power=0.0
    private var frames=0
    private var blocks=0
    private var accepted=0
    private var mean=0.0
    private var target=1.0
    private var gain=1.0
    private val down=1-exp(-1.0/(rate*.35))
    private val up=1-exp(-1.0/(rate*2.4))
    private val bypass=1-exp(-1.0/(rate*.045))
    val db get()=20*log10(gain)
    fun process(value:Double,ch:Int,enabled:Boolean):Double{
        if(enabled){
            val y=weight.linear(value.coerceIn(-1.0,1.0),ch)
            power+=y*y
            if(ch==channels-1 && ++frames==hop){
                bins[blocks++ and 3]=power/hop
                power=0.0; frames=0
                val energy=bins.sum()*.25
                if(blocks>=4 && energy>max(.0001,mean*.1)){
                    mean+=(energy-mean)/min(++accepted,100)
                    val level=10*log10(mean)-.691
                    target=10.0.pow((-16.0-level).coerceIn(-7.0,0.0)/20)
                }
            }
        }else target=1.0
        if(ch==0)gain+=(target-gain)*when{!enabled->bypass;gain>target->down;else->up}
        return value*gain
    }
}
