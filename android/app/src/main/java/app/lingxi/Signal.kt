package app.lingxi

import kotlin.math.*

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
    var energy=0.0
    for(i in 0 until n){
        val j=Integer.reverse(i) ushr 21
        re[j]=samples[i]*window[i]
        im[j]=0.0
        energy+=samples[i]*samples[i]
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
    val rms=sqrt(energy/n).toFloat()
    var sum=0.0
    var weighted=0.0
    if(rms>.0003f) for(i in 1 until n/2){
        val f=i.toDouble()*rate/n
        if(f>20000)break
        val p=(re[i]*re[i]+im[i]*im[i])*16/(n*n)
        weighted+=p*f; sum+=p
        val b=(ln(f/30)/ln(20000.0/30)*96).toInt().coerceIn(0,95)
        bins[b]=max(bins[b],(ln1p(16*sqrt(p))/ln(17.0)).toFloat().coerceAtMost(1f))
    }
    var flux=0f
    var l=0f;var m=0f;var h=0f
    for(i in bins.indices){
        val v=bins[i]
        flux+=max(0f,v-last[i])
        when {i<30->l=max(l,v);i<66->m=max(m,v);else->h=max(h,v)}
    }
    last=bins
    return Spectrum(time,l,m,h,rms,(weighted/(sum+1e-12)).toFloat(),min(1f,flux*.7f),bins)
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
    val f=t.coerceIn(0f,1f)
    for(k in 0..2){
        val shift=16-8*k
        val x=a shr shift and 255
        free[start+k]=(x+((b shr shift and 255)-x)*f)/255f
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
    val change=if(prev==null)0f else abs(s.bass-prev.bass)+abs(s.mid-prev.mid)+abs(s.high-prev.high)+
        1.5f*abs(s.rms-prev.rms)+min(.5f,abs(s.centroid-prev.centroid)/3200f)
    movement=max(movement*exp(-dt*1.4f),((change-.021f)*26).coerceIn(0f,1f))
    if(movement>.02f)travel=(travel+dt*movement*(.167f+.083f*level+.079f*hit))%12f
    paint(s.centroid)
 }
 private fun paint(centroid:Float){
    val energy=bass+mid+high+.0001f
    val detail=(ln1p(centroid/270f)/3.6f).coerceIn(0f,1f)
    fun dye(k:Int,base:Float,delay:Float,bias:Float){
        val at=travel+12f-delay
        val segment=floor(at)
        val u=((at-segment-.20f)/.78f).coerceIn(0f,1f)
        val path=(base+segment+u*u*(3-2*u)+bias+12f)%12f
        val idx=path.toInt()
        pick(k,silk[idx],silk[(idx+1)%12],path-idx)
    }
    // Tail first, then the torso, then the crown. All three regions traverse the entire palette.
    dye(6,5.25f,0f,.42f*(bass/energy-.5f))
    dye(3,2.9f,.23f,.54f*(mid/energy-.4f))
    dye(0,.2f,.46f,.73f*(detail-.45f)+.14f*hit)
    pick(9,0xb2f1ff,0xffdaef,detail+.42f*hit-.3f*bass)
    colorful=true
 }
 fun clear(){
    previous=null;travel=0f;movement=0f
    bins.fill(0f);trail.fill(0f);bass=0f;mid=0f;high=0f;hit=0f;level=0f;phase=0f;lastTheme=-1;fresh=true;clock=0f;colorful=false
 }
 fun step(dt:Float, sample:Spectrum?, loop:Boolean, theme:Int, palettes:List<Theme>, gain:Float){
    if(loop!=mode){clear();mode=loop}
    fun smooth(x:Float,y:Float,s:Float=if(y>x)18f else 7f)=x+(y-x)*(1-exp(-dt*s))
    if(loop)clock=(clock+dt)%72
    val p=clock*PI.toFloat()/3
    fun scale(v:Float?)=((v?:0f)*gain).coerceIn(0f,1f)
    bass=smooth(bass,scale(if(loop).4f+.27f*sin(2*p) else sample?.bass))
    mid=smooth(mid,scale(if(loop).45f+.24f*cos(p) else sample?.mid))
    high=smooth(high,scale(if(loop).26f+.21f*sin(3*p) else sample?.high))
    hit=smooth(hit,scale(if(loop)(.5f+.5f*sin(4*p)).pow(5) else sample?.hit),if((sample?.hit?:0f)>hit)35f else 10f)
    level=smooth(level,scale(if(loop).35f+.3f*bass else ln1p((sample?.rms?:0f)*17)/2.5f))
    for(i in bins.indices){
        bins[i]=smooth(bins[i],scale(if(loop).28f+.22f*sin(p+i*.2f)+.1f*cos(i*.56f-2*p) else sample?.bins?.get(i)))
        trail[i]=smooth(trail[i],bins[i],4f)
    }
    body+=dt*(.27f+1.4f*level+.8f*mid+.9f*hit)
    if(loop){phase=p/2
        if(theme==0){travel=clock/6f;paint(1800f)}
    }
    else if(sample!=null && sample.rms>.0003f){
        if(theme==0 && gain>0f)harmonize(sample,dt)
        phase=smooth(phase,bass*1.45f+mid*2.95f+high*3.65f+level*1.25f+hit*.65f,3.15f)
    }
    val target=if(theme==0 && colorful)free else palettes[theme].rgb
    val still=!loop && theme==0 && colorful && (sample==null || sample.rms<=.0003f)
    for(i in colors.indices){
        colors[i]=when{
            fresh || still && lastTheme!=theme->target[i]
            still->colors[i]
            else->smooth(colors[i],target[i],if(loop)2.6f else 3.25f)
        }
    }
    // A blend of two allowed pigments may cross the excluded yellow/green arc.
    for(k in 0..6 step 3){
        val b=colors[k+2]
        colors[k+1]=min(colors[k+1],b+.45f*max(0f,colors[k]-b))
    }
    lastTheme=theme
    fresh=false
 }
 fun bar(q:Float):Float{
    val i=(q*94).toInt().coerceIn(0,94)
    return min(1f,(.52f*bins[i]+.16f*bins[i+1]+.32f*trail[i]+.17f*hit+.12f*level)*(.8f+.2f*abs(sin(97*q))))
 }
}