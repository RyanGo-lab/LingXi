package app.lingxi

import kotlin.math.*

private fun finite(v:Float,fallback:Float=0f)=if(v.isFinite())v else fallback
private fun clamp01(v:Float)=if(v.isFinite())v.coerceIn(0f,1f) else 0f

data class Spectrum(val ms: Long = 0, val bass: Float=0f, val mid: Float=0f, val high: Float=0f,
 val rms: Float=0f, val centroid: Float=0f, val hit: Float=0f, val bins: FloatArray=FloatArray(96))

class Analyzer {
 private val n=2048
 private val re=DoubleArray(n)
 private val im=DoubleArray(n)
 private val window=DoubleArray(n){.5-.5*cos(2*PI*it/n)}
 private val cosines=DoubleArray(n/2){cos(2*PI*it/n)}
 private val sines=DoubleArray(n/2){-sin(2*PI*it/n)}
 private var last=FloatArray(96)
 fun reset(){last.fill(0f)}
 fun analyze(samples:FloatArray, rate:Int, time:Long):Spectrum {
    if(rate<=0 || samples.size<n){
        last.fill(0f)
        return Spectrum(time)
    }
    var energy=0.0
    for(i in 0 until n){
        val j=Integer.reverse(i) ushr 21
        val raw=samples[i]
        val sample=if(raw.isFinite())raw.toDouble() else 0.0
        re[j]=sample*window[i]
        im[j]=0.0
        energy+=sample*sample
    }
    var s=1
    while(s<n){
        for(i in 0 until n step 2*s) for(j in 0 until s){
            val k=i+j
            val a=k+s
            val b=j*(n/(2*s))
            val x=re[a]*cosines[b]-im[a]*sines[b]
            val y=re[a]*sines[b]+im[a]*cosines[b]
            re[a]=re[k]-x; im[a]=im[k]-y
            re[k]+=x; im[k]+=y
        }
        s*=2
    }
    val bins=FloatArray(96)
    val rms=finite(if(energy.isFinite() && energy>=0.0)sqrt(energy/n).toFloat() else 0f).coerceAtLeast(0f)
    var sum=0.0
    var weighted=0.0
    if(rms>.0003f) for(i in 1 until n/2){
        val f=i.toDouble()*rate/n
        if(f>20000)break
        val p=(re[i]*re[i]+im[i]*im[i])*16/(n*n)
        if(!p.isFinite() || p<0.0)continue
        weighted+=p*f; sum+=p
        val b=(ln(f/30)/ln(20000.0/30)*96).toInt().coerceIn(0,95)
        bins[b]=max(bins[b],clamp01((ln1p(16*sqrt(p))/ln(17.0)).toFloat()))
    }
    var flux=0f
    var l=0f;var m=0f;var h=0f
    for(i in bins.indices){
        val v=clamp01(bins[i])
        bins[i]=v
        flux+=max(0f,v-clamp01(last[i]))
        when {i<30->l=max(l,v);i<66->m=max(m,v);else->h=max(h,v)}
    }
    last=bins
    val centroid=if(sum.isFinite() && sum>0.0 && weighted.isFinite())
        finite((weighted/(sum+1e-12)).toFloat()).coerceAtLeast(0f) else 0f
    return Spectrum(time,clamp01(l),clamp01(m),clamp01(h),rms,centroid,clamp01(flux*.7f),bins)
 }
}

data class Theme(val name:String,val rgb:FloatArray)
class Lighting {
 private val trail=FloatArray(96)
 private val bins=FloatArray(96)
 val colors=FloatArray(12)
 var bass=0f;var mid=0f;var high=0f;var hit=0f;var level=0f;var phase=0f
 var clock=0f;var body=0f
 private var fresh=true
 private var lastTheme=-1
 private var mode=false
 private val free=FloatArray(12)
 private var colorful=false
 private fun pick(start:Int,a:Int,b:Int,t:Float){
    val f=clamp01(t)
    for(k in 0..2){
        val shift=16-8*k
        val x=a shr shift and 255
        free[start+k]=clamp01((x+((b shr shift and 255)-x)*f)/255f)
    }
 }
 // A changing spectrum advances the wave. Constant tones, silence and pause cannot run it.
 private val silk=intArrayOf(0x12deff,0x238bff,0x514eff,0x9b44ff,0xe748cd,0xff477d,
    0xff594e,0xff9a59,0xff8ebb,0xba86ff,0x7fafff,0x42dbff)
 private var travel=0f
 private var movement=0f
 private var previous:Spectrum?=null
 private fun harmonize(s:Spectrum,dt:Float){
    val prev=previous
    previous=s
    val sb=clamp01(s.bass);val sm=clamp01(s.mid);val sh=clamp01(s.high)
    val sr=finite(s.rms).coerceAtLeast(0f);val sc=finite(s.centroid).coerceAtLeast(0f)
    val change=if(prev==null)0f else abs(sb-clamp01(prev.bass))+abs(sm-clamp01(prev.mid))+abs(sh-clamp01(prev.high))+
        1.5f*abs(sr-finite(prev.rms).coerceAtLeast(0f))+min(.5f,abs(sc-finite(prev.centroid).coerceAtLeast(0f))/3200f)
    val decay=finite(movement)*exp(-dt*1.4f)
    movement=clamp01(max(finite(decay),clamp01((finite(change)-.021f)*26)))
    if(movement>.02f){
        val next=finite(travel)+dt*movement*(.167f+.083f*clamp01(level)+.079f*clamp01(hit))
        travel=if(next.isFinite())((next%12f)+12f)%12f else finite(travel)
    }
    paint(sc)
 }
 private fun paint(centroid:Float){
    val safeBass=clamp01(bass);val safeMid=clamp01(mid);val safeHigh=clamp01(high);val safeHit=clamp01(hit)
    val energy=safeBass+safeMid+safeHigh+.0001f
    val detail=clamp01(ln1p(finite(centroid).coerceAtLeast(0f)/270f)/3.6f)
    fun dye(k:Int,base:Float,delay:Float,bias:Float){
        val at=finite(travel)+12f-delay
        val segment=floor(at)
        val u=clamp01((at-segment-.20f)/.78f)
        val raw=base+segment+u*u*(3-2*u)+finite(bias)
        val path=if(raw.isFinite())((raw%12f)+12f)%12f else 0f
        val idx=path.toInt().coerceIn(0,11)
        pick(k,silk[idx],silk[(idx+1)%12],path-idx)
    }
    // Tail first, then the torso, then the crown. All three regions traverse the entire palette.
    dye(6,5.25f,0f,.42f*(safeBass/energy-.5f))
    dye(3,2.9f,.23f,.54f*(safeMid/energy-.4f))
    dye(0,.2f,.46f,.73f*(detail-.45f)+.14f*safeHit)
    pick(9,0xb2f1ff,0xffdaef,detail+.42f*safeHit-.3f*safeBass)
    colorful=true
 }
 fun clear(){
    previous=null;travel=0f;movement=0f
    bins.fill(0f);trail.fill(0f);bass=0f;mid=0f;high=0f;hit=0f;level=0f;phase=0f;lastTheme=-1;fresh=true;clock=0f;colorful=false
 }
 fun step(dt:Float, sample:Spectrum?, loop:Boolean, theme:Int, palettes:List<Theme>, gain:Float){
    if(loop!=mode){clear();mode=loop}
    val safeDt=if(dt.isFinite())dt.coerceIn(0f,.25f) else 0f
    val safeGain=if(gain.isFinite())gain.coerceAtLeast(0f) else 0f
    fun smooth(x:Float,y:Float,s:Float=if(y>x)18f else 7f):Float{
        val sx=finite(x)
        val sy=finite(y,sx)
        val rate=if(s.isFinite() && s>=0f)s else 18f
        return finite(sx+(sy-sx)*clamp01(1f-exp(-safeDt*rate)),sx)
    }
    if(loop)clock=((finite(clock)+safeDt)%72f+72f)%72f
    val p=finite(clock)*PI.toFloat()/3
    fun scale(v:Float?)=if(v!=null && v.isFinite())clamp01(v*safeGain) else 0f
    val sampleRms=sample?.rms?.takeIf{it.isFinite() && it>=0f}?:0f
    val sampleHit=sample?.hit?.takeIf{it.isFinite()}?:0f
    bass=clamp01(smooth(bass,scale(if(loop).4f+.27f*sin(2*p) else sample?.bass)))
    mid=clamp01(smooth(mid,scale(if(loop).45f+.24f*cos(p) else sample?.mid)))
    high=clamp01(smooth(high,scale(if(loop).26f+.21f*sin(3*p) else sample?.high)))
    hit=clamp01(smooth(hit,scale(if(loop)(.5f+.5f*sin(4*p)).pow(5) else sample?.hit),if(sampleHit>finite(hit))35f else 10f))
    level=clamp01(smooth(level,scale(if(loop).35f+.3f*bass else ln1p(sampleRms*17f)/2.5f)))
    for(i in bins.indices){
        bins[i]=clamp01(smooth(bins[i],scale(if(loop).28f+.22f*sin(p+i*.2f)+.1f*cos(i*.56f-2*p) else sample?.bins?.getOrNull(i))))
        trail[i]=clamp01(smooth(trail[i],bins[i],4f))
    }
    body=finite(finite(body)+safeDt*(.27f+1.4f*level+.8f*mid+.9f*hit),finite(body))
    if(loop){phase=finite(p/2)
        if(theme==0){travel=((finite(clock)/6f)%12f+12f)%12f;paint(1800f)}
    }
    else if(sample!=null && sampleRms>.0003f){
        if(theme==0 && safeGain>0f)harmonize(sample,safeDt)
        phase=finite(smooth(phase,bass*1.45f+mid*2.95f+high*3.65f+level*1.25f+hit*.65f,3.15f),finite(phase))
    }
    val safeTheme=if(palettes.isNotEmpty())theme.coerceIn(0,palettes.lastIndex) else 0
    val target=if(theme==0 && colorful)free else palettes.getOrNull(safeTheme)?.rgb?:free
    val still=!loop && theme==0 && colorful && (sample==null || sampleRms<=.0003f)
    for(i in colors.indices){
        val dst=clamp01(target.getOrNull(i)?:0f)
        colors[i]=clamp01(when{
            fresh || still && lastTheme!=theme->dst
            still->finite(colors[i],dst)
            else->smooth(colors[i],dst,if(loop)2.6f else 3.25f)
        })
    }
    // A blend of two allowed pigments may cross the excluded yellow/green arc.
    for(k in 0..6 step 3){
        val b=colors[k+2]
        colors[k+1]=clamp01(min(colors[k+1],b+.45f*max(0f,colors[k]-b)))
    }
    lastTheme=theme
    fresh=false
 }
 fun bar(q:Float):Float{
    val sq=clamp01(q)
    val i=(sq*94).toInt().coerceIn(0,94)
    return clamp01((.52f*clamp01(bins[i])+.16f*clamp01(bins[i+1])+.32f*clamp01(trail[i])+.17f*clamp01(hit)+.12f*clamp01(level))*(.8f+.2f*abs(sin(97*sq))))
 }
}