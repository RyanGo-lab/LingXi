package app.lingxi

import kotlin.math.*

enum class ShapeEQ(val label:String){PK("峰值"),LSC("低架"),HSC("高架"),HP("高通"),LP("低通"),BP("带通");
 val hasGain get()=ordinal<=HSC.ordinal
}
data class Band(val hz:Double,val gain:Double,val q:Double=1.0,val shape:ShapeEQ=ShapeEQ.PK,val channel:Int=0)
data class Eq(val bands:List<Band> = emptyList(),val preamp:Double=0.0,val limit:Boolean=true,val replay:Int=0,val compress:Boolean=false,
 val room:Double=0.0,val pan:Double=0.0,val width:Double=1.0,val style:String=""){
 fun encode()=listOf(preamp,limit,replay,compress,room,pan,width,style).joinToString(",")+";"+bands.joinToString(";"){listOf(it.hz,it.gain,it.q,it.shape.name,it.channel).joinToString(",")}
 companion object{
    fun decode(raw:String)=runCatching{
        val rows=raw.split(';')
        val h=rows.first().split(',')
        require(rows.size<=65)
        Eq(rows.drop(1).filter{it.isNotBlank()}.map{r->
            val v=r.split(',')
            Band(v[0].toDouble(),v[1].toDouble(),v[2].toDouble(),
                v.getOrNull(3)?.let{ShapeEQ.valueOf(it)}?:ShapeEQ.PK,v.getOrNull(4)?.toInt()?:0).also{
                require(it.channel in 0..2 && it.hz in 9.99..22001.0 && it.gain in -24.0..24.0 && it.q in .099..30.01)
            }
        },h[0].toDouble(),h[1].toBoolean(),h[2].toInt(),h.getOrNull(3).toBoolean(),
            h.getOrNull(4)?.toDouble()?:0.0,h.getOrNull(5)?.toDouble()?:0.0,h.getOrNull(6)?.toDouble()?:1.0,
            h.getOrNull(7)?.takeIf{it in styleBank}.orEmpty()).also{
            require(it.room in 0.0..1.0 && it.pan in -1.0..1.0 && it.width in 0.0..1.6)
            require(it.replay in 0..2 && it.preamp in -30.0..12.0)
        }
    }.getOrDefault(Eq())
    fun auto(raw:String):Eq{
        val p=Regex("""(?i)Preamp:\s*([+-]?[\d.]+)""").find(raw)?.groupValues?.get(1)?.toDouble()?:0.0
        val re=Regex("""(?i)ON\s+(PK|LSC|HSC|LS|HS|HPQ?|LPQ?|BP)\s+Fc\s+([\d.]+)\s+Hz(?:\s+Gain\s+([+-]?[\d.]+)\s+dB)?\s+Q\s+([\d.]+)""")
        val active=raw.lines().filter{it.contains(Regex("""(?i)Filter\s+\d+:\s+ON"""))}
        require(active.size in 1..64 && p in -30.0..12.0)
        return Eq(active.map{line->
            val fields=requireNotNull(re.find(line)).groupValues
            val type=when(val name=fields[1].uppercase()){
                "LS"->ShapeEQ.LSC;"HS"->ShapeEQ.HSC;"HPQ"->ShapeEQ.HP;"LPQ"->ShapeEQ.LP
                else->ShapeEQ.valueOf(name)
            }
            val band=Band(fields[2].toDouble(),if(type.hasGain)fields[3].toDouble() else 0.0,fields[4].toDouble(),type)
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
 @Volatile internal var measured:Measured?=null
 @Volatile var fallback=false
 @Volatile var songEpoch=0
 @Volatile var overlap=false
}
// Normalized second-order sections. Response plot and audio use identical coefficients.
private class Section(b:Band,rate:Int) {
    val b0:Double;val b1:Double;val b2:Double;val a1:Double;val a2:Double
    init {
        val a=10.0.pow(b.gain/40)
        val w=2*PI*min(b.hz,rate*.48)/rate
        val c=cos(w)
        val alpha=sin(w)/(2*b.q)
        if(!b.shape.hasGain){
            val norm=1/(1+alpha)
            val pass=b.shape==ShapeEQ.BP
            val high=b.shape==ShapeEQ.HP
            b0=norm*when{pass->alpha;high->(1+c)*.5;else->(1-c)*.5}
            b1=when{pass->0.0;high->-2*b0;else->2*b0}
            b2=if(pass)-b0 else b0
            a1=-2*c*norm;a2=(1-alpha)*norm
        }else if(b.shape==ShapeEQ.PK){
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
    val route=b.channel
    val s=Section(b,rate)
    val z1=DoubleArray(ch);val z2=DoubleArray(ch)
    fun apply(v:Double,c:Int):Double{
        if(route!=0 && c+1!=route)return v
        val y=s.b0*v+z1[c]
        z1[c]=s.b1*v-s.a1*y+z2[c];z2[c]=s.b2*v-s.a2*y
        return y
    }
 }
 private val filter=setting.bands.filter{!it.shape.hasGain || it.gain!=0.0}.map{Biquad(it,rate,channels)}.toTypedArray()
 private val gain=10.0.pow((setting.preamp+replayDb).coerceIn(-60.0,24.0)/20)
 private var envelope=0.0
 private var framePeak=0.0
 private var reduction=1.0
 private val last=channels-1
 private val attack=exp(-1.0/(rate*.009))
 private val release=exp(-1.0/(rate*.202))
 fun process(sample:Float,channel:Int):Float=linear(sample,channel).coerceIn(-1f,1f)
 internal fun linear(sample:Float,channel:Int):Float=linear(sample.toDouble(),channel).toFloat()
 internal fun linear(sample:Double,channel:Int):Double{
    var x=if(sample.isFinite())sample*gain else 0.0
    for(f in filter)x=f.apply(x,channel)
    if(setting.compress){
        framePeak=max(framePeak,abs(x))
        x*=reduction
        if(channel==last){
            val smooth=if(framePeak>envelope)attack else release
            envelope=smooth*envelope+(1-smooth)*framePeak
            // Soft knee, continuous slope at both ends. Same reduction for L/R.
            val over=envelope-.34
            val excess=when{
                over<=-.08->0.0
                over>=.08->over
                else->(over+.08)*(over+.08)/.32
            }
            reduction=sqrt(.34/(.34+excess))
            framePeak=0.0
        }
    }
    return x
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
    fun process(v:Float,ch:Int):Float=process(v.toDouble(),ch)
    fun process(v:Double,ch:Int):Float=precise(v,ch).toFloat()
    fun precise(v:Double,ch:Int):Double{
        val x=current!!.linear(v,ch)
        val previous=old?:return x
        val w=left.toDouble()/frames
        val y=previous.linear(v,ch)
        if(ch==channels-1 && --left==0)old=null
        return x+(y-x)*w
    }
}
/** Magnitude of the same biquads used by Filters, before limiting and ReplayGain. */
private class Magnitude(eq:Eq,private val rate:Int){
    private val bands=eq.bands
    private val sections=Array(bands.size){Section(bands[it],rate)}
    private val trim=eq.preamp
    private val split=bands.any{it.channel!=0}
    fun at(hz:Double,channel:Int):Double{
        val omega=2*PI*hz/rate
        val x=cos(omega)
        val y=sin(omega)
        fun power(p:Double,q:Double,r:Double)=((p+r)*x+q).pow(2)+((p-r)*y).pow(2)
        var db=trim
        for(i in sections.indices){
            val side=bands[i].channel
            if(side!=0 && side!=channel)continue
            val s=sections[i]
            val top=power(s.b0,s.b1,s.b2)
            val bottom=power(1.0,s.a1,s.a2)
            db+=10*log10(top.coerceAtLeast(1e-24)/bottom.coerceAtLeast(1e-24))
        }
        return db
    }
    fun peak(hz:Double):Double{
        val left=at(hz,1)
        return if(split)max(left,at(hz,2)) else left
    }
}
fun Eq.responseDb(hz:Double,rate:Int,channel:Int=1):Double{
    require(rate>0 && hz>=0)
    return Magnitude(this,rate).at(hz,channel)
}
fun Eq.responsePlot(rate:Int=48000):List<Double>{
    val response=Magnitude(this,rate)
    return List(181){i->response.peak(min(20.0*1000.0.pow(i/180.0),rate*.499))}
}

// Include the actual node frequencies so even a Q=30 boost between grid points is counted.
internal fun Eq.headroom(rate:Int,margin:Double=1.0):Eq{
    val neutral=Magnitude(copy(preamp=0.0),rate)
    var top=0.0
    fun measure(hz:Double){
        top=max(top,neutral.peak(hz))
    }
    for(i in 0..640)measure(10.0*(rate*.0499).pow(i/640.0))
    bands.forEach{measure(min(it.hz,rate*.48))}
    return copy(preamp=min(preamp,if(top>.01)-ceil((top+margin)*10)/10 else 0.0).coerceAtLeast(-30.0))
}
