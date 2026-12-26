package app.lingxi

import kotlin.math.*
import kotlin.random.Random

internal fun lockPartner(scene:Scene,zen:Boolean)=zen && scene==Scene.LIFE
internal fun exitBand(y:Float,height:Float)=height>0f && (y<=height*.14f || y>=height*.86f)
internal const val HOLD_MS=240L
internal class PetContact(private val slop:Float){
    var held=false; private set
    var cancelled=false; private set
    var dragging=false; private set
    fun move(elapsed:Long,distance:Float){
        if(cancelled)return
        if(elapsed>=HOLD_MS)held=true
        if(!held && distance>slop*2.5f)cancelled=true
        if(held && distance>slop*.55f)dragging=true
    }
    fun tap()=!cancelled && !held && !dragging
}

internal class TouchSequence {
    private var last=-1000L
    private var px=0f
    private var py=0f
    fun clear(){last=-1000L}
    fun pair(ms:Long,x:Float,y:Float,radius:Float):Boolean{
        val double=ms-last in 35L..360L && hypot(x-px,y-py)<=radius
        last=if(double)-1000L else ms
        px=x;py=y
        return double
    }
}

// Use the same damped release on every refresh rate, independent of the playback clock.
internal class Drift{
    var x=0f;private set
    var y=0f;private set
    private var vx=0f
    private var vy=0f
    fun hold(a:Float,b:Float){x=a;y=b;vx=0f;vy=0f}
    fun release(dt:Float){
        val d=dt.coerceIn(0f,.1f)
        val m=exp(-8f*d)
        val ax=vx+8f*x;val ay=vy+8f*y
        x=(x+ax*d)*m;y=(y+ay*d)*m
        vx=(vx-8f*ax*d)*m;vy=(vy-8f*ay*d)*m
        if(abs(x)+abs(y)<.0001f)hold(0f,0f)
    }
}

// Local clock runs only for playback or an explicit preview. It never drives the palette.
internal class Swim(private val kind:Int,private val random:Random=Random.Default,private val classic:Boolean=false) {
    private val motion=when(kind){0->3;1->4;2->5;6->7;else->kind}
    private var duration=period()
    private var style=0
    private var seconds=0f
    private var blend=0f
    private var active=0f
    private fun period()=when(motion){3->6.7f;4->8.0f;7->5.8f;else->8.3f}+random.nextFloat()*1.2f
    var dx=0f;private set
    var dy=0f;private set
    var bend=0f;private set
    var stroke=0f;private set
    var lean=0f;private set
    var joy=0f;private set
    var wink=0f;private set
    var tilt=0f;private set
    var pressX=0f;private set
    var pressY=0f;private set
    private var age=5f
    private var side=1f
    private var targetX=0f
    private var targetY=0f
    var zoom=1f; private set
    var flourish=false; private set
    private var fromX=0f;private var fromY=0f
    private var fromLean=0f;private var fromZoom=1f
    private var fromJoy=0f;private var fromWink=0f
    private var handBend=0f;private var handStroke=0f
    fun respond(x:Float,y:Float,double:Boolean){
        fromX=pressX;fromY=pressY;fromLean=tilt;fromZoom=zoom
        fromJoy=joy;fromWink=wink
        flourish=double
        age=0f
        side=if(abs(x)<.15f)-side else sign(x)
        targetX=x.coerceIn(-1f,1f)
        targetY=y.coerceIn(-1f,1f)
    }
    fun step(dt:Float,enabled:Boolean,energy:Float){
        val d=dt.coerceIn(0f,.08f)
        blend=(blend+if(enabled)d/1.6f else -d/.56f).coerceIn(0f,1f)
        active+=(energy.coerceIn(0f,1f)-active)*(1-exp(-3f*d))
        if(blend==0f)seconds=0f else seconds+=d*active
        if(seconds>=duration){
            seconds-=duration
            duration=period()
            style=(style+1+random.nextInt(2))%3
        }
        val a=seconds/duration*PI.toFloat()*2f
        val power=blend*blend*(3f-2f*blend)*active
        val crest=(.5f-.5f*cos(a))*power
        val turn=if(style==2)-1f else 1f
        val stride=if(style==1).72f else 1f
        val sweep=power*sin(a)
        val kick=power*sin(2f*a)
        val pitch=power*sin(3f*a)
        when(motion){
            3->{ // bell contracts, jets upwards twice, and coasts down
                dx=.058f*sweep+.028f*turn*crest
                dy=.058f*kick-.042f*crest*stride
                bend=.84f*sweep+.16f*turn*crest
                stroke=.95f*power*sin(2*a+.45f*sin(a))
                lean=.095f*sweep
            }
            4->{
                dx=.055f*sweep+.022f*turn*crest
                dy=-.078f*sweep+.019f*kick
                bend=.94f*sweep-.2f*crest
                stroke=.91f*pitch+.12f*turn*crest
                lean=-.185f*kick+.063f*turn*crest
            }
            7->{ // gathering dive, rising nose, arc and tail follow-through
                dx=-.063f*sweep+.013f*turn*crest
                dy=.068f*kick-.065f*crest*stride
                bend=-.8f*kick+.27f*turn*crest
                stroke=.97f*pitch
                lean=-.37f*kick+.15f*crest
            }
            else->{
                // Upright hovering. Two fin strokes precede each glide.
                dx=.046f*sweep-.016f*turn*crest
                dy=-.068f*sweep+.012f*kick
                bend=.74f*kick+.21f*turn*crest
                stroke=.78f*pitch+.14f*kick
                lean=.082f*kick-.038f*sweep
            }
        }
        if(age>3f){
            tilt=0f;zoom=1f;joy=0f;wink=0f;pressX=0f;pressY=0f;handStroke=0f;handBend=0f
            return
        }
        age+=d
        fun peak(at:Float,width:Float):Float{val u=(age-at)/width;return exp(-u*u)}
        // The touch and swimming layers crossfade in pose space. Second taps pick up
        // the ongoing lean instead of restarting at the neutral pose.
        val u=(age/.21f).coerceIn(0f,1f)
        val blendIn=u*u*(3f-2f*u)
        fun mix(a:Float,b:Float)=a+(b-a)*blendIn
        val tuck=peak(.22f,.17f)
        val glide=peak(.92f,.49f)
        val wake=peak(1.59f,.32f)
        val nuzzle=peak(.49f,.34f)
        val again=peak(1.17f,.34f)
        val sweet=nuzzle+.73f*again
        val turnTo=if(flourish)glide else sweet
        val roll=if(flourish)peak(.62f,.30f)-peak(1.18f,.35f) else nuzzle-.69f*peak(.87f,.24f)+.42f*again
        joy=mix(fromJoy,if(flourish).79f*glide+.44f*wake else sweet)
        wink=mix(fromWink,if(flourish)peak(.23f,.115f)+peak(1.45f,.19f)
            else peak(.49f,.205f)+.94f*peak(1.15f,.16f))
        if(motion==7)wink=mix(fromWink,if(flourish)peak(.19f,.088f)+peak(.53f,.091f) else peak(.48f,.103f))
        var tail=0f;var curl=0f
        var lift=0f;var bank=0f;var drift=0f
        if(flourish){
            // Coil, push off, coast at the apex and settle. The centre leads the fins.
            when(motion){
                3->{
                    lift=.073f*tuck-.162f*peak(.79f,.35f)-.091f*peak(1.43f,.30f)
                    bank=-.28f*roll*side
                    tail=1.06f*sin((age-.25f)*9.7f)*peak(.83f,.75f)
                    curl=-side*1.28f*peak(1.09f,.44f)
                }
                4->{
                    lift=.068f*tuck-.144f*glide+.045f*wake
                    bank=-.48f*roll
                    tail=1.26f*sin((age-.31f)*9f)*peak(.92f,.78f)
                    curl=.88f*roll
                    drift=-.07f*tuck+.055f*peak(1.19f,.45f)
                }
                7->{
                    lift=.088f*tuck-.18f*glide+.067f*wake
                    bank=-.82f*roll
                    tail=1.07f*sin(11f*age)*peak(1.1f,.81f)
                    curl=.91f*roll
                    drift=-.071f*peak(.44f,.32f)+.081f*peak(1.31f,.40f)
                }
                else->{
                    lift=.065f*tuck-.151f*glide+.031f*wake
                    bank=.32f*roll
                    drift=.046f*tuck-.083f*peak(.82f,.42f)
                    tail=1.16f*sin(9.1f*age)*peak(.96f,.80f)
                    curl=1.14f*peak(.43f,.28f)-peak(1.12f,.44f)
                }
            }
        }else{
            lift=-.057f*sweet+.042f*peak(.84f,.22f)
            bank=side*.235f*roll
            tail=.62f*peak(.96f,.66f)*sin(10.3f*age)
            curl=if(motion==5)1.18f*nuzzle-.72f*again else -side*.88f*roll
        }
        if(!classic && !flourish)when(motion){
            3->{ lift=.036f*tuck-.094f*nuzzle-.047f*again;bank*=.44f;tail+=.51f*roll }
            4->{ bank=-.18f*roll;drift=-.043f*nuzzle;lift=-.038f*again;tail=.89f*sin(7f*age)*glide }
            7->{ bank=-.39f*roll;lift=.046f*tuck-.114f*peak(.68f,.33f);drift=.07f*roll;tail+=.41f*again }
            else->{ bank=.22f*side*roll;curl+=.3f*peak(.29f,.2f);tail=.85f*sin(14f*age)*glide }
        }
        if(motion==7){
            // Tail beats ease out as the flipper folds back in.
            tail=(if(flourish)1.1f else .82f)*sin(age*12.1f)*peak(.45f,.44f)
            curl+=.46f*peak(.28f,.17f)-.24f*peak(.61f,.21f)
        }
        val ease=1-exp(-15f*d)
        handStroke+=(tail-handStroke)*ease
        handBend+=(curl-handBend)*ease
        val still=1f-.85f*turnTo
        bend=(bend*still+handBend).coerceIn(-1.22f,1.22f)
        stroke=(stroke*still+handStroke).coerceIn(-1.14f,1.14f)
        tilt=mix(fromLean,bank)
        zoom=mix(fromZoom,if(flourish)1f-.14f*glide-.055f*tuck else 1f+.109f*sweet)
        pressX=mix(fromX,drift+targetX*.109f*turnTo+if(flourish)0f else side*.031f*roll)
        pressY=mix(fromY,lift+targetY*(if(flourish).015f else .071f)*turnTo)
        if(age>2.7f)flourish=false
    }
}

// Fast attacks for transients, much slower changes for the scattered light.
internal class ReefLight {
    var impact=0f;private set
    var bloom=0f;private set
    var glint=0f;private set
    var wave=1f;private set
    var phase=0f;private set
    var touchX=.5f;private set
    var touchY=.5f;private set
    var flash=0f;private set
    fun touch(x:Float,y:Float){
        touchX=x.coerceIn(0f,1f);touchY=y.coerceIn(0f,1f)
        flash=1f
        wave=0f
    }
    private var trigger=false
    fun step(dt:Float,low:Float,mid:Float,high:Float,hit:Float,tap:Float){
        val d=dt.coerceIn(0f,.1f)
        fun smooth(now:Float,demand:Float,rise:Float,fall:Float):Float{
            val to=demand.coerceIn(0f,1f)
            return now+(to-now)*(1f-exp(-d*if(to>now)rise else fall))
        }
        flash*=exp(-4.4f*d)
        if(flash<.001f)flash=0f
        val attack=max(max(tap,flash),hit*.96f+low*.52f)
        val speed=(.72f*mid+.39f*low+.58f*high+.25f*flash).coerceIn(0f,1.6f)
        phase=(phase+d*speed)%(2f*PI.toFloat())
        impact=smooth(impact,attack,29f,5.6f)
        bloom=smooth(bloom,.51f*low+.86f*mid+.29f*high+.65f*max(tap,flash),2.7f,1.8f)
        glint=smooth(glint,high+.25f*hit,13f,4.7f)
        wave=min(1f,wave+d*.91f)
        if(attack>.28f && !trigger && (wave>.43f || tap>.8f))wave=0f
        trigger=attack>.19f
    }
}
