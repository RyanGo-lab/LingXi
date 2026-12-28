package app.lingxi

import org.junit.Test
import org.junit.Assert.*

class WriteRouteTest{
    @Test fun mediaRowToGrant(){
        val id=relativeDocumentId("external_primary","Music/收藏/","测试 (1).flac")!!
        assertEquals("primary:Music/收藏/测试 (1).flac",id)
        assertTrue(treeCovers("primary:Music",id))
        assertTrue(treeCovers("primary:Music/收藏",id))
        assertFalse(treeCovers("primary:Music/收",id))
        assertFalse(treeCovers("primary:Music", "primary:Music2/测试 (1).flac"))
        assertFalse(treeCovers("A12B-C34D:Music",id))
        val sd=relativeDocumentId("a12b-c34d","Music/","song.mp3")!!
        assertTrue(treeCovers("A12B-C34D:Music",sd))
    }
    @Test fun refuseAmbiguity(){
        assertNull(relativeDocumentId("external","Music/","x.mp3"))
        assertNull(relativeDocumentId("external_primary","../Music/","x.mp3"))
        assertNull(relativeDocumentId("external_primary","Music/","../x.mp3"))
        assertFalse(treeCovers("primary:Music","primary:Music/../outside.mp3"))
    }
}
