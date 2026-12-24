package app.lingxi

import org.junit.Assert.*
import org.junit.Test

class EighthTest {
    private val a=Track(id="store",location="content://media/external/audio/media/12",
        title="Midnight City",artist="M83",duration=243000,file="Midnight City.flac",folder="A音乐/CMusic2025/",size=41111000)
    private val b=a.copy(id="tree",location="content://com.android.externalstorage.documents/tree/primary%3AA/document/primary%3AA%2Ftrack",
        folder="primary:A音乐/CMusic2025")
    @Test fun analyzerWakesAfterGaps(){
        val audio=java.nio.ByteBuffer.allocate(4096).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        repeat(2048){audio.putShort((kotlin.math.sin(it*2*kotlin.math.PI*880/48000)*12000).toInt().toShort())}
        repeat(100){step->
            Monitor.clear()
            val start=step*1000L
            assertNull(Monitor.at(start+22))
            Monitor.offer(audio,0,4096,start*1000,48000,1,androidx.media3.common.C.ENCODING_PCM_16BIT)
            for(i in 0..100){if(Monitor.at(start+22)!=null)break;Thread.sleep(5)}
            assertTrue("Missing spectrum at burst $step",(Monitor.at(start+22)?.mid?:0f)>.5f)
        }
        Monitor.clear()
    }
    @Test fun folders(){
        assertEquals(listOf(MusicFolder("A音乐/CMusic2025",3),MusicFolder("B",1),MusicFolder("",1)),
            musicFolders(listOf(a,b,b.copy(folder="/storage/emulated/0/A音乐/CMusic2025"),b.copy(folder="B"),b.copy(folder=""))))
    }
    @Test fun storeAndTreeAreOne(){
        assertTrue(sameRecordingFile(a,b))
        assertEquals(2,duplicateGroups(listOf(a,b)).single().size)
        assertTrue(sameRecordingFile(a,b.copy(folder="",location="content://com.android.providers.media.documents/document/audio%3A12")))
    }
    @Test fun preserveOtherFiles(){
        for(other in listOf(b.copy(size=30),b.copy(duration=192000),b.copy(folder="X"),b.copy(file="Midnight City.mp3"),
            b.copy(folder="1234-2345:A音乐/CMusic2025"),b.copy(location="content://private/user/1"),b.copy(folder=""),b.copy(location="content://media/external/audio/media/99")))
            assertFalse(sameRecordingFile(a,other))
    }
    @Test fun mergeDoesNotEraseEdits(){
        val out=mergedSong(a.copy(favorite=true,count=4),b.copy(locked=true,title="test",lyrics="Hi",offset=128,count=5))
        assertTrue(out.favorite && out.locked)
        assertEquals("test",out.title);assertEquals("Hi",out.lyrics);assertEquals(128,out.offset);assertEquals(9,out.count)
    }
    @Test fun queueRemap(){
        val links=mapOf("tree" to "store")
        assertEquals(listOf(0 to "other",1 to "store",3 to "store"),remapIds(listOf("other","tree","store","tree"),links))
        assertEquals(listOf(0 to "store"),remapIds(listOf("store","tree","store"),links,true))
    }
    @Test fun largeLibrary(){
        val tracks=List(10000){a.copy(id="$it",file="$it.flac",location="content://media/external/audio/media/$it",folder="Music/"+it%100)}
        assertEquals(100,musicFolders(tracks).size)
        assertEquals(0,duplicateGroups(tracks).size)
        assertEquals(10000,remapIds(tracks.map{it.id},emptyMap()).size)
    }
    private val lines=listOf(Line(-1,"Where"),Line(-1,"Sunlight"),Line(-1,"Glows"))
    @Test fun onePointMovesEntireSong(){
        assertEquals(listOf(4300L,7900L,24000L),listOf(3300L,6900L,23000L).map{jumpTime(it,alignedOffset(3300,4300)!!,28000)})
        assertEquals(500,alignedOffset(2200,1700))
        assertNull(alignedOffset(0,-4))
    }
    @Test fun estimateFromOneLine(){
        val marks=estimateTimeline(lines,listOf(12000L,null,null),105000,null)!!
        assertEquals(12000L,marks.first())
        assertTrue(marks.last()<105000 && marks.zipWithNext().all{it.second>it.first})
        assertEquals(lines.map{it.text},parseLrc(stampLines(lines,marks)!!).map{it.text})
        assertNull(estimateTimeline(lines,listOf(12000L,null,null),0,null))
    }
    @Test fun preferRealTime(){
        val stamps=listOf(1000L,3200L,10150L)
        val source=lines.mapIndexed{i,line->line.copy(ms=stamps[i])}
        assertEquals(stamps,matchTimeline(lines,source))
        assertNull(matchTimeline(lines,source.reversed()))
        assertEquals(listOf(2100L,4300L,11250L),estimateTimeline(lines,listOf(2100L,null,null),20000,stamps))
        assertNull(estimateTimeline(lines,listOf(2100L,null,null),11000,stamps))
    }
    @Test fun gameLabelsAndHiRes(){
        assertEquals("Ticking Away" to "",a.copy(title="Ticking Away",artist="【无畏契约】2023").searchName())
        assertEquals("Weight of the World" to "",a.copy(title="Weight of the World 游戏《尼尔》",artist="【尼尔】").searchName())
        assertEquals("Sweet Dreams" to "",a.copy(title="X战警：天启 快银出场BGM 《Sweet Dreams》",artist="未知歌手").searchName())
        assertEquals("云烟成雨" to "房东的猫",a.copy(file="房东的猫 《云烟成雨》【Hi-res】.mp3",title="",artist="").searchName())
    }
    @Test fun verifyAcrossSources(){
        val x=Match("Ticking Away","VALORANT & Grabbitz & bbno$","A","",0,"","https://img.lrc.cx/a.jpg",source="LrcAPI")
        val y=x.copy(artist="VALORANT, Grabbitz & bbno$",length=205000,image="",source="LRCLIB")
        assertTrue(reconcileDetails(listOf(x,y),204000).first().matchFor("Ticking Away","",204000).safe)
        for(other in listOf(y.copy(title="Ticking Away Live"),y.copy(artist="Else"),y.copy(length=216000)))
            assertFalse(reconcileDetails(listOf(x,other),204000).first().matchFor("Ticking Away","",204000).safe)
        assertEquals(0L,reconcileDetails(listOf(x,y,y.copy(length=250000)),204000).first().length)
    }
}
