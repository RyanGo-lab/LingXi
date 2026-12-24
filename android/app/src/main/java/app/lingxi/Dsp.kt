package app.lingxi

import kotlin.math.*

enum class ShapeEQ(val label:String){PK("峰值"),LSC("低架"),HSC("高架")}
data class Band(val hz:Double,val gain:Double,val q:Double=1.0,val shape:ShapeEQ=ShapeEQ.PK)
data class Eq(val bands:List<Band> = emptyList(),val preamp:Double=0.0,val limit:Boolean=true,val replay:Int=0,val compress:Boolean=false,
 val room:Double=0.0,val pan:Double=0.0,val width:Double=1.0){
 fun encode()=listOf(preamp,limit,replay,compress,room,pan,width).joinToString(",")+";"+bands.joinToString(";"){listOf(it.hz,it.gain,it.q,it.shape.name).joinToString(",")}
 companion object{
    fun decode(raw:String)=runCatching{
        val rows=raw.split(';')
        val h=rows.first().split(',')
        require(rows.size<=25)
        Eq(rows.drop(1).filter{it.isNotBlank()}.map{r->
            val v=r.split(',')
            Band(v[0].toDouble(),v[1].toDouble(),v[2].toDouble(),
                v.getOrNull(3)?.let{ShapeEQ.valueOf(it)}?:ShapeEQ.PK).also{
                require(it.hz in 9.99..22001.0 && it.gain in -24.0..24.0 && it.q in .099..30.01)
            }
        },h[0].toDouble(),h[1].toBoolean(),h[2].toInt(),h.getOrNull(3).toBoolean(),
            h.getOrNull(4)?.toDouble()?:0.0,h.getOrNull(5)?.toDouble()?:0.0,h.getOrNull(6)?.toDouble()?:1.0).also{
            require(it.room in 0.0..1.0 && it.pan in -1.0..1.0 && it.width in 0.0..1.6)
            require(it.replay in 0..2 && it.preamp in -30.0..12.0)
        }
    }.getOrDefault(Eq())
    fun auto(raw:String):Eq{
        val p=Regex("""(?i)Preamp:\s*([+-]?[\d.]+)""").find(raw)?.groupValues?.get(1)?.toDouble()?:0.0
        val re=Regex("""(?i)ON\s+(PK|LSC|HSC)\s+Fc\s+([\d.]+)\s+Hz\s+Gain\s+([+-]?[\d.]+)\s+dB\s+Q\s+([\d.]+)""")
        val active=raw.lines().filter{it.contains(Regex("""(?i)Filter\s+\d+:\s+ON"""))}
        require(active.size in 1..24 && p in -30.0..12.0)
        return Eq(active.map{line->
            val fields=requireNotNull(re.find(line)).groupValues
            val band=Band(fields[2].toDouble(),fields[3].toDouble(),fields[4].toDouble(),ShapeEQ.valueOf(fields[1].uppercase()))
            require(band.hz in 10.0..22000.0 && band.gain in -24.0..24.0 && band.q in .1..30.0)
            band
        },p)
    }
 }
}
object Studio {
 @Volatile var enabled=false
 @Volatile var active=false
 @Volatile var eq=Eq()
 @Volatile var replayDb=0.0
}
// Normalized second-order sections. Response plot and audio use identical coefficients.
private class Section(b:Band,rate:Int) {
    val b0:Double;val b1:Double;val b2:Double;val a1:Double;val a2:Double
    init {
        val a=10.0.pow(b.gain/40)
        val w=2*PI*min(b.hz,rate*.48)/rate
        val c=cos(w)
        val alpha=sin(w)/(2*b.q)
        if(b.shape==ShapeEQ.PK){
            val norm=1/(1+alpha/a)
            b0=(1+alpha*a)*norm;b1=-2*c*norm;b2=(1-alpha*a)*norm
            a1=b1;a2=(1-alpha/a)*norm
        }else{
            val side=if(b.shape==ShapeEQ.LSC)1.0 else -1.0
            val x=a+1;val y=a-1;val s=2*sqrt(a)*alpha
            val norm=1/(x+side*y*c+s)
            b0=a*(x-side*y*c+s)*norm
            b1=2*a*(side*y-x*c)*norm
            b2=a*(x-side*y*c-s)*norm
            a1=-2*(side*y+x*c)*norm
            a2=(x+side*y*c-s)*norm
        }
    }
}
class Filters(rate:Int,channels:Int,val setting:Eq,replayDb:Double){
 private class Biquad(b:Band,rate:Int,ch:Int){
    val s=Section(b,rate)
    val z1=DoubleArray(ch);val z2=DoubleArray(ch)
    fun apply(v:Double,c:Int):Double{
        val y=s.b0*v+z1[c]
        z1[c]=s.b1*v-s.a1*y+z2[c];z2[c]=s.b2*v-s.a2*y
        return y
    }
 }
 private val filter=setting.bands.filter{it.gain!=0.0}.map{Biquad(it,rate,channels)}.toTypedArray()
 private val gain=10.0.pow((setting.preamp+replayDb).coerceIn(-60.0,24.0)/20)
 private var envelope=0.0
 private var framePeak=0.0
 private var reduction=1.0
 private val last=channels-1
 private val attack=exp(-1.0/(rate*.009))
 private val release=exp(-1.0/(rate*.202))
 fun process(sample:Float,channel:Int):Float=linear(sample,channel).coerceIn(-1f,1f)
 internal fun linear(sample:Float,channel:Int):Float{
    var x=if(sample.isFinite())sample*gain else 0.0
    for(f in filter)x=f.apply(x,channel)
    if(setting.compress){
        framePeak=max(framePeak,abs(x))
        x*=reduction
        if(channel==last){
            val smooth=if(framePeak>envelope)attack else release
            envelope=smooth*envelope+(1-smooth)*framePeak
            reduction=if(envelope>.34)sqrt(.34/envelope) else 1.0
            framePeak=0.0
        }
    }
    return x.toFloat()
 }
}

// Keep filter history during soundstage edits. Advance the blend per PCM frame,
// including when the decoder delivers less than a full ramp in a buffer.
internal class FilterBank(private val rate:Int,private val channels:Int){
    private val frames=(rate*.012).roundToInt().coerceAtLeast(1)
    private var left=0
    private var current:Filters?=null
    private var old:Filters?=null
    private var gain=0.0
    fun configure(eq:Eq,replay:Double){
        val prev=current
        if(prev!=null){
            val a=prev.setting
            if(gain==replay && a.bands==eq.bands && a.preamp==eq.preamp && a.compress==eq.compress)return
            if(left>0)return // Coalesce fast drags until the next decoder buffer.
        }
        gain=replay
        old=prev
        current=Filters(rate,channels,eq,replay)
        left=if(old==null)0 else frames
    }
    fun process(v:Float,ch:Int):Float{
        val x=current!!.linear(v,ch)
        val previous=old?:return x
        val w=left.toFloat()/frames
        val y=previous.linear(v,ch)
        if(ch==channels-1 && --left==0)old=null
        return x+(y-x)*w
    }
}
/** Magnitude of the same biquads used by Filters, before limiting and ReplayGain. */
fun Eq.responseDb(hz:Double,rate:Int):Double{
    require(rate>0 && hz>=0)
    val omega=2*PI*hz/rate
    val x=cos(omega)
    val y=sin(omega)
    fun power(p:Double,q:Double,r:Double)=((p+r)*x+q).pow(2)+((p-r)*y).pow(2)
    return preamp+bands.sumOf{b->
        val s=Section(b,rate)
        val top=power(s.b0,s.b1,s.b2)
        val bottom=power(1.0,s.a1,s.a2)
        10*log10(top.coerceAtLeast(1e-24)/bottom.coerceAtLeast(1e-24))
    }
}
fun Eq.responsePlot(rate:Int=48000):List<Double> =
    List(181){i->responseDb(20.0*1000.0.pow(i/180.0),rate)}
