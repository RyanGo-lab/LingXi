package app.lingxi

import kotlin.math.*

// Three complementary bands. Subtract only the controlled excess, so a flat
// envelope reconstructs the original samples without a crossover phase shift.
internal class AdaptiveBands(rate:Int){
    private class Split(rate:Int,hz:Double){
        private val k=tan(PI*min(hz,rate*.39)/rate).let{(it/(1+it)).toDouble()}
        private var z=0.0
        fun low(x:Double):Double{
            val d=k*(x-z)
            val y=z+d
            z=y+d
            return y
        }
    }
    private class Detector(rate:Int,attack:Double,release:Double){
        val up=(1-exp(-1.0/(rate*attack))).toDouble()
        val down=(1-exp(-1.0/(rate*release))).toDouble()
        var power=0.0
        fun advance(l:Double,r:Double){
            val p=max(l*l,r*r)
            power+=(p-power)*(if(p>power)up else down)
        }
        fun over(knee:Double):Double=if(power<=knee)0.0 else (power-knee)/(power+knee)
    }
    private val bassL=Split(rate,155.0); private val bassR=Split(rate,155.0)
    private val airL=Split(rate,4100.0);private val airR=Split(rate,4100.0)
    private val bodyL=Split(rate,410.0);private val bodyR=Split(rate,410.0)
    private val bass=Detector(rate,.009,.150)
    private val mid=Detector(rate,.018,.175)
    private val air=Detector(rate,.004,.090)
    private val lowMid=Detector(rate,.021,.160)
    private val smooth=(1-exp(-1.0/(rate*.008))).toDouble()
    private var bassCut=0.0; private var midCut=0.0; private var airCut=0.0
    private var mask=0.0;private var narrow=0.0
    // A sustained bass line and a short kick need different handling on a cabinet.
    private val sustain=Detector(rate,.115,.26)
    private var bodyGuard=0.0
    private val voice=Detector(rate,.011,.120)
    private val sides=Detector(rate,.011,.120)
    private var warmth=0.0
    private var lift=0.0
    private var protectAttack=false
    private var threshold=.12
    private var depth=0.0
    private var lowKnee=.1;private var strength=0.0
    private var focus=0.0;private var centre=0.0;private var treble=0.0
    var left64=0.0;private set
    val left get()=left64.toFloat()
    var right64=0.0;private set
    val right get()=right64.toFloat()
    fun configure(id:String,route:ListeningRoute){
        val speaker=route.kind==OutputKind.SPEAKER
        val loud=route.level==Level.LOUD
        val soft=route.level==Level.SOFT
        val vocal=id=="pop" || id=="male" || id=="female" || id=="folk"
        lowKnee=when{speaker && loud->.035;speaker->.075;loud->.115;else->.18}
        strength=when{soft->.065;speaker && loud->.36;speaker->.24;else->.15}
        focus=if(vocal)if(id=="male").085 else .135 else 0.0
        centre=if(speaker).76 else if(id=="dj").46 else .28
        lift=if(!vocal || loud || speaker)0.0 else if(id=="male").072 else .042
        protectAttack=id=="dj" && !speaker && !loud
        val cabinet=route.externalSpeaker || route.vehicle
        threshold=if(loud).055 else .105
        depth=when{
            soft -> 0.0
            route.vehicle -> if(loud).16 else .105
            route.headphones -> if(loud).052 else if(id=="dj").036 else .027
            route.general -> if(loud).075 else .045
            !cabinet -> 0.0
            route.cabinet==Cabinet.AURA4 -> if(loud).19 else .115
            else -> if(loud).13 else .08
        }
        if(cabinet)centre=if(route.vehicle).62 else .54
        if(route.vehicle && vocal)focus+=.035
        if(route.headphones){
            centre=if(id=="dj").26 else .12
            // Let the kick pass. Only trim bass sustained above the vocal band.
            threshold=if(loud).055 else .100
            if(vocal)focus+=.018
        }
        treble=if(loud || speaker).20 else .11
    }
    fun process(l:Float,r:Float)=process(l.toDouble(),r.toDouble())
    fun process(l:Double,r:Double){
        val bl=bassL.low(l);val br=bassR.low(r)
        val hl=l-airL.low(l);val hr=r-airR.low(r)
        val ml=l-bl-hl;val mr=r-br-hr
        val boxL=bodyL.low(l)-bl;val boxR=bodyR.low(r)-br
        bass.advance(bl,br);mid.advance(ml,mr);air.advance(hl,hr);lowMid.advance(boxL,boxR)
        sustain.advance(bl,br)
        // Back off only persistent, dominant bass. Shared envelope preserves L/R balance.
        bodyGuard+=smooth*(depth*sustain.over(threshold+.55*mid.power)-bodyGuard)
        // Sustain detector lags a kick. Give just the onset a little more room.
        val hit=if(protectAttack)((bass.power-sustain.power*2)/(.06+bass.power)).coerceIn(0.0,1.0) else 0.0
        bassCut+=smooth*(strength*(1-.55*hit)*bass.over(lowKnee)+bodyGuard-bassCut)
        midCut+=smooth*(.11*mid.over(.195)-midCut)
        airCut+=smooth*(treble*air.over(.043)-airCut)
        // Ease low-mid masking only when it dominates the presence band.
        mask+=smooth*(focus*lowMid.over(.012+.22*mid.power)-mask)
        // Gently restore a weak low midrange only on centre-dominant material.
        // Never add side energy or lift bass-dominated and very quiet passages.
        val centreMid=(ml+mr)*.5
        val sideMid=(ml-mr)*.5
        voice.advance(centreMid,centreMid);sides.advance(sideMid,sideMid)
        val dry=voice.power
        val missing=((dry*.26-lowMid.power-sides.power-.45*bass.power)/(.26*dry+.001)).coerceIn(0.0,1.0)
        warmth+=smooth*(lift*missing-warmth)
        val fill=(boxL+boxR)*.5*warmth
        narrow+=smooth*(centre-narrow)
        val side=(bl-br)*.5*narrow*(1.0-bassCut)
        left64=l-bl*bassCut-ml*midCut-hl*airCut-boxL*mask-side+fill
        right64=r-br*bassCut-mr*midCut-hr*airCut-boxR*mask+side+fill
    }
}
