package app.lingxi

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class FinishTest{
    private val source="https://api.lrc.cx/cover?title=Two"
    @Test fun coverUpgrade(){
        val link="http://p2.music.126.net/a==/file.jpg?size=200%20px"
        assertEquals("https"+link.drop(4),artLocation(source,source,link))
        assertEquals("https://api.lrc.cx/path/a",artLocation(source,source,"/path/a"))
        assertEquals("https://is1-ssl.mzstatic.com/file",artLocation(source,source,"//is1-ssl.mzstatic.com/file"))
        val archive="https://coverartarchive.org/release/123/front-500"
        assertEquals("https://ia123.archive.org/img",artLocation(archive,archive,"http://ia123.archive.org/img"))
    }
    @Test fun rejectForeignDestinations(){
        for(link in listOf(null,"","https://music.126.net.example.org/a","http://127.0.0.1/x","file:///tmp/a",
            "https://music.126.net:888/a","https://fake@music.126.net/a","https://music.126.net@fake.io/a"))
            assertNull(artLocation(source,source,link))
    }
    private fun library()=List(294){Track(id="id$it",location="file:///$it",file="$it",title="Same")}
    @Test fun stablePermutation(){
        val rows=library()
        val a=shuffledTracks(rows,173L)
        assertEquals(rows.size,a.size)
        assertEquals(rows.toSet(),a.toSet())
        assertNotEquals(a,rows)
        assertEquals(a,shuffledTracks(rows.reversed(),173L))
        assertNotEquals(a,shuffledTracks(rows,687L))
        assertEquals(a.drop(1),shuffledTracks(rows-a.first(),173L))
    }
    @Test fun editsDoNotReshuffle(){
        val rows=library()
        assertEquals(shuffledTracks(rows,1L).map{it.id},shuffledTracks(rows.map{it.copy(title="new",cover="x",played=12)},1L).map{it.id})
    }
    @Test fun transientBandReturnsToActualGain(){
        val m=SoundMeter()
        val a=Spectrum(ms=10,rms=.12f,hit=.7f,bins=FloatArray(96).apply{this[2]=.7f})
        m.step(a,.04f)
        assertTrue(m.travel.first()>.1f)
        assertTrue(m.travel.drop(1).all{it==0f})
        repeat(180){m.step(a,.04f)}
        assertEquals(0f,m.travel[0],.002f)
        m.step(a.copy(ms=20,bins=FloatArray(96)),.04f)
        assertTrue(m.travel[0]<0f)
        repeat(90){m.step(null,.04f)}
        assertTrue(m.travel.all{it==0f})
    }
    @Test fun pauseSeekAndLimits(){
        val m=SoundMeter()
        repeat(200){i->
            m.step(Spectrum(i.toLong(),rms=.5f,bins=FloatArray(96){if(i%5<3)1f else 0f}),.016f)
            assertTrue(m.travel.all{abs(it)<=1f})
        }
        m.clear()
        assertTrue(m.travel.all{it==0f})
        assertEquals(0f,m.impact,0f)
    }
}
