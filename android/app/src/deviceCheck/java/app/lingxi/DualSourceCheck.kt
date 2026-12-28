package app.lingxi

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34])
class DualSourceCheck {
    @Test fun readEditionAndUndoReplacement(){
        val rows=readItunes("""{"results":[
          {"trackName":"Example","artistName":"Artist","collectionArtistName":"Various Artists","collectionName":"OST","trackTimeMillis":120000,"artworkUrl100":"https://is1-ssl.mzstatic.com/a/100x100bb.jpg"},
          {"trackName":"Example","artistName":"Artist","collectionName":"Studio","trackTimeMillis":121000,"artworkUrl100":"https://is1-ssl.mzstatic.com/b/100x100bb.jpg"}
        ]}""")
        val top=rankRecordings(rows,"Example","Artist",120000L).first()
        assertEquals("Studio",top.album)
        assertTrue(top.image.endsWith("1000x1000bb.jpg"))
        val old=Track(location="content://sample",file="sample.mp3",title="Example",artist="Artist",cover="wrong")
        val fixed=old.copy(cover="official",album=top.album)
        assertEquals(old,fixed.applyChanges(decodeChanges(encodeChanges(diff(old,fixed))),true))
    }
    @Test fun parallelTrackRetainsOffsetAndSyllables(){
        val raw="[offset:100]\n[00:01.100]<00:01.100>Alpha\n[00:02.100]Beta"
        val row=JSONObject().put("tlyric",JSONObject().put("lyric","[00:01.10]甲\n[00:02]乙"))
        val result=parseLrc(withTranslation(raw,row))
        assertEquals(1000L,result.first().ms)
        assertEquals("Alpha\n甲",result.first().text)
        assertEquals(1000L,result.first().words.single().start)
        assertEquals("Beta\n乙",result.last().text)
    }
    @Test fun staleOrDuplicateTranslationCannotReplaceText(){
        val raw="[00:01]Alpha\n[00:01]甲\n[00:02]Beta"
        val row=JSONObject().put("translatedLyrics","[00:01]丙\n[00:12]乙")
        assertEquals(raw,withTranslation(raw,row))
    }
}
