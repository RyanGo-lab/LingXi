package app.lingxi

import java.nio.*
import kotlin.math.*

// A rational clock avoids per-buffer rounding drift (including 44.1 -> 48 kHz).
// The symmetric filter waits for the next half window. Drain with finish at EOS.
internal class SpeakerRate(val source:Int,private val channels:Int,private val wide:Boolean=false){
    private val bytes=if(wide)8 else 4
    companion object {
        const val output=48000
        fun supported(rate:Int)=when(rate){44100,88200,96000,176400,192000->true;else->false}
        // Keep two immutable polyphase tables. A seek or a new deck reuses them.
        private val tables=linkedMapOf<Int,Array<DoubleArray>>()
        @Synchronized private fun coefficients(rate:Int,radius:Int,phases:Int):Array<DoubleArray>{
            tables.remove(rate)?.let{tables[rate]=it;return it}
            // Keep the CD passband flat through 20 kHz. For decimation,
            // roll off earlier to block folding above the 24 kHz Nyquist limit.
            val cutoff=if(rate==44100).947 else .925*min(1.0,output.toDouble()/rate)
            val taps=SincTable(radius,phases,cutoff).taps
            if(tables.size>=2)tables.remove(tables.keys.first())
            tables[rate]=taps
            return taps
        }
    }
    private fun gcd(a:Int,b:Int):Int=if(b==0)a else gcd(b,a%b)
    private val div=gcd(source,output)
    private val step=source/div
    private val phases=output/div
    private val radius=ceil(64.0*max(1.0,source.toDouble()/output)).toInt()
    private val length=radius*2
    private val coeff=coefficients(source,radius,phases)
    private var ended=false
    private val history=Array(channels){DoubleArray(length*2)}
    private var cursor=0
    private var read=0L
    private var next=0L
    private var scratch=ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
    val delayUs get()=if(ended)0L else (read*phases-next)*1_000_000L/(source.toLong()*phases)
    fun clear(){
        read=0;next=0;cursor=0;ended=false
        for(a in history)a.fill(0.0)
    }
    fun run(data:ByteBuffer?,finish:Boolean=false):ByteBuffer{
        if(ended){
            check(data==null || !data.hasRemaining())
            scratch.clear();scratch.limit(0)
            return scratch
        }
        val frames=(data?.remaining()?:0)/(channels*bytes)
        val cap=((frames+radius+3)*phases/step+4)*channels*bytes
        if(scratch.capacity()<cap)scratch=ByteBuffer.allocateDirect(max(65536,cap)).order(ByteOrder.nativeOrder())
        scratch.clear()
        val stop=read+frames
        val total=frames+if(finish)radius else 0
        for(i in 0 until total){
            for(ch in 0 until channels){
                val v=if(i>=frames)0.0 else if(wide)data!!.double else data!!.float.toDouble()
                history[ch][cursor]=v
                history[ch][cursor+length]=v
            }
            if(++cursor==length)cursor=0
            while(next/phases+radius<=read && next<stop*phases){
                val kernel=coeff[(next%phases).toInt()]
                for(ch in 0 until channels){
                    val h=history[ch]
                    var sum=0.0
                    if(phases==1){
                        // Integer downsampling: the zero-phase endpoint is zero,
                        // and the remaining taps mirror around radius - 1.
                        val mid=cursor+radius-1
                        sum=kernel[radius-1]*h[mid]
                        for(j in 1 until radius)sum+=kernel[radius-1-j]*(h[mid-j]+h[mid+j])
                    }else{
                        var j=0
                        while(j<length){
                            sum+=kernel[j]*h[cursor+j]+kernel[j+1]*h[cursor+j+1]
                            j+=2
                        }
                    }
                    if(wide)scratch.putDouble(sum) else scratch.putFloat(sum.toFloat())
                }
                next+=step
            }
            read++
        }
        ended=finish
        scratch.flip()
        return scratch
    }
}
