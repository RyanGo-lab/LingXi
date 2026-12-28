package app.lingxi

import org.junit.Test
import org.junit.Assert.*

class PlaylistTransferTest {
    private val a=Track(id="id1",title="潮声",artist="聆汐",file="聆汐 - 潮声.flac",location="content://local/1",duration=159000)
    private val b=a.copy(id="id2",title="潮声 (Live)",file="潮声 (Live).mp3",location="content://local/2")
    private val index=SongIndex(listOf(a,b))
    @Test fun csv(){
        val rows=parseCollection("序号,歌手,歌曲名称,专辑,时长\n1,聆汐,潮声 [Hi-Res],\"春,夏\",02:39","a.csv")
        assertEquals("春,夏",rows.single().album)
        assertEquals("id1",index.match(rows.first()).match)
        assertEquals(159000L,rows.first().time)
    }
    @Test fun noSubstitutions(){
        for(s in listOf("潮声","另一人 - 潮声","聆汐 - 潮声 (伴奏)","未入库的歌"))assertNull(index.match(parseCollection(s).single()).match)
        assertEquals("id2",index.match(parseCollection("潮声 (Live) - 聆汐").single()).match)
        assertEquals("id1",index.match(parseCollection("1. 聆汐 - 潮声.flac").single()).match)
        assertNull(SongIndex(listOf(a,a.copy(id="dup"))).match(a.portable()).match)
        assertNull(index.match(a.portable().copy(time=222000)).match)
    }
    @Test fun slots(){
        val s=ImportSong("夏,秋","作者",10000,"新专辑")
        val slots=listOf("id1",s.pending(),"id1","id2")
        assertEquals(slots,Playlist(name="例",ids=savedSlots(slots)).members())
        assertEquals(s,ImportSong.read(slots[1]))
        val parsed=parseCollection(portableM3u(slots,listOf(a,b).associateBy{it.id}),"list.m3u8")
        assertEquals(listOf("id1",null,"id1","id2"),parsed.map{index.match(it).match})
        assertEquals("海 (3)",playlistName("海",listOf("海","海 (2)")))
    }
}
