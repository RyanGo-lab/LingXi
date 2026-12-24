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