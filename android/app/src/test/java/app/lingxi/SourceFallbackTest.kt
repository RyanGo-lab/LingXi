package app.lingxi

import org.junit.Test
import org.junit.Assert.*

class SourceFallbackTest {
    @Test fun quotedVideoTitles(){
        val old=Track(location="x",file="《英雄联盟：双城之战Ⅱ》第一幕「Sucker」.mp3",title="英雄联盟：双城之战Ⅱ",artist="第一幕「Sucker」")
        assertEquals("Sucker" to "",old.localIdentity(emptyMap(),true).searchName())
        assertEquals("Born a Stranger" to "",identify("《去月球》「Born a Stranger」.mp3"))
        assertEquals("Fool For You" to "KASTRA",identify("「宝藏神曲」Fool For You - KASTRA 【Hi-Res】.mp3"))
        assertEquals("Wasteland" to "", identify("散头发的爆爆很美「Wasteland」.mp3"))
        assertEquals("看见" to "",identify("黑神话：悟空「看见」《杜比全景声》.mp3"))
        assertEquals("His Theme" to "",identify("《传说之下》His Theme【Hi-Res】.flac"))
        assertEquals("那些年" to "胡夏",identify("胡夏『那些年』.flac"))
        assertTrue(Track(location="a",file="x.mp3",title="x",artist="",folder="Music/EZ/",album="EZ").folderAlbum())
    }
    @Test fun crossSourceProof(){
        val art=Match("Wasteland","Royal","Soundtrack","",160000,"",image="https://is1.mzstatic.com/cover.jpg",source="Apple Music")
        val timing=art.copy(source="LRCLIB",image="")
        assertFalse(art.confirmedArt(listOf(art),"Wasteland","",162000,""))
        assertTrue(art.confirmedArt(listOf(art,timing),"Wasteland","",162000,""))
        assertFalse(art.confirmedArt(listOf(timing.copy(artist="X")),"Wasteland","",162000,""))
        assertTrue(art.copy(title="Wasteland (from Arcane)").canAutoCover("Wasteland","",160000,""))
        assertFalse(art.copy(title="Wasteland (from Arcane Live)").canAutoCover("Wasteland","",160000,""))
    }
    @Test fun keepExistingFields(){
        val t=Track(location="x",file="one.mp3",title="one",artist="Keep",lyrics="original",album="album")
        assertFalse(t.unknownIdentity())
        val found=t.copy(title="new",artist="Other",lyrics="new",album="new",cover="cover")
        assertEquals(t.copy(cover="cover"),t.onlyMissing(found))
        assertTrue(t.copy(artist="未知歌手").unknownIdentity())
        assertEquals("Other",t.copy(artist="未知歌手").onlyMissing(found).artist)
    }
    @Test fun crossCatalogOrder(){
        val a=Match("Song","Artist","Greatest Hits","",200000,"",image="x",source="Apple Music")
        val b=a.copy(album="Original",source="MusicBrainz",release="id",verifiedRelease=true)
        assertEquals(listOf(b,a),combinedResults(listOf(a,b,b),"Song","Artist",200000,""))
    }
    @Test fun oldVideoTagSearch(){
        val t=Track(location="x",file="黑神话「看见」《杜比全景声》.mp3",title="杜比全景声",artist="黑神话「看见」")
        assertEquals("看见" to "",t.searchName())
    }
    @Test fun independentCooldownAndRetryAfter(){
        val sources=SourceLimits()
        val first=sources.gate("itunes.apple.com")
        first.fail(429,1200L,retryDelay("100",1200L))
        assertEquals(99000L,first.remaining(2200L))
        assertEquals(0L,sources.gate("lrclib.net").remaining(2200L))
        first.fail(503,102000L,0L)
        assertEquals(30000L,first.remaining(102000L))
        first.ok()
        assertEquals(0L,first.remaining(102000L))
    }
    @Test fun albumAndArtistFallback(){
        val song=Track(location="test",file="【千与千寻｜久石让】《那个夏天》—宫崎骏动画电影《千与千寻》原声带【Hi-Res】.flac",
            title="那个夏天",artist="<unknown>")
        assertEquals("那个夏天" to "久石让",song.searchName())
        assertEquals("久石让",song.localIdentity(emptyMap(),true).artist)
        val alt=Match("曲目","歌手","专辑","",200000,"",image="https://p1.music.126.net/a.jpg",source="LrcAPI")
        assertTrue(alt.alternateArt("曲目","歌手",201000,"",false))
        assertFalse(alt.alternateArt("曲目","他人",201000,"",true))
        assertFalse(alt.alternateArt("曲目","歌手",201000,"其他专辑",true))
        assertFalse(alt.copy(image="").alternateArt("曲目","歌手",201000,"",true))
        assertFalse(alt.copy(title="曲目 (DJ版)").alternateArt("曲目","歌手",201000,"",true))
    }
    @Test fun reviewIsStableAcrossDifferentRuns(){
        val existing=listOf("one","two")
        assertEquals(existing,updateReview(existing,"two",true))
        assertEquals(existing,updateReview(existing,"three",false))
        assertEquals(listOf("two"),updateReview(existing,"one",false))
        assertFalse(WorkPlan(existing,Goal.BOTH,true,false).fingerprint)
    }
    @Test fun printAmbiguityDoesNotOverwrite(){
        val first=PrintHit("Track","Artist",.96)
        assertNull(uniquePrint(listOf(first,first.copy(artist="Singer",score=.91))))
        assertNull(uniquePrint(listOf(first.copy(score=.55))))
        assertEquals(first,uniquePrint(listOf(first,first.copy(score=.90))))
    }
}
