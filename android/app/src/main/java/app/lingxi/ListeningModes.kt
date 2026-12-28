package app.lingxi

// Stable ids in preferences. Preset names and presentation order can change independently.
internal data class MusicStyle(
    val id:String, val title:String, val hint:String, val gains:List<Double>,
    val trim:Double, val width:Double, val deEss:Float,
    val bass:Double,val treble:Double,val ambience:Double
){
    // The ten bands below contain the residual contour after the shelves.
    private val setting by lazy {
        Eq(eqHz.mapIndexed{i,f->Band(f.toDouble(),gains[i],1.18)},
            preamp=trim,width=width,room=ambience,style=id).withTone().adjust(10,bass).adjust(11,treble)
    }
    fun base()=setting
}

internal val musicStyles=listOf(
    MusicStyle("pop","华语人声","让歌声靠前，保留鼓点，遇到尖锐的齿音会自动收一点。",
        listOf(-1.0,.6,1.0,-.8,-1.1,.5,1.9,.9,-.6,.4),-1.5,.94,.30f,.5,.4,.01),
    MusicStyle("dj","动感 DJ","突出鼓点和低音。外放时把重心移到更容易听见的鼓声。",
        listOf(.2,2.5,1.8,-.6,-1.4,-.4,.7,.8,.9,.1),-2.5,1.07,.10f,1.5,.6,0.0),
    MusicStyle("male","醇厚男声","加强嗓音的厚度，减少低中频的浑浊感。",
        listOf(-2.4,-.8,1.3,.6,-1.6,.3,1.6,.8,-.5,.5),-1.3,.93,.22f,.8,-.4,.02),
    MusicStyle("female","清透女声","让高音和轻声咬字更清晰，柔化突出的嘶声。",
        listOf(-1.0,.5,.6,-1.3,-.6,.8,1.5,1.0,-1.3,.6),-1.4,.95,.39f,-.5,.9,.03),
    MusicStyle("folk","民谣弹唱","保留吉他琴箱的暖意，让拨弦和歌声各有空间。",
        listOf(-1.4,.2,.9,-.4,-.8,.2,1.2,1.3,.2,.2),-1.5,1.01,.22f,.3,.5,.04),
    MusicStyle("instrument","纯音乐","轻微舒展立体声，保留乐器动态，不加强人声。",
        listOf(.1,.4,.2,0.0,-.3,0.0,.1,.2,.5,.3),-.8,1.045,0f,0.0,0.0,0.0)
)
internal val styleBank=musicStyles.associateBy{it.id}
internal val defaultSound=musicStyles.first().base().copy(replay=1)
internal val Eq.musicStyle get()=styleBank[style]

// Keep the processor id on a contour edit. A modified curve is not a stock preset.
internal val Eq.stockStyle get()=musicStyle?.takeIf{it.base().copy(replay=replay)==this}
internal fun Eq.forEditor()=if(style.isEmpty() || graphic())this else copy(style="")
internal fun Eq.selectSound(current:Eq)=if(stockStyle!=null)copy(replay=current.replay) else this

internal enum class Cabinet{ NONE, BLUETOOTH, AURA4 }
internal fun cabinetFor(name:String,bleSpeaker:Boolean=false):Cabinet{
    val key=name.lowercase().filter{it.isLetterOrDigit()}
    return when{
        key=="hkaurastudio4" || key=="harmankardonaurastudio4" -> Cabinet.AURA4
        bleSpeaker -> Cabinet.BLUETOOTH
        else -> Cabinet.NONE
    }
}
internal fun listeningLevel(fraction:Float,last:Level=Level.NORMAL)=when{
    fraction>=.80f || (last==Level.LOUD && fraction>.74f)->Level.LOUD
    fraction<=.32f || (last==Level.SOFT && fraction<.38f)->Level.SOFT
    else->Level.NORMAL
}

internal enum class OutputKind{ UNKNOWN, SPEAKER, HEADPHONES, BLUETOOTH, USB }
internal enum class Level{ SOFT, NORMAL, LOUD }
internal data class ListeningRoute(val kind:OutputKind=OutputKind.UNKNOWN,val level:Level=Level.NORMAL,val correction:HeadphoneEq?=null,
    val cabinet:Cabinet=Cabinet.NONE,val bluetooth:BluetoothTuning?=null){
    val vehicle get()=kind==OutputKind.BLUETOOTH && bluetooth?.use==BluetoothUse.CAR
    val general get()=kind==OutputKind.BLUETOOTH && bluetooth?.use==BluetoothUse.GENERAL && correction==null
    val headphones get()=kind==OutputKind.BLUETOOTH && (bluetooth?.use==BluetoothUse.HEADSET || correction!=null)
    val externalSpeaker get()=kind==OutputKind.BLUETOOTH && cabinet!=Cabinet.NONE
    val headphoneCandidate get()=kind==OutputKind.HEADPHONES || kind==OutputKind.USB ||
        (kind==OutputKind.BLUETOOTH && !externalSpeaker && bluetooth?.allowMatch!=false)
    // Calculate on the rendered chain, but store the trim on the source only.
    fun withHeadroom(eq:Eq,rate:Int):Eq{
        val rendered=tailor(eq)
        val target=rendered.headroom(rate)
        return eq.copy(preamp=(eq.preamp+(target.preamp-rendered.preamp)).coerceIn(-30.0,eq.preamp))
    }
    fun tailor(eq:Eq):Eq{
        val style=eq.musicStyle?:return eq
        if(!eq.graphic())return eq
        val tune=correction?.takeIf{headphoneCandidate}
        fun corrected(base:Eq)=if(tune==null)base else base.copy(bands=base.bands+tune.filters,
            preamp=(base.preamp+tune.trim).coerceAtLeast(-30.0))
        if(style.id=="instrument")return corrected(eq)
        val speaker=kind==OutputKind.SPEAKER
        val dance=style.id=="dj"
        val loud=level==Level.LOUD
        val quiet=level==Level.SOFT
        // Allow more bass weight at low volume. At the top end back off both
        // bass and presence. Never increase player or system volume.
        val reference=style.base()
        val bands=eq.bands.mapIndexed{i,b->
            val g=reference.bands[i].gain
            val adjusted=when{
                speaker && i==0 -> -3.0-style.bass
                speaker && i==1 -> (if(loud)-2.8 else -1.5)-style.bass*.9
                speaker && i==2 -> if(dance){if(loud).8 else 2.6} else minOf(g,if(loud).4 else 1.0)
                speaker && i==3 -> g+if(dance).35 else .25
                speaker && i==7 -> g-.55
                speaker && i==8 -> g-.45
                kind==OutputKind.UNKNOWN -> g
                // No fixed model curve for unspecified Bluetooth sinks. A cabin usually
                // needs less bass compensation than an earphone at the same slider level.
                vehicle && i in 1..2 && quiet -> g+.20
                vehicle && i==3 && !quiet -> g-.35
                general && i in 1..2 && quiet -> g+.35
                general && i==8 && quiet -> g+.15
                (i<=2 || i==10) && loud && g>0 -> g*.58
                i in 1..2 && quiet -> g+.65
                i==8 && quiet -> g+.35
                i in 6..8 && loud && g>0 -> g*.73
                else -> g
            }
            // Route adjustments are offsets. Never erase a user's slider movement.
            b.copy(gain=(b.gain+(adjusted-g)).coerceIn(-24.0,24.0))
        }
        // A second-order filter takes inaudible rumble out of the speaker feed.
        val cut=if(speaker)if(loud)92.0 else 75.0 else if(dance)25.0 else 0.0
        val filters=if(cut>0)bands+Band(cut,0.0,.707,ShapeEQ.HP) else bands
        return corrected(eq.copy(bands=filters,width=if(speaker || externalSpeaker || vehicle)
            (eq.width-maxOf(0.0,reference.width-1.0)).coerceAtLeast(0.0) else eq.width))
    }
}

// Cache the route-dependent plan outside the sample loop. Manual EQ bypasses this layer.
internal class ListeningPlan{
    private var base:Eq?=null
    private var last:ListeningRoute?=null
    private var prepared=Eq()
    fun resolve(eq:Eq,route:ListeningRoute):Eq{
        if(eq!==base || route!=last){
            base=eq;last=route;prepared=route.tailor(eq)
        }
        return prepared
    }
}

// Level- and spectrum-dependent, stereo-linked sibilance control. The detector
// compares energy around 6.8 kHz to broadband energy, then subtracts only the
// excess band. No FFT, allocation or added stream latency.
internal class Sibilance(rate:Int){
    private val w=2.0*kotlin.math.PI*minOf(6500.0,rate*.36)/rate
    private val alpha=kotlin.math.sin(w)/(2*1.25)
    private val b=(alpha/(1+alpha)).toDouble()
    private val a1=(-2*kotlin.math.cos(w)/(1+alpha)).toDouble()
    private val a2=((1-alpha)/(1+alpha)).toDouble()
    private val attack=(1-kotlin.math.exp(-1.0/(.0025*rate))).toDouble()
    private val release=(1-kotlin.math.exp(-1.0/(.058*rate))).toDouble()
    private val window=(1-kotlin.math.exp(-1.0/(.008*rate))).toDouble()
    private var l1=0.0;private var l2=0.0
    private var r1=0.0;private var r2=0.0
    private var full=0.0;private var band=0.0
    var reduction=0.0;private set
    var left64=0.0;private set
    val left get()=left64.toFloat()
    var right64=0.0;private set
    val right get()=right64.toFloat()
    fun process(l:Float,r:Float,strength:Float)=process(l.toDouble(),r.toDouble(),strength.toDouble())
    fun process(l:Double,r:Double,strength:Double){
        val x=b*l+l1;val y=b*r+r1
        l1=l2-a1*x;l2=-b*l-a2*x
        r1=r2-a1*y;r2=-b*r-a2*y
        full+=window*(l*l+r*r-full)
        band+=window*(x*x+y*y-band)
        val excess=((band-.125*full)/(.36*full+.00045)).coerceIn(0.0,1.0)
        // Avoid pulling down quiet air and distant cymbals during rests.
        val audibility=(full/(full+.00028)).coerceIn(0.0,1.0)
        val goal=strength*excess*audibility
        reduction+=(if(goal>reduction)attack else release)*(goal-reduction)
        left64=l-x*reduction;right64=r-y*reduction
    }
}