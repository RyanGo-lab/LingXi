package app.lingxi

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

// Keep the retired row (including edits) intact. Only the representative is shown in the library.
@Entity data class TrackAlias(@PrimaryKey val oldId:String,val canonical:String)
val aliasMigration=object:Migration(2,3){
    override fun migrate(db:SupportSQLiteDatabase){
        db.execSQL("CREATE INDEX IF NOT EXISTS index_Track_file ON Track(file)")
        db.execSQL("CREATE TABLE IF NOT EXISTS TrackAlias (oldId TEXT NOT NULL PRIMARY KEY, canonical TEXT NOT NULL)")
    }
}
private val mediaId=Regex("""^content://(?:media/(?:external|external_primary)/audio/media/|com\.android\.providers\.media\.documents/document/audio(?:%3A|:))(\d+)$""",RegexOption.IGNORE_CASE)
fun systemId(location:String)=mediaId.matchEntire(location)?.groupValues?.get(1)
fun sameRecordingFile(a:Track,b:Track):Boolean{
    if(a.location==b.location)return true
    if(a.file.isBlank() || a.file!=b.file)return false
    if(a.size>0 && b.size>0 && a.size!=b.size)return false
    if(a.duration>0 && b.duration>0 && kotlin.math.abs(a.duration-b.duration)>1000)return false
    val x=systemId(a.location);val y=systemId(b.location)
    if(x!=null && x==y)return true
    val dir=directoryKey(a.folder)
    if(dir.isBlank() || dir!=directoryKey(b.folder))return false
    fun known(t:Track)=systemId(t.location)!=null || t.location.startsWith("content://com.android.externalstorage.documents/") ||
        t.location.startsWith("file:///storage/emulated/0/")
    if(!known(a) || !known(b))return false
    if(x!=null && y!=null && x!=y)return false
    return (a.size>0 && a.size==b.size) || (a.duration>0 && a.duration==b.duration)
}
fun mergedSong(keep:Track,other:Track):Track{
    val prefer=other.locked && !keep.locked
    val text=if(keep.lyrics.isBlank() && other.lyrics.isNotBlank())other else keep
    return keep.copy(title=if(prefer)other.title else keep.title,
        artist=if(prefer)other.artist else keep.artist.ifBlank{other.artist},
        album=if(prefer)other.album else keep.album.ifBlank{other.album},
        author=keep.author.ifBlank{other.author},number=keep.number.ifBlank{other.number},
        year=keep.year.ifBlank{other.year},locked=keep.locked || other.locked,
        lyrics=text.lyrics,offset=text.offset,folder=keep.folder.ifBlank{other.folder},
        size=maxOf(keep.size,other.size),duration=keep.duration.takeIf{it>0}?:other.duration,
        cover=if(!keep.validArt() && other.validArt())other.cover else keep.cover,
        favorite=keep.favorite || other.favorite,played=maxOf(keep.played,other.played),
        count=(keep.count.toLong()+other.count).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
}
fun duplicateGroups(songs:List<Track>,proof:Map<String,String> = emptyMap()):List<List<Track>>{
    val result=mutableListOf<List<Track>>()
    for(rows in songs.groupBy{it.file}.values){
        if(rows.size<2)continue
        val groups=mutableListOf<MutableList<Track>>()
        for(song in rows.sortedBy{it.added}){
            val group=groups.firstOrNull{g->g.all{sameRecordingFile(it,song) || proof[it.id]!=null && proof[it.id]==proof[song.id]}}
            if(group!=null)group.add(song) else groups.add(mutableListOf(song))
        }
        result+=groups.filter{it.size>1}
    }
    return result
}

// Only probe already-colliding local names. Compare real files, never pipe handles or cloud placeholders.
fun Lingxi.localKey(song:Track):String?{
    val u=song.uri()
    if(u.authority !in setOf("media","com.android.externalstorage.documents","com.android.providers.media.documents"))return null
    return runCatching{
        contentResolver.openFileDescriptor(u,"r")?.use{
            val s=android.system.Os.fstat(it.fileDescriptor)
            if(android.system.OsConstants.S_ISREG(s.st_mode) && s.st_ino>0 && s.st_size>0)
                "${s.st_dev}/${s.st_ino}/${s.st_size}" else null
        }
    }.getOrNull()
}
suspend fun Lingxi.indexFiles():Map<String,String>{
    val proof=mutableMapOf<String,String>()
    for(group in db.collisions().groupBy{it.file}.values){
        if(group.size<2 || group.all{sameRecordingFile(group.first(),it)})continue
        for(song in group)localKey(song)?.let{proof[song.id]=it}
    }
    return db.consolidate(proof)
}

// Collapse duplicate *sources*, retaining repeated plays deliberately added from one source.
fun remapIds(ids:List<String>,alias:Map<String,String>,removeRepeats:Boolean=false):List<Pair<Int,String>>{
    val first=mutableMapOf<String,String>()
    return ids.mapIndexedNotNull{i,old->
        val id=alias[old]?:old
        val seen=first.putIfAbsent(id,old)
        if(seen==null || !removeRepeats && seen==old)i to id else null
    }
}
