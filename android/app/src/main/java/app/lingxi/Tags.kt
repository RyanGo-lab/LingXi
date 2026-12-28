package app.lingxi

import java.io.*
import java.nio.*
import java.security.MessageDigest

// FLAC metadata blocks are big-endian. Only the Vorbis comment lengths are little-endian.
object Flac {
 data class Block(val type:Int,val body:ByteArray)
 data class Header(val blocks:List<Block>){
    val tags:Map<String,String> by lazy {
        val data=blocks.firstOrNull{it.type==4}?.body
        if(data==null)emptyMap() else comments(data).second.map{it.toString(Charsets.UTF_8)}
            .associate{it.substringBefore('=').uppercase() to it.substringAfter('=',"")}
    }
 }
 private fun comments(data:ByteArray):Pair<ByteArray,List<ByteArray>>{
    val b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
    fun field():ByteArray{
        val n=b.int;require(n in 0..b.remaining());return ByteArray(n).also{b.get(it)}
    }
    val vendor=field()
    val n=b.int;require(n in 0..minOf(65536,b.remaining()/4))
    return vendor to List(n){field()}
 }
 fun header(input:InputStream):Header{
    val d=DataInputStream(input)
    require(d.readInt()==0x664c6143)
    val blocks=mutableListOf<Block>();var total=0
    do{
        val h=d.readInt()
        val n=h and 0xffffff
        total+=n;require(total<=24*1024*1024 && blocks.size<512)
        blocks.add(Block((h ushr 24) and 127,ByteArray(n).also{d.readFully(it)}))
    }while(h>=0)
    require(blocks.first().type==0 && blocks.first().body.size==34)
    return Header(blocks)
 }
 private fun digest(input:InputStream,output:OutputStream?=null):ByteArray{
    val md=MessageDigest.getInstance("SHA-256")
    val buf=ByteArray(65536);var total=0L
    while(true){
        val n=input.read(buf);if(n<0)break
        total+=n;md.update(buf,0,n);output?.write(buf,0,n)
    }
    require(total>0)
    return md.digest()
 }
 fun copyChecked(input:InputStream,file:File,updates:Map<String,String>,picture:ByteArray?=null){
    val blocks=header(input).blocks.toMutableList()
    require(blocks.count{it.type==4}<=1)
    val old=blocks.firstOrNull{it.type==4}
    val (vendor,original)=old?.let{comments(it.body)}?:("Lingxi".toByteArray() to emptyList())
    val tags=original.filterNot{it.toString(Charsets.UTF_8).substringBefore('=').uppercase() in updates}+
        updates.map{(key,value)->"$key=$value".toByteArray()}
    val body=ByteArrayOutputStream()
    DataOutputStream(body).use{out->
        fun field(a:ByteArray){out.writeInt(Integer.reverseBytes(a.size));out.write(a)}
        field(vendor);out.writeInt(Integer.reverseBytes(tags.size));tags.forEach{field(it)}
    }
    if(old!=null)blocks.remove(old)
    blocks.add(Block(4,body.toByteArray()))
    if(picture!=null){
        val image=ByteArrayOutputStream()
        DataOutputStream(image).use{out->
            out.writeInt(3);out.writeInt(10);out.writeBytes("image/jpeg");repeat(5){out.writeInt(0)}
            out.writeInt(picture.size);out.write(picture)
        }
        blocks.removeAll{it.type==6 && it.body.size>=4 && ByteBuffer.wrap(it.body).int==3}
        blocks.add(Block(6,image.toByteArray()))
    }
    val expected=DataOutputStream(file.outputStream().buffered()).use{out->
        out.writeInt(0x664c6143)
        blocks.forEachIndexed{i,b->
            require(b.body.size<=0xffffff)
            out.writeInt((if(i==blocks.lastIndex)Int.MIN_VALUE else 0) or (b.type shl 24) or b.body.size)
            out.write(b.body)
        }
        digest(input,out)
    }
    file.inputStream().buffered().use{check->
        val after=header(check)
        require(updates.all{after.tags[it.key]==it.value})
        require(after.blocks.size==blocks.size && blocks.indices.all{after.blocks[it].body.contentEquals(blocks[it].body)})
        require(digest(check).contentEquals(expected))
    }
 }
}

// Lossless ID3v2.3 rewriter for MP3: replaces standard metadata/lyrics/cover frames while
// copying the audio payload verbatim and verifying it with SHA-256.
object Mp3Tag {
 private val managed=setOf("TIT2","TPE1","TALB","TYER","TDRC","TRCK","TCOM","USLT","APIC")
 private fun syncInt(b:ByteArray,off:Int):Int =
    ((b[off].toInt() and 0x7f) shl 21) or ((b[off+1].toInt() and 0x7f) shl 14) or
    ((b[off+2].toInt() and 0x7f) shl 7) or (b[off+3].toInt() and 0x7f)
 private fun writeSyncInt(out:OutputStream,v:Int){
    out.write((v ushr 21) and 0x7f)
    out.write((v ushr 14) and 0x7f)
    out.write((v ushr 7) and 0x7f)
    out.write(v and 0x7f)
 }
 private fun utf16Frame(id:String,text:String):ByteArray{
    val payload=ByteArrayOutputStream()
    payload.write(1) // UTF-16 with BOM
    payload.write(byteArrayOf(0xff.toByte(),0xfe.toByte()))
    payload.write(text.toByteArray(Charsets.UTF_16LE))
    return frame(id,payload.toByteArray())
 }
 private fun usltFrame(lyrics:String):ByteArray{
    val payload=ByteArrayOutputStream()
    payload.write(1) // UTF-16 with BOM
    payload.write("und".toByteArray(Charsets.ISO_8859_1))
    payload.write(byteArrayOf(0xff.toByte(),0xfe.toByte(),0,0)) // empty content descriptor
    payload.write(byteArrayOf(0xff.toByte(),0xfe.toByte()))
    payload.write(lyrics.toByteArray(Charsets.UTF_16LE))
    return frame("USLT",payload.toByteArray())
 }
 private fun apicFrame(jpeg:ByteArray):ByteArray{
    val payload=ByteArrayOutputStream()
    payload.write(0) // ISO-8859-1
    payload.write("image/jpeg".toByteArray(Charsets.ISO_8859_1))
    payload.write(0)
    payload.write(3) // Front Cover
    payload.write(0) // empty description
    payload.write(jpeg)
    return frame("APIC",payload.toByteArray())
 }
 private fun frame(id:String,body:ByteArray):ByteArray{
    val out=ByteArrayOutputStream(10+body.size)
    DataOutputStream(out).use{d->
        d.write(id.toByteArray(Charsets.ISO_8859_1),0,4)
        d.writeInt(body.size)
        d.writeShort(0)
        d.write(body)
    }
    return out.toByteArray()
 }
 private fun digest(input:InputStream,output:OutputStream?=null):ByteArray{
    val md=MessageDigest.getInstance("SHA-256")
    val buf=ByteArray(65536);var total=0L
    while(true){
        val n=input.read(buf);if(n<0)break
        total+=n;md.update(buf,0,n);output?.write(buf,0,n)
    }
    require(total>0)
    return md.digest()
 }
 private fun skipOldHeader(input:BufferedInputStream):List<ByteArray>{
    input.mark(16)
    val head=ByteArray(10)
    var got=0
    while(got<10){
        val n=input.read(head,got,10-got);if(n<0)break;got+=n
    }
    if(got<10 || head[0]!='I'.code.toByte() || head[1]!='D'.code.toByte() || head[2]!='3'.code.toByte()){
        input.reset()
        return emptyList()
    }
    val version=head[3].toInt() and 0xff
    val flags=head[5].toInt() and 0xff
    val tagSize=syncInt(head,6)
    require(tagSize in 0..32*1024*1024)
    val raw=ByteArray(tagSize)
    DataInputStream(input).readFully(raw)
    if((flags and 0x10)!=0){
        // ID3v2.4 footer (10 bytes)
        DataInputStream(input).readFully(ByteArray(10))
    }
    // Preserve non-managed ID3v2.3 frames (e.g. ReplayGain TXXX) when header is standard v2.3.
    if(version!=3 || (flags and 0xc0)!=0)return emptyList()
    val kept=mutableListOf<ByteArray>()
    var pos=0
    while(pos+10<=raw.size){
        if(raw[pos]==0.toByte())break
        val id=String(raw,pos,4,Charsets.ISO_8859_1)
        val len=ByteBuffer.wrap(raw,pos+4,4).int
        if(len<0 || pos+10+len>raw.size)break
        if(id !in managed && id.all{it in 'A'..'Z' || it in '0'..'9'}){
            kept+=raw.copyOfRange(pos,pos+10+len)
        }
        pos+=10+len
    }
    return kept
 }
 fun copyChecked(input:InputStream,file:File,updates:Map<String,String>,picture:ByteArray?=null){
    val buffered=if(input is BufferedInputStream)input else BufferedInputStream(input,65536)
    val preserved=skipOldHeader(buffered)
    val frames=ByteArrayOutputStream()
    updates["TITLE"]?.takeIf{it.isNotBlank()}?.let{frames.write(utf16Frame("TIT2",it))}
    updates["ARTIST"]?.takeIf{it.isNotBlank()}?.let{frames.write(utf16Frame("TPE1",it))}
    updates["ALBUM"]?.takeIf{it.isNotBlank()}?.let{frames.write(utf16Frame("TALB",it))}
    updates["DATE"]?.takeIf{it.isNotBlank()}?.let{frames.write(utf16Frame("TYER",it))}
    updates["TRACKNUMBER"]?.takeIf{it.isNotBlank()}?.let{frames.write(utf16Frame("TRCK",it))}
    updates["COMPOSER"]?.takeIf{it.isNotBlank()}?.let{frames.write(utf16Frame("TCOM",it))}
    updates["LYRICS"]?.takeIf{it.isNotBlank()}?.let{frames.write(usltFrame(it))}
    if(picture!=null && picture.isNotEmpty())frames.write(apicFrame(picture))
    preserved.forEach{frames.write(it)}
    val tagBytes=frames.toByteArray()
    require(tagBytes.size<=32*1024*1024)

    val expected=file.outputStream().buffered().use{out->
        out.write(byteArrayOf('I'.code.toByte(),'D'.code.toByte(),'3'.code.toByte(),3,0,0))
        writeSyncInt(out,tagBytes.size)
        out.write(tagBytes)
        digest(buffered,out)
    }
    file.inputStream().buffered().use{check->
        val h=ByteArray(10)
        DataInputStream(check).readFully(h)
        require(h[0]=='I'.code.toByte() && h[1]=='D'.code.toByte() && h[2]=='3'.code.toByte() && h[3]==3.toByte())
        val sz=syncInt(h,6)
        require(sz==tagBytes.size)
        val writtenTag=ByteArray(sz)
        DataInputStream(check).readFully(writtenTag)
        require(writtenTag.contentEquals(tagBytes))
        require(digest(check).contentEquals(expected))
    }
 }
}

fun supportsDirectTagWrite(file:String):Boolean =
    file.endsWith(".flac",true) || file.endsWith(".mp3",true) || file.endsWith(".m4a",true) || file.endsWith(".alac",true)

internal fun writeTagsChecked(source:File,target:File,updates:Map<String,String>,picture:ByteArray?){
    val header=ByteArray(12)
    source.inputStream().use{DataInputStream(it).readFully(header)}
    val magic=String(header,Charsets.ISO_8859_1)
    when{
        magic.startsWith("fLaC")->source.inputStream().buffered().use{Flac.copyChecked(it,target,updates,picture)}
        magic.startsWith("ftyp",4)->Mp4Tags.copyChecked(source,target,updates,picture)
        magic.startsWith("ID3") || (header[0].toInt()==-1 && (header[1].toInt() and 0xe6)==0xe2)->
            source.inputStream().buffered().use{Mp3Tag.copyChecked(it,target,updates,picture)}
        else->throw UnsupportedContainer()
    }
}
fun id3Lyrics(input:InputStream):String{
 val d=DataInputStream(input)
 if(d.readUnsignedByte()!=73 || d.readUnsignedByte()!=68 || d.readUnsignedByte()!=51)return ""
 val v=d.readUnsignedByte()
 if(v !in 3..4)return ""
 d.readUnsignedByte()
 val flags=d.readUnsignedByte()
 if(flags and 0xc0!=0)return ""
 fun size():Int{
    var n=0;repeat(4){n=(n shl 7) or (d.readUnsignedByte() and 127)};return n
 }
 var left=size()
 while(left>=10){
    val key=d.readInt();if(key==0)return ""
    val len=if(v==4)size() else d.readInt()
    val f=d.readUnsignedShort()
    left-=10;require(len in 0..left);left-=len
    if(key!=0x55534c54 || f!=0 || len !in 5..1048576){
        var rest=len
        while(rest>0){val step=d.skipBytes(rest);if(step<=0)return "";rest-=step}
        continue
    }
    val a=ByteArray(len).also{d.readFully(it)}
    val type=a[0].toInt()
    val w=if(type==1 || type==2)2 else 1
    var i=4
    while(i+w<=len && (a[i]!=0.toByte() || (w==2 && a[i+1]!=0.toByte())))i+=w
    if(i+w>=len)return ""
    val text=a.copyOfRange(i+w,len)
    return when(type){
        1->String(text,Charsets.UTF_16)
        2->String(text,Charsets.UTF_16BE)
        3->String(text,Charsets.UTF_8)
        else->decodeText(text)
    }.trimEnd('\u0000')
 }
 return ""
}