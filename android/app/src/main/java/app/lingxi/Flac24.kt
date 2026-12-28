package app.lingxi

import java.nio.ByteBuffer

/** RFC 9639 frame reader for Media3's already demuxed 12/20/24-bit FLAC packets.
 * Restrict to 1/2 channels. 32-bit side reconstruction uses Long prediction.
 * The frame is not handed to the sink until its checksum and length are valid.
 */
internal class Flac24(private val channels:Int,private val rate:Int,private val depth:Int=24,private val maxFrames:Int=65535){
    init { require(channels in 1..2 && rate in 1..655350 && depth in setOf(12,20,24) && maxFrames in 1..65535) }
    private val data=Array(channels){IntArray(maxFrames)}
    private val coef=IntArray(32)
    private lateinit var src:ByteBuffer
    private var cache=0L
    private var left=0
    private fun read(n:Int):Int{
        while(left<n){
            cache=(cache shl 8) or (src.get().toLong() and 255)
            left+=8
        }
        left-=n
        return ((cache ushr left) and ((1L shl n)-1)).toInt()
    }
    private fun signed(n:Int):Int{
        val k=32-n
        return (read(n) shl k) shr k
    }
    private fun unary():Int{
        var zeros=0
        while(true){
            if(left==0){cache=src.get().toLong() and 255;left=8}
            val leading=Integer.numberOfLeadingZeros(cache.toInt() shl (32-left))
            if(leading<left){left-=leading+1;return zeros+leading}
            zeros+=left;left=0
        }
    }
    private fun residual(x:IntArray,count:Int,order:Int){
        val bits=4+read(2)
        require(bits<=5)
        val parts=1 shl read(4)
        val part=count/parts
        require(part*parts==count && part>=order)
        var i=order
        for(p in 1..parts){
            val rice=read(bits)
            if(rice==(1 shl bits)-1){
                val width=read(5)
                while(i<p*part)x[i++]=if(width==0)0 else signed(width)
            }else{
                while(i<p*part){
                    val q=unary()
                    require(q.toLong() shl rice <= 0xffffffffL)
                    val z=(q shl rice) or read(rice)
                    x[i++]=(z ushr 1) xor -(z and 1)
                }
            }
        }
    }
    private fun sub(x:IntArray,count:Int,bits:Int){
        require(read(1)==0)
        val type=read(6)
        val wasted=if(read(1)==0)0 else unary()+1
        val width=bits-wasted
        require(width in 1..25)
        when(type){
            0->x.fill(signed(width),0,count)
            1->for(i in 0 until count)x[i]=signed(width)
            in 8..12,in 32..63->{
                val order=if(type<32)type-8 else type-31
                require(order<=count)
                for(i in 0 until order)x[i]=signed(width)
                var shift=0
                if(type<32)fixed[order].copyInto(coef)
                else{
                    val precision=read(4)+1
                    shift=signed(5)
                    require(precision<=15 && shift>=0)
                    for(i in 0 until order)coef[i]=signed(precision)
                }
                residual(x,count,order)
                for(i in order until count){
                    var value=0L
                    for(j in 0 until order)value+=coef[j].toLong()*x[i-j-1]
                    val sample=(value shr shift)+x[i]
                    require(sample in -(1L shl (width-1)) until (1L shl (width-1)))
                    x[i]=sample.toInt()
                }
            }
            else->error("reserved subframe")
        }
        if(wasted>0)for(i in 0 until count)x[i]=x[i] shl wasted
    }
    private fun put(out:ByteBuffer,sample:Int){
        val v=sample shl (24-depth)
        require(v in -8388608..8388607)
        out.put(v.toByte()).put((v shr 8).toByte()).put((v shr 16).toByte())
    }
    fun frame(input:ByteBuffer,out:ByteBuffer):Int{
        require(input.remaining() in 8..16777215)
        src=input;left=0;cache=0
        val start=input.position()
        require(read(15)==0x7ffc)
        read(1)
        val block=read(4)
        val sr=read(4)
        val mode=read(4)
        require(if(channels==1)mode==0 else mode==1 || mode in 8..10)
        val precision=read(3)
        require((precision==0 || precision==when(depth){12->2;20->5;else->6}) && read(1)==0)
        val length=Integer.numberOfLeadingZeros(read(8).inv() shl 24)
        require(length==0 || length in 2..7)
        for(i in 1 until length)require(read(8) and 192==128)
        val count=when(block){
            0->error("reserved block")
            1->192
            in 2..5->576 shl (block-2)
            6->read(8)+1
            7->read(16)+1
            else->256 shl (block-8)
        }
        val hz=when(sr){
            0->rate
            12->read(8)*1000
            13->read(16)
            14->read(16)*10
            15->error("invalid rate")
            else->rates[sr]
        }
        require(rate==hz && count<=65535 && out.remaining()>=count*channels*3)
        read(8)
        require(count<=maxFrames)
        sub(data[0],count,if(mode==9)depth+1 else depth)
        if(channels==2)sub(data[1],count,if(mode==8 || mode==10)depth+1 else depth)
        require(read(left)==0)
        read(16)
        var crc=0
        for(i in start until src.position())crc=(crc shl 8 and 65535) xor crcTable[(crc ushr 8) xor (src.get(i).toInt() and 255)]
        require(crc==0)
        for(i in 0 until count){
            val a=data[0][i]
            if(channels==1){put(out,a);continue}
            val b=data[1][i]
            when(mode){
                8->{put(out,a);put(out,a-b)}
                9->{put(out,a+b);put(out,b)}
                10->{val r=a-(b shr 1);put(out,r+b);put(out,r)}
                else->{put(out,a);put(out,b)}
            }
        }
        return count
    }
    companion object{
        private val rates=intArrayOf(0,88200,176400,192000,8000,16000,22050,24000,32000,44100,48000,96000)
        private val fixed=arrayOf(intArrayOf(),intArrayOf(1),intArrayOf(2,-1),intArrayOf(3,-3,1),intArrayOf(4,-6,4,-1))
        private val crcTable=IntArray(256){i->
            var c=i shl 8
            repeat(8){c=((c shl 1) xor if(c and 32768!=0)0x8005 else 0) and 65535}
            c
        }
    }
}
