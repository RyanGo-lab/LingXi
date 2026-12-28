package app.lingxi

import org.junit.Assert.*
import org.junit.Test

class ScrapeQualityTest {
    private val song=Track(location="test",file="胡夏《那些年》【Hi-res】.flac",title="胡夏《那些年》【Hi-res】",
        artist="<unknown>",album="Music.2024",duration=372400L)
    private val own=Match("那些年","胡夏","燃点","2012",369867L,"","https://is1-ssl.mzstatic.com/image/thumb/a/1000x1000bb.jpg",source="Apple Music")
    private val ost=own.copy(album="那些年，我们一起追的女孩",collectionArtist="群星",year="2011",length=371080L)
    @Test fun filenameBeatsUnknownArtist(){
        assertEquals("那些年" to "胡夏",song.searchName())
        val fixed=song.localIdentity(emptyMap(),true)
        assertEquals("胡夏",fixed.artist)
        assertEquals("那些年",fixed.title)
        assertFalse(usableAlbum(fixed.album))
        assertEquals(song.file,fixed.file)
        assertEquals(song.copy(locked=true),song.copy(locked=true).localIdentity(emptyMap(),true))
    }
    @Test fun videoTitles(){
        val cases=mapOf(
            "【Hi-Res无损】田馥甄《小幸运》.mp3" to ("小幸运" to "田馥甄"),
            "杨宗纬《一次就好》百万豪装录音棚大声听【Hi-res】.flac" to ("一次就好" to "杨宗纬"),
            "《One Last Kiss》宇多田光【杜比全景声】.mp3" to ("One Last Kiss" to "宇多田光"),
            "在百万级录音棚带来今天最后一首歌曲《轨迹》谢谢【Hi-Res】.flac" to ("轨迹" to ""),
            "《X战警：天启》快银出场BGM《Sweet Dreams》【Hi-Res百万级录音棚试听】.mp3" to ("Sweet Dreams" to ""),
            "《火影忍者》OP3《青鸟》——生物股长.flac" to ("青鸟" to "生物股长"),
            "02 - 歌手 - 作品 (Live)【4K】.m4a" to ("作品 (Live)" to "歌手"),
            "《花之舞》Flower Dance（钢琴版）——DJ Okawari.flac" to ("Flower Dance（钢琴版）" to "DJ Okawari"),
            "《Legends Never Die》英雄联盟2017全球总决.flac" to ("Legends Never Die" to ""))
        cases.forEach{(file,result)->assertEquals(file,result,identify(file))}
    }
    @Test fun albumHintHasPriorityOtherwisePreferArtist(){
        assertEquals(own,rankRecordings(listOf(ost,own),"那些年","胡夏",372400).first())
        assertEquals(ost,rankRecordings(listOf(own,ost),"那些年","胡夏",372400,ost.album).first())
        assertTrue(own.canAutoCover("那些年","胡夏",372400,""))
        assertFalse(ost.canAutoCover("那些年","胡夏",372400,own.album))
        assertFalse(own.copy(source="LrcAPI").canAutoCover("那些年","胡夏",372400,""))
        assertFalse(own.copy(album="精选合集").canAutoCover("那些年","胡夏",372400,""))
        assertFalse(own.copy(artist="别人").canAutoCover("那些年","胡夏",372400,""))
        assertFalse(own.copy(title="那些年 (DJ版)").canAutoCover("那些年","胡夏",372400,""))
    }
    @Test fun timingToleranceIsForArtOnly(){
        assertTrue(own.canAutoCover("那些年","胡夏",380000,""))
        assertFalse(own.matchFor("那些年","胡夏",380000).safe)
    }
    @Test fun nativeTranslationsRetainSyllablesAndOffset(){
        val raw="[offset:100]\n[00:02.100]<00:02.100>Alpha\n[00:04.100]Beta"
        val edition="[00:12]Alpha\n[00:12]甲\n[00:14]Beta\n[00:14]乙"
        val result=parseLrc(translatedEdition(raw,edition))
        assertEquals("Alpha\n甲",result.first().text)
        assertEquals(2000L,result.first().words.first().start)
        assertEquals(4000L,result.last().ms)
        assertEquals(raw,translatedEdition(raw,edition.replace("Beta","Gamma")))
        assertEquals(raw,translatedEdition(raw,edition.replace("Alpha","Delta")))
        assertFalse(needsChinese(translatedEdition(raw,edition)))
        assertTrue(needsChinese(raw))
    }
    @Test fun existingTranslationsAndForeignOriginalStayIntact(){
        val raw="[00:01]Alpha\n[00:01]原译\n[00:02]Beta"
        val fixed=parallelChinese(raw,"[00:01]错误\n[00:02]乙")
        assertEquals("Alpha\n原译",parseLrc(fixed).first().text)
        val converted=readableLyrics(listOf(Line(0,"夢を\n夢"))){it.replace("夢","梦")}
        assertEquals("夢を\n梦",converted.first().text)
        assertEquals("梦",readableLyrics(listOf(Line(0,"夢"))){it.replace("夢","梦")}.first().text)
    }
    @Test fun lrcHeaderAndTitleMustAgree(){
        val track=song.copy(file="track01.flac",title="Track01",lyrics="[ti:例曲]\n[ar:例子]\n[al:示例]")
        assertEquals("例子",track.localIdentity(emptyMap(),true).artist)
        assertEquals("<unknown>",track.copy(title="另一首").localIdentity(emptyMap(),true).artist)
        assertEquals("《火影忍者》OP3" to "",identify("《火影忍者》OP3.mp3"))
        assertEquals("作品" to "歌手",identify("百万录音棚 歌手《作品》.mp3"))
        val previous=song.copy(file="《One Last Kiss》宇多田光【杜比全景声】.mp3",title="One Last Kiss 宇多田光【杜比全景声】")
        val fixed=previous.localIdentity(emptyMap(),true)
        assertEquals("One Last Kiss" to "宇多田光",fixed.searchName())
    }
    @Test fun parallelFilesAreNotPrimaryLyrics(){
        val files=mapOf("x.zh.lrc" to "translation","x.en.lrc" to "original")
        assertEquals("original",sideLyric(files,"x.flac"))
        assertEquals("translation",translatedSide(files,"x.flac"))
    }
}
