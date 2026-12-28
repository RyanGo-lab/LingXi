package app.lingxi

import java.io.DataInputStream
import java.io.InputStream
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.extractor.*
import kotlin.math.min

internal data class AiffPcm(val hz:Int,val channels:Int,val bits:Int,val bytes:Long,val start:Long,val little:Boolean,val floating:Boolean=false){
    val stride=channels*(bits/8)
    val duration=bytes/stride*1000L/hz
    fun native(data:ByteArray,count:Int){
        if(little)return
        val width=bits/8
        require(count in 0..data.size && count%stride==0)
        for(i in 0 until count step width){
            for(j in 0 until width/2){
                val k=i+width-1-j
                val tmp=data[i+j];data[i+j]=data[k];data[k]=tmp
            }
        }
        if(floating){
            // Non-finite input must not poison filter, meter or downstream output.
            val b=java.nio.ByteBuffer.wrap(data).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            for(i in 0 until count step 4){
                val v=b.getFloat(i)
                if(!v.isFinite())b.putFloat(i,0f)
                else if(v>1f || v< -1f)b.putFloat(i,v.coerceIn(-1f,1f))
            }
        }
    }
    companion object{
        // Uncompressed PCM only. COMM must precede SSND. Respect chunk padding.
        fun read(input:InputStream):AiffPcm{
            val d=DataInputStream(input)
            fun tag()=ByteArray(4).also{d.readFully(it)}.toString(Charsets.US_ASCII)
            fun uint()=d.readInt().toLong() and 0xffffffffL
            fun skip(n:Long){
                var left=n
                require(left in 0..16777216)
                while(left>0){
                    val s=d.skip(left)
                    if(s>0)left-=s else {d.readUnsignedByte();left--}
                }
            }
            val magic=tag()
            if(magic==".snd"){
                // Sun/NeXT AU, bounded big-endian PCM or IEEE float.
                val start=uint();val size=uint();val encoding=uint()
                val hz=uint();val ch=uint()
                require(start in 24..16777216L && size in 1..0xfffffffeL)
                require(ch in 1..2 && hz in 8000..384000)
                val bits=when(encoding){3L->16;4L->24;5L,6L->32;else->throw IllegalArgumentException("Unsupported AU encoding")}
                require(size%(ch*(bits/8))==0L)
                skip(start-24)
                return AiffPcm(hz.toInt(),ch.toInt(),bits,size,start,false,encoding==6L)
            }
            require(magic=="FORM")
            val end=8+uint()
            val kind=tag()
            require(kind=="AIFF" || kind=="AIFC")
            var pos=12L;var rate=0;var channels=0;var bits=0;var frames=0L;var little=false;var floating=false
            repeat(1024){
                require(pos+8<=end && pos<16777216)
                val name=tag();val length=uint()
                pos+=8;require(pos+length<=end)
                var used=0L
                when(name){
                    "COMM"->{
                        require(length>=18 && rate==0)
                        channels=d.readUnsignedShort();frames=uint();bits=d.readUnsignedShort()
                        require(channels in 1..2 && bits in setOf(16,24,32) && frames>0)
                        val exp=d.readUnsignedShort()-16383
                        val raw=d.readLong()
                        require(exp in 12..18 && raw<0)
                        rate=(raw ushr (63-exp)).toInt()
                        require(rate in 8000..384000 && raw==(rate.toLong() shl (63-exp)))
                        used=18
                        if(kind=="AIFC"){
                            require(length>=22)
                            val type=tag()
                            floating=type=="fl32" || type=="FL32"
                            require(type=="NONE" || type=="twos" || type=="sowt" || (floating && bits==32))
                            little=type=="sowt";used+=4
                        }
                    }
                    "SSND"->{
                        require(rate>0 && length>=8)
                        val offset=uint();uint()
                        val size=frames*channels*(bits/8)
                        require(offset+size<=length-8)
                        skip(offset)
                        return AiffPcm(rate,channels,bits,size,pos+8+offset,little,floating)
                    }
                }
                skip(length-used+(length and 1L))
                pos+=length+(length and 1L)
            }
            throw IllegalArgumentException("AIFF chunk limit")
        }
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class AiffExtractor:Extractor{
    private lateinit var out:ExtractorOutput
    private lateinit var audio:TrackOutput
    private var header:AiffPcm?=null
    private val data=ByteArray(24576)
    private val block=ParsableByteArray(data)
    override fun sniff(input:ExtractorInput):Boolean{
        if(!input.peekFully(data,0,12,true))return false
        val magic=String(data,0,4,Charsets.US_ASCII)
        return magic==".snd" || magic=="FORM" &&
            String(data,8,4,Charsets.US_ASCII) in listOf("AIFF","AIFC")
    }
    override fun init(output:ExtractorOutput){out=output;audio=out.track(0,C.TRACK_TYPE_AUDIO);out.endTracks()}
    override fun seek(position:Long,timeUs:Long){}
    override fun release(){}
    override fun read(input:ExtractorInput,seekPosition:PositionHolder):Int{
        val h=header?:try{
            AiffPcm.read(object:InputStream(){
                override fun read()=if(input.read(data,0,1)==1)data[0].toInt() and 255 else -1
                override fun read(b:ByteArray,off:Int,len:Int)=input.read(b,off,len)
            }).also{
                header=it
                val enc=if(it.floating)C.ENCODING_PCM_FLOAT else when(it.bits){16->C.ENCODING_PCM_16BIT;24->C.ENCODING_PCM_24BIT;else->C.ENCODING_PCM_32BIT}
                audio.format(Format.Builder().setSampleMimeType(MimeTypes.AUDIO_RAW).setSampleRate(it.hz)
                    .setPcmEncoding(enc).setChannelCount(it.channels).setMaxInputSize(data.size).build())
                out.seekMap(ConstantBitrateSeekMap(it.start+it.bytes,it.start,it.hz*it.stride*8,it.stride))
            }
        }catch(e:IllegalArgumentException){throw java.io.IOException("Unsupported AIFF/AU format",e)}
        if(input.position<h.start)input.skipFully((h.start-input.position).toInt())
        val pos=input.position-h.start
        if(pos>=h.bytes)return Extractor.RESULT_END_OF_INPUT
        val count=min(h.bytes-pos,data.size.toLong()).toInt()
        if(count%h.stride!=0)throw java.io.IOException("Unaligned AIFF data")
        input.readFully(data,0,count)
        h.native(data,count)
        block.reset(data,count)
        audio.sampleData(block,count)
        audio.sampleMetadata(pos/h.stride*1000000L/h.hz,C.BUFFER_FLAG_KEY_FRAME,count,0,null)
        return Extractor.RESULT_CONTINUE
    }
}
