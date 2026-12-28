package app.lingxi

import org.junit.Test
import org.junit.Assert.*
import java.io.*
import java.nio.ByteBuffer

class Mp4TagsTest {
    private fun i(v:Int)=ByteBuffer.allocate(4).putInt(v).array()
    private fun atom(key:String,b:ByteArray)=i(b.size+8)+key.toByteArray(Charsets.ISO_8859_1)+b
    private val ftyp=atom("ftyp","isom0000".toByteArray())
    private val media=ByteArray(2359){it.toByte()}
    private fun moov(offset:Int?,video:Boolean=false):ByteArray{
        val handler=atom("hdlr",ByteArray(8)+(if(video)"vide" else "soun").toByteArray())
        val desc=atom("stsd",i(0)+i(1)+atom("fLaC",ByteArray(28)))
        val offsets=atom("stco",i(0)+if(offset==null)i(0) else i(1)+i(offset))
        return atom("moov",atom("trak",atom("mdia",handler+atom("minf",atom("stbl",desc+offsets)))))
    }
    private fun fragment(flags:Int=0x020000)=atom("moof",atom("traf",atom("tfhd",i(flags)+i(1))))+atom("mdat",media)
    private fun change(input:ByteArray,title:String="新标题"):ByteArray{
        val a=File.createTempFile("src",".mp3")
        val b=File.createTempFile("dst",".flac")
        try{
            a.writeBytes(input)
            writeTagsChecked(a,b,mapOf("TITLE" to title,"LYRICS" to "[00:01.00]测试","TRACKNUMBER" to "7/13"),ByteArray(16){4})
            assertArrayEquals(input,a.readBytes())
            return b.readBytes()
        }finally{a.delete();b.delete()}
    }
    @Test fun segmentedReplacesWithoutAppending(){
        val tail=atom("sidx",ByteArray(44))+fragment()+fragment()
        val before=ftyp+moov(null)+tail
        val first=change(before)
        val next=change(first,"另标题")
        assertEquals(first.size,next.size)
        assertArrayEquals(tail,next.copyOfRange(next.size-tail.size,next.size))
        val parsed=Embedded().read(next.inputStream())
        assertEquals("[00:01.00]测试",parsed.lyrics)
        assertNotNull(parsed.art)
        assertTrue(String(next,Charsets.UTF_8).contains("另标题"))
        assertFalse(String(next,Charsets.UTF_8).contains("新标题"))
    }
    @Test fun trailingMovieWithQuickTimeMetadata(){
        val extra=atom("meta",atom("hdlr",ByteArray(25))+atom("keys",ByteArray(16)))
        val mdat=i(1)+"mdat".toByteArray()+i(0)+i(16+media.size)+media
        val track=moov(ftyp.size+16).drop(8).toByteArray()
        val after=change(ftyp+mdat+atom("moov",extra+track))
        val parsed=Embedded().read(after.inputStream())
        assertEquals("[00:01.00]测试",parsed.lyrics)
        assertNotNull(parsed.art)
        assertFalse(parsed.incomplete)
        assertArrayEquals(mdat,after.copyOfRange(ftyp.size,ftyp.size+mdat.size))
    }
    @Test fun relocation(){
        val mdat=atom("mdat",media)
        for(before in listOf(ftyp+moov(ftyp.size+moov(0).size+8)+mdat,ftyp+mdat+moov(ftyp.size+8))){
            val after=change(before)
            val pos=String(after,Charsets.ISO_8859_1).indexOf("stco")
            val off=ByteBuffer.wrap(after).getInt(pos+12)
            assertArrayEquals(media,after.copyOfRange(off,off+media.size))
        }
    }
    @Test fun unsupportedNeverTouched(){
        for(before in listOf(ftyp+moov(null)+fragment(1),ftyp+moov(null,true)+fragment(),
            ftyp+moov(null)+fragment()+atom("mfra",ByteArray(14)),ByteArray(99),ftyp+moov(null)+fragment().dropLast(2).toByteArray())){
            assertTrue(runCatching{change(before)}.isFailure)
        }
    }
}
