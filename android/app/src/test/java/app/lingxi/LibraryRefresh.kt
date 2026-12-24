package app.lingxi

import androidx.compose.foundation.lazy.LazyListScope
import java.lang.reflect.Proxy
import org.junit.Assert.*
import org.junit.Test

class LibraryRefresh {
    private fun song(n: Int) = Track(id = "id$n", location = "local", file = "file$n", title = "song$n")
    private val tracks = List(420, ::song)

    // Retain the actual lazy key callback until after a later frame was created.
    @Suppress("UNCHECKED_CAST")
    private fun provider(frame: LibraryFrame): () -> List<Any> {
        lateinit var read: () -> List<Any>
        val scope = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(LazyListScope::class.java)) { _, method, args ->
            if (method.name == "items") {
                val count = args[0] as Int
                val key = args[1] as (Int) -> Any
                read = { List(count, key) }
            }
            null
        } as LazyListScope
        scope.songItems(frame) { _, _ -> }
        return read
    }

    @Test fun emptyTo420AndBack() {
        val source = mutableListOf<Track>()
        val empty = provider(LibraryFrame(source))
        source.addAll(tracks)
        val full = provider(LibraryFrame(source))
        source.clear()
        assertTrue(empty().isEmpty())
        assertEquals(tracks.map { it.id + "#0" }, full())
        assertTrue(provider(LibraryFrame(source))().isEmpty())
    }

    @Test fun sortingFilteringAndLiveUpdatesDoNotMutateOldProviders() {
        val source = tracks.toMutableList()
        val readers = List(100) { n ->
            if (n % 2 == 0) source.reverse()
            source.removeAt(n)
            source.add(song(500 + n))
            val filtered = source.filterIndexed { index, _ -> index % (1 + n % 8) == 0 }
            provider(LibraryFrame(filtered)) to filtered.map { it.id + "#0" }
        }
        readers.reversed().forEach { (read, expected) -> assertEquals(expected, read()) }
    }

    @Test fun duplicateSongsHaveDistinctStableKeysAndMatchingPlaybackOrder() {
        val frame = LibraryFrame(listOf(song(8), song(2), song(8)))
        assertEquals(listOf("id8#0", "id2#0", "id8#1"), provider(frame)())
        frame.rows.forEachIndexed { i, row -> assertSame(row.song, frame.songs[i]) }
    }

    @Test fun deepScrollRestoresAfterTemporaryEmptyAndInsertion() {
        val initial = LibraryFrame(tracks)
        val mark = PageMark(310, 14, initial.keys[310])
        assertTrue(provider(LibraryFrame(emptyList()))().isEmpty())
        val updated = LibraryFrame(listOf(song(800)) + tracks)
        assertEquals(311, mark.locate(updated.keys))
        assertEquals(initial.songs[310], updated.rows[311].song)
    }
}
