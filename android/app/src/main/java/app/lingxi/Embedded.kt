package app.lingxi

import java.io.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import java.util.Locale

private const val IMAGE_LIMIT=16*1024*1024
private const val TEXT_LIMIT=1024*1024
private fun DataInputStream.block(n:Int,limit:Int=IMAGE_LIMIT):ByteArray{
 require(n in 0..limit)
 return ByteArray(n).also{readFully(it)}
}
private fun InputStream.discard(bytes:Long){
 require(bytes>=0)
 var n=bytes
 while(n>0){
    val s=skip(n)
    if(s>0)n-=s else {if(read()<0)throw EOFException();n--}
 }
}
fun InputStream.bounded(max:Int):ByteArray{
 val out=ByteArrayOutputStream()
 val buf=ByteArray(8192)
 while(true){
    val n=read(buf)
    if(n<0)break
    require(n+out.size()<=max)
    out.write(buf,0,n)
 }
 return out.toByteArray()
}
fun imageSample(width:Int,height:Int):Int{
 var sample=1
 while(maxOf(width,height)/sample>2048)sample*=2
 return sample
}
data class Embedded(var lyrics:String="",var art:ByteArray?=null,var rate:Int=0,var bits:Int=0,
 var tags:Map<String,String> = emptyMap(),var duration:Long=0L){
 private var side=""
 private fun words(s:String){
    val clean=s.trim('\u0000','\uFEFF',' ','\n','\r')
    if(clean.isBlank() || clean.length>TEXT_LIMIT)return
    val timed=Regex("""\[\d+:\d{1,2}""")
    if(lyrics.isBlank() || timed.containsMatchIn(clean) && !timed.containsMatchIn(lyrics))lyrics=clean
 }
 private fun picture(bytes:ByteArray,front:Boolean=false){
    if(bytes.size in 8..IMAGE_LIMIT && (art==null || front))art=bytes
 }
 private fun flacPicture(data:ByteArray){
    val p=DataInputStream(data.inputStream())
    val kind=p.readInt()
    repeat(2){p.discard(p.readInt().toLong())}
    p.discard(16)
    picture(p.block(p.readInt()),kind==3)
 }
 private fun field(key:String,value:String){
    val tag=key.trim().uppercase(Locale.ROOT)
    if(value.length<=80 && (tag=="REPLAYGAIN_TRACK_GAIN" || tag=="REPLAYGAIN_TRACK_PEAK" ||
        tag=="REPLAYGAIN_ALBUM_GAIN" || tag=="REPLAYGAIN_ALBUM_PEAK" ||
        tag=="R128_TRACK_GAIN" || tag=="R128_ALBUM_GAIN")){
        tags=tags+(tag to value.trim('\u0000',' ','\uFEFF'))
        return
    }
    val normalized=tag.replace("_","").replace(" ","")
    if(value.length in 1..512 && normalized in listOf("ARTIST","ALBUM","TITLE","DATE","YEAR","COMPOSER","TRACKNUMBER","MUSICBRAINZALBUMID"))
        tags=tags+(normalized to value.trim('\u0000',' ','\uFEFF'))
    when(normalized){
        "TRANSLATEDLYRICS","LYRICSTRANSLATION","TLYRIC","TRANSLATION","LYRICSZH","LYRICSZH-CN","TLRC","歌词翻译","译文"->if(value.length in 1..180000)side=value
        "LYRICS","LRC","UNSYNCEDLYRICS","UNSYNCLYRICS","UNSYNCHRONIZEDLYRICS","SYNCEDLYRICS","SYNCHRONIZEDLYRICS","USLT","LYRIC","歌词","歌詞"->words(value)
        "METADATABLOCKPICTURE"->runCatching{flacPicture(Base64.getDecoder().decode(value))}
        "COVERART"->runCatching{picture(Base64.getDecoder().decode(value))}
    }
 }
 private fun flac(input:InputStream){
    val header=Flac.header(input)
    val b=header.blocks.first().body
    fun u(i:Int)=b[i].toInt() and 255
    rate=(u(10) shl 12) or (u(11) shl 4) or (u(12) shr 4)
    bits=(((u(12) and 1) shl 4) or (u(13) shr 4))+1
    header.blocks.filter{it.type==6}.forEach{runCatching{flacPicture(it.body)}}
    tags=header.tags
    tags.forEach{(k,v)->field(k,v)}
 }
 private fun id3(d:DataInputStream){
    d.discard(3);val version=d.readUnsignedByte();d.readByte()
    if(version !in 2..4)return
    val flags=d.readUnsignedByte()
    fun sync(n:Int)=((n ushr 24 and 127) shl 21) or ((n ushr 16 and 127) shl 14) or ((n ushr 8 and 127) shl 7) or (n and 127)
    val raw=d.block(sync(d.readInt()),24*1024*1024)
    fun deunsync(bytes:ByteArray):ByteArray{
        val out=ByteArrayOutputStream(bytes.size)
        for(i in bytes.indices)if(i==0 || bytes[i]!=0.toByte() || bytes[i-1]!=(-1).toByte())out.write(bytes[i].toInt())
        return out.toByteArray()
    }
    val frames=DataInputStream((if(version<4 && flags and 128!=0)deunsync(raw) else raw).inputStream())
    if(flags and 64!=0){
        val n=frames.readInt()
        frames.discard(if(version==4)sync(n)-4L else n.toLong())
    }
    while(frames.available()>=if(version==2)6 else 10){
        val id=String(frames.block(if(version==2)3 else 4),Charsets.ISO_8859_1)
        if(id.first()=='\u0000')break
        val n=when(version){
            2->frames.readUnsignedByte()*65536+frames.readUnsignedShort()
            3->frames.readInt()
            else->sync(frames.readInt())
        }
        val ff=if(version==2)0 else frames.readUnsignedShort()
        if(n !in 0..frames.available())break
        if(id !in listOf("APIC","PIC","USLT","ULT","SYLT","SLT","TXXX","TXX","COMM","TIT2","TPE1","TALB","TDRC","TYER","TCOM","TRCK") || n<3){frames.discard(n.toLong());continue}
        val src=frames.block(n)
        runCatching{
            val a=if(version==4 && (ff and 2!=0 || flags and 128!=0))deunsync(src) else src
            var i=if(version==4 && ff and 1!=0)4 else 0
            val enc=a[i++].toInt()
            var charset=when(enc){1->Charsets.UTF_16;2->Charsets.UTF_16BE;3->Charsets.UTF_8;else->Charsets.ISO_8859_1}
            val w=if(enc in 1..2)2 else 1
            fun string():String{
                val start=i
                while(i+w<=a.size && (a[i].toInt()!=0 || w==2 && a[i+1].toInt()!=0))i+=w
                val bytes=a.copyOfRange(start,i);i+=w
                if(enc==1 && bytes.size>=2){
                    if(bytes[0].toInt()==-1 && bytes[1].toInt()==-2)charset=Charsets.UTF_16LE
                    if(bytes[0].toInt()==-2 && bytes[1].toInt()==-1)charset=Charsets.UTF_16BE
                }
                return (if(enc==0)decodeText(bytes) else String(bytes,charset)).trimStart('\uFEFF')
            }
            when(id){
                "TIT2"->field("TITLE",string())
                "TPE1"->field("ARTIST",string())
                "TALB"->field("ALBUM",string())
                "TDRC","TYER"->field("DATE",string())
                "TCOM"->field("COMPOSER",string())
                "TRCK"->field("TRACKNUMBER",string())
                "APIC","PIC"->{
                    if(id=="PIC")i+=3 else while(a[i++].toInt()!=0)Unit
                    val front=a[i++].toInt()==3
                    string();picture(a.copyOfRange(i,a.size),front)
                }
                "USLT","ULT","COMM"->{i+=3;val label=string();val s=string()
                    if(label.uppercase() in listOf("TRANSLATION","TLYRIC","TRANSLATEDLYRICS","译文","歌词翻译"))field(label,s)
                    else if(id!="COMM" || s.contains(Regex("""\[\d+:\d+""")))words(s) else field(label,s)}
                "TXXX","TXX"->{val k=string();field(k,string())}
                else->{
                    i+=3;val ms=a[i++].toInt()==2;i++;string()
                    if(ms)words(buildString{
                        while(i+4<a.size){
                            val line=string();if(i+4>a.size)break
                            val time=ByteBuffer.wrap(a,i,4).int;i+=4
                            if(time>=0)appendLine(String.format(Locale.ROOT,"[%02d:%02d.%03d]%s",time/60000,time/1000%60,time%1000,line.trim()))
                        }
                    })
                }
            }
        }
    }
 }
 private fun mp4(d:DataInputStream){
    fun atoms(total:Long,depth:Int,parent:String){
        require(depth<=10)
        var freeformKey=""
        var left=total
        while(left>=8){
            val size=d.readInt().toLong() and 0xffffffffL
            val key=String(d.block(4),Charsets.ISO_8859_1)
            val header=if(size==1L)16L else 8L
            val len=when(size){
                0L->left-8L
                1L->d.readLong()-16L
                else->size-8L
            }
            if(len<0 || len>left-header){
                if(depth>0 && left>=header)d.discard(left-header)
                return
            }
            left-=len+header
            when{
                key=="mvhd" && len>=20L->{
                    val ver=d.readUnsignedByte()
                    d.discard(3)
                    if(ver==0 && len>=20L){
                        d.discard(8)
                        val scale=d.readInt().toLong() and 0xffffffffL
                        val dur=d.readInt().toLong() and 0xffffffffL
                        if(scale>0L && dur>0L && duration<=0L)duration=dur*1000L/scale
                        d.discard(len-20L)
                    }else if(ver==1 && len>=32L){
                        d.discard(16)
                        val scale=d.readInt().toLong() and 0xffffffffL
                        val dur=d.readLong()
                        if(scale>0L && dur>0L && duration<=0L)duration=dur*1000L/scale
                        d.discard(len-32L)
                    }else d.discard(len-4L)
                }
                key=="----" && parent=="ilst"->atoms(len,depth+1,key)
                key=="name" && parent=="----" && len in 5L..128L->{
                    d.discard(4)
                    freeformKey=String(d.block(len.toInt()-4),Charsets.UTF_8)
                }
                key=="data" && parent=="----" && len in 9L..180008L->{
                    val type=d.readInt();d.readInt()
                    val bytes=d.block(len.toInt()-8)
                    if(type==1)
                        field(freeformKey,String(bytes,Charsets.UTF_8))
                }
                key=="meta" && len>=4->{
                    // QuickTime puts hdlr directly in meta. ISO full boxes have flags first.
                    d.mark(4)
                    val flags=d.readInt()
                    if(flags.toLong() in 8L..len){
                        d.reset()
                        atoms(len,depth+1,key)
                    }else atoms(len-4,depth+1,key)
                }
                key=="stsd" && len>=8->{d.discard(8);atoms(len-8,depth+1,key)}
                key=="alac" && parent=="stsd" && len>=28->{d.discard(28);atoms(len-28,depth+1,key)}
                key=="alac" && parent=="alac" && len in 24L..64L->{
                    val payload=d.block(len.toInt())
                    AlacConfig.parse(payload)?.let{cfg->
                        if(rate<=0)rate=cfg.sampleRate
                        if(bits<=0)bits=cfg.bitDepth
                    }
                }
                key in listOf("moov","trak","mdia","minf","stbl","udta","ilst","covr","©lyr")->atoms(len,depth+1,key)
                key=="data" && len in 8L..IMAGE_LIMIT.toLong() && (parent=="covr" || parent=="©lyr")->{
                    val kind=d.readInt();d.readInt()
                    val payload=d.block(len.toInt()-8)
                    if(parent=="covr")picture(payload) else words(if(kind==2)String(payload,Charsets.UTF_16BE) else decodeText(payload))
                }
                else->d.discard(len)
            }
            if(depth==0 && key=="moov")return
        }
        d.discard(left)
    }
    atoms(Long.MAX_VALUE,0,"")
 }
 private fun ogg(d:DataInputStream){
    val packet=ByteArrayOutputStream()
    repeat(512){
        if(d.readInt()!=0x4f676753)return
        d.discard(22)
        val sizes=d.block(d.readUnsignedByte())
        for(item in sizes){
            val n=item.toInt() and 255
            require(packet.size()+n<=IMAGE_LIMIT)
            packet.write(d.block(n))
            if(n==255)continue
            val data=packet.toByteArray();packet.reset()
            if(data.size<8)continue
            val sig=String(data,0,8,Charsets.ISO_8859_1)
            val pos=when{sig=="OpusTags"->8;sig.startsWith("\u0003vorbis")->7;else->continue}
            val b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);b.position(pos)
            val v=b.int;require(v in 0..b.remaining());b.position(b.position()+v)
            val count=b.int;require(count in 0..65536)
            repeat(count){
                val sz=b.int;require(sz in 0..b.remaining())
                val s=String(data,b.position(),sz,Charsets.UTF_8);b.position(b.position()+sz)
                field(s.substringBefore('='),s.substringAfter('=',""))
            }
            return
        }
    }
 }
 var recognized=true
 var incomplete=false
 fun read(input:InputStream):Embedded{
    val d=DataInputStream(input.buffered())
    runCatching{
        d.mark(16)
        val start=String(d.block(8),Charsets.ISO_8859_1);d.reset()
        when{
            start.startsWith("fLaC")->flac(d)
            start.startsWith("ID3")->id3(d)
            start.startsWith("OggS")->ogg(d)
            start.endsWith("ftyp")->mp4(d)
            start.startsWith("FORM") || start.startsWith(".snd")->AiffPcm.read(d).let{rate=it.hz;bits=it.bits;duration=it.duration}
            else->recognized=false
        }
    }.onFailure{incomplete=true}
    if(side.isNotBlank() && lyrics.isNotBlank())lyrics=parallelChinese(lyrics,side)
    return this
 }
}
fun audioBadge(file:String,bits:String,rate:String):String {
 val type=file.substringAfterLast('.',"").uppercase(Locale.ROOT).takeIf{it.matches(Regex("[A-Z0-9]{2,6}"))}?:return ""
 val b=bits.toIntOrNull()?:0;val r=rate.toIntOrNull()?:0
 val high=type in listOf("FLAC","WAV","WAVE","ALAC","AIFF","AIF","AIFC","AU","SND","APE") && b>=24 && r>=88200
 return (if(high)"Hi-Res  ·  " else "")+type
}