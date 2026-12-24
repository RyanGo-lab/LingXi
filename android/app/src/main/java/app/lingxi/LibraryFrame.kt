package app.lingxi

import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable

// A lazy provider may still be measured after a newer query has completed.
// Give each provider its own frozen playback order and stable occurrence keys.
internal class LibraryFrame(input: List<Track>,val folders:List<MusicFolder> = emptyList()) {
    val songs = input.toList()
    val keys = occurrenceKeys(songs.map { it.id })
    val rows = songs.zip(keys) { song, key -> Row(song, key) }
    data class Row(val song: Track, val key: String)
}

internal fun LazyListScope.songItems(
    frame: LibraryFrame,
    content: @Composable LazyItemScope.(Int, Track) -> Unit
) {
    itemsIndexed(frame.rows, key = { _, row -> row.key }) { index, row ->
        content(index, row.song)
    }
}
