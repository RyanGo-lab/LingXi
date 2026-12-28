package app.lingxi

import java.io.*
import java.nio.ByteBuffer
import java.security.MessageDigest

internal class UnsupportedContainer:IOException()

// Rebuild only the iTunes metadata of an ISO BMFF music file.
// Never prepend ID3 to an MP4, even if its extension is .mp3.
internal object Mp4Tags {
    private const val LIMIT=24*1024*1024
    private fun ensure(ok:Boolean){if(!ok)throw UnsupportedContainer()}
    private fun int(v:Int)=ByteBuffer.allocate(4).putInt(v).array()
    private fun type(s:String)=s.toByteArray(Charsets.ISO_8859_1)
    private fun box(name:String,data:ByteArray):ByteArray{
        ensure(data.size<=LIMIT)
        return int(data.size+8)+type(name)+data
    }
    private fun item(name:String,data:ByteArray,kind:Int)=box(name,box("data",int(kind)+int(0)+data))
    private data class Node(val name:String,val start:Int,val end:Int){
        val body get()=start+8
        fun content(a:ByteArray)=a.copyOfRange(body,end)
    }
    private fun children(a:ByteArray,start:Int=0,end:Int=a.size):List<Node>{
        val out=ArrayList<Node>()
        val b=ByteBuffer.wrap(a)
        var p=start
        while(p<end){
            ensure(end-p>=8 && out.size<16384)
            val len=b.getInt(p)
            ensure(len in 8..(end-p))
            out+=Node(String(a,p+4,4,Charsets.ISO_8859_1),p,p+len)
            p+=len
        }
        return out
    }
    private fun replace(a:ByteArray,name:String,rebuild:(ByteArray)->ByteArray):ByteArray{
        val items=children(a).filter{it.name==name}
        ensure(items.size<=1)
        val old=items.firstOrNull()
        val fresh=box(name,rebuild(old?.content(a)?:ByteArray(0)))
        if(old==null)return a+fresh
        return a.copyOfRange(0,old.start)+fresh+a.copyOfRange(old.end,a.size)
    }
    private val keys=mapOf("TITLE" to "©nam","ARTIST" to "©ART","ALBUM" to "©alb",
        "DATE" to "©day","COMPOSER" to "©wrt","LYRICS" to "©lyr")
    private fun metadata(moov:ByteArray,fields:Map<String,String>,art:ByteArray?):ByteArray{
        val changes=linkedMapOf<String,ByteArray>()
        for((key,name) in keys)fields[key]?.let{changes[name]=item(name,it.toByteArray(),1)}
        fields["TRACKNUMBER"]?.split('/')?.let{nums->
            val track=nums.first().trim().toIntOrNull()
            val total=nums.getOrNull(1)?.trim()?.toIntOrNull()?:0
            if(track!=null && track in 1..65535 && total in 0..65535){
                changes["trkn"]=item("trkn",ByteBuffer.allocate(8).putShort(0).putShort(track.toShort())
                    .putShort(total.toShort()).putShort(0).array(),0)
            }
        }
        if(art!=null)changes["covr"]=item("covr",art,13)
        ensure(changes.isNotEmpty() && changes.values.sumOf{it.size.toLong()}<=LIMIT)
        return replace(moov,"udta"){udta->
            replace(udta,"meta"){meta->
                ensure(meta.isEmpty() || meta.size>=4)
                val header=if(meta.isEmpty())int(0) else meta.copyOfRange(0,4)
                var payload=if(meta.isEmpty())meta else meta.copyOfRange(4,meta.size)
                val h=children(payload).firstOrNull{it.name=="hdlr"}
                if(h==null)payload=box("hdlr",ByteArray(8)+type("mdirappl")+ByteArray(9))+payload
                else ensure(h.end-h.body>=12 && String(payload,h.body+8,4,Charsets.ISO_8859_1)=="mdir")
                header+replace(payload,"ilst"){list->
                    val result=ByteArrayOutputStream()
                    for(n in children(list))if(n.name !in changes)result.write(list,n.start,n.end-n.start)
                    for(bytes in changes.values)result.write(bytes)
                    result.toByteArray()
                }
            }
        }
    }
    private fun validateMovie(a:ByteArray,at:Long,oldEnd:Long,delta:Long,length:Long){
        val b=ByteBuffer.wrap(a)
        var audio=0;var descriptions=0;var videos=0;var avc=0
        fun walk(parent:String,from:Int,to:Int){
            for(n in children(a,from,to)){
                val p=n.body
                when{
                    (parent=="moov" && n.name=="trak") || (parent=="trak" && n.name=="mdia") ||
                    (parent=="mdia" && n.name=="minf") || (parent=="minf" && n.name=="stbl")->walk(n.name,p,n.end)
                    n.name=="hdlr" && parent=="mdia"->{
                        ensure(n.end-p>=12)
                        when(b.getInt(p+8)){
                            0x736f756e->audio++
                            // Some audio-library files carry an additional AVC stream.
                            // Only accept a trailing moov: all original media offsets stay fixed.
                            0x76696465->{ensure(oldEnd==length);videos++}
                            else->throw UnsupportedContainer()
                        }
                    }
                    n.name=="stsd" && parent=="stbl"->{
                        ensure(n.end-p>=16 && b.getInt(p+4)==1)
                        when(String(a,p+12,4,Charsets.ISO_8859_1)){
                            "fLaC","alac","mp4a","Opus",".mp3"->descriptions++
                            "avc1"->avc++
                            else->throw UnsupportedContainer()
                        }
                    }
                    n.name=="saio" || n.name=="cmov" || n.name=="iloc"->throw UnsupportedContainer()
                    n.name=="stco" || n.name=="co64"->{
                        val stride=if(n.name=="stco")4 else 8
                        ensure(n.end-p>=8)
                        val count=b.getInt(p+4)
                        ensure(count>=0 && 8L+count.toLong()*stride==n.end-p.toLong())
                        for(i in 0 until count){
                            val off=p+8+i*stride
                            val v=if(stride==4)b.getInt(off).toLong() and 0xffffffffL else b.getLong(off)
                            ensure(v in 0 until length && v !in at until oldEnd)
                            if(v>=oldEnd){
                                val next=v+delta
                                if(stride==4){ensure(next in 0..0xffffffffL);b.putInt(off,next.toInt())}
                                else b.putLong(off,next)
                            }
                        }
                    }
                }
            }
        }
        walk("moov",0,a.size)
        ensure(audio==1 && descriptions==1 && videos==avc && videos<=1)
    }
    private fun validateFragment(a:ByteArray){
        val traf=children(a).singleOrNull{it.name=="traf"}?:throw UnsupportedContainer()
        val entries=children(a,traf.body,traf.end)
        val h=entries.singleOrNull{it.name=="tfhd"}?:throw UnsupportedContainer()
        ensure(h.end-h.body>=8 && entries.none{it.name=="saio"})
        // All media offsets in these fragments are relative to the moof.
        ensure(ByteBuffer.wrap(a).getInt(h.body) and 0x020001==0x020000)
    }
    fun copyChecked(source:File,target:File,fields:Map<String,String>,art:ByteArray?){
        RandomAccessFile(source,"r").use{f->
            var movie:ByteArray?=null
            var start=0L;var end=0L;var media=false;var indexBefore=false
            while(f.filePointer<f.length()){
                val pos=f.filePointer
                val size=f.readInt().toLong() and 0xffffffffL
                val key=String(ByteArray(4).also{f.readFully(it)},Charsets.ISO_8859_1)
                val length=when(size){0L->f.length()-pos;1L->f.readLong();else->size}
                val bytes=length-(f.filePointer-pos)
                ensure(length>=f.filePointer-pos && length<=f.length()-pos)
                when(key){
                    "moov"->{
                        ensure(movie==null && !indexBefore && bytes<=LIMIT)
                        start=pos;end=pos+length
                        val data=ByteArray(bytes.toInt()).also{f.readFully(it)}
                        val updated=metadata(data,fields,art)
                        validateMovie(updated,pos,end,updated.size+8L-length,f.length())
                        movie=box("moov",updated)
                    }
                    "mdat"->if(bytes>0)media=true
                    "sidx"->if(movie==null)indexBefore=true
                    "moof"->{
                        ensure(movie!=null && bytes<=2*1024*1024)
                        validateFragment(ByteArray(bytes.toInt()).also{f.readFully(it)})
                    }
                    "ftyp","free","skip","wide","styp","emsg","prft"->Unit
                    else->throw UnsupportedContainer()
                }
                f.seek(pos+length)
            }
            val changed=movie?:throw UnsupportedContainer()
            ensure(media)
            val expected=MessageDigest.getInstance("SHA-256")
            val buf=ByteArray(128*1024)
            target.outputStream().buffered().use{out->
                fun copy(pos:Long,count:Long){
                    f.seek(pos);var left=count
                    while(left>0){
                        val n=minOf(buf.size.toLong(),left).toInt()
                        f.readFully(buf,0,n);expected.update(buf,0,n);out.write(buf,0,n);left-=n
                    }
                }
                copy(0,start);expected.update(changed);out.write(changed);copy(end,f.length()-end)
            }
            val real=MessageDigest.getInstance("SHA-256")
            target.inputStream().use{input->while(true){
                val n=input.read(buf);if(n<0)break;real.update(buf,0,n)
            }}
            check(real.digest().contentEquals(expected.digest()))
        }
    }
}
