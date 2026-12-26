package app.lingxi

import kotlin.math.*

// One pool per surface. A released note keeps its own position even while the user drags.
class Liora {
    private val age=FloatArray(32){10f}
    private val startX=FloatArray(32)
    private val startY=FloatArray(32)
    private val weight=FloatArray(32)
    private val bubble=BooleanArray(32)
    val points=FloatArray(32*4)
    var count=0; private set
    private var cursor=0
    private var sustain=0f
    private var until=0f
    private var cooldown=0f
    private var group=0
    private var interval=0f
    private var bubbles=0
    private var breath=0f
    fun greet(double:Boolean){
        bubbles=if(double)8 else 4
        breath=0f
    }
    fun step(delta:Float,l:Lighting,enabled:Boolean,home:Boolean,x:Float,y:Float,
             side:Float,angle:Float,width:Float,height:Float){
        val dt=delta.coerceIn(0f,.08f)
        val energy=if(enabled)l.level else 0f
        val force=(energy*.72f+l.bass*.16f+l.mid*.12f).coerceIn(0f,1f)
        sustain+=(force-sustain)*(1-exp(-dt*2.6f))
        until-=dt;cooldown-=dt;interval-=dt;breath-=dt
        if(energy<.038f){
            group=0;until=0f;sustain=0f
        }else if(cooldown<=0f && sustain>.46f && (l.hit>.16f || force>.61f)){
            group=if(home)6 else 11
            cooldown=3.8f;interval=0f
        }
        fun emit(air:Boolean,strength:Float){
            val i=cursor
            cursor=(cursor+1)%age.size
            val a=if(home)-91f else -155f
            val b=if(home)9f else -121f
            startX[i]=x+(a*cos(angle)-b*sin(angle))*side/640f
            startY[i]=y+(a*sin(angle)+b*cos(angle)-18f)*side/640f
            age[i]=0f;weight[i]=strength;bubble[i]=air
        }
        if(bubbles>0 && breath<=0){bubbles--;breath=.105f;emit(true,1f)}
        if(group>0 && interval<=0f){
            emit(false,1.3f);group--;interval=.064f;until=.55f
        }else if(energy>=.038f && until<=0f && group==0){
            emit(false,.63f+.46f*force)
            until=(1.87f-1.64f*sustain-.37f*l.hit).coerceIn(.30f,1.72f)
        }
        count=0
        val span=min(width,height)
        for(i in age.indices){
            if(age[i]>=3f)continue
            age[i]+=dt
            val seed=sin(i*2.4f)
            val t=age[i]/(2.15f+.32f*seed)
            if(t>=1f)continue
            val air=bubble[i]
            val spread=if(weight[i]>1.2f).146f else .075f
            val left=max(.015f,min(.16f,startX[i]/span-.03f))
            val travel=-left*(1-exp(-6*t))+.036f*t+seed*spread*sin(3.14f*t)+.012f*sin(7*t)
            val margin=max(.008f,startX[i]/span-.052f)
            val px=startX[i]+span*(if(travel<0f)margin*tanh(travel/margin) else travel)
            val py=startY[i]-span*((.28f+.09f*cos(i*1.8f))*t+.024f*sin(4*t))
            val edge=((py/span+.015f)/.12f).coerceIn(0f,1f)
            val f=min(1f,10*t)*(1-t*t)*edge*edge*(3f-2f*edge)
            val j=count++*4
            points[j]=2*px/width-1
            points[j+1]=1-2*py/height
            points[j+2]=span*(if(air).018f else .036f)*weight[i]*(1f+.23f*seed)*(.58f+.42f*f)
            points[j+3]=if(air)-f else f
        }
    }
}
