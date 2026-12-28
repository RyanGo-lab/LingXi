package app.lingxi

import android.app.Application
import android.content.ContentUris
import android.content.Intent
import android.graphics.*
import android.media.MediaMetadataRetriever as Tags
import android.net.Uri
import android.provider.DocumentsContract as Docs
import android.provider.MediaStore
import androidx.media3.common.*
import androidx.room.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.json.JSONObject
import java.io.File
import java.util.UUID

internal val localAudioTypes=setOf("mp3","flac","wav","wave","m4a","mp4","alac","aac","opus","ogg","ape",
    "aif","aiff","aifc","au","snd","oga","mka","m4b","amr","ac3","eac3","ac4","adts","mp2")
interface AudioSource {fun uri():Uri}
@Entity(indices=[Index(value=["location"],unique=true),Index(value=["file"])])
data class Track(@PrimaryKey val id:String=UUID.randomUUID().toString(),val location:String,val file:String,
 val title:String,val artist:String="",val album:String="",val duration:Long=0,val size:Long=0,val rate:Int=0,
 val added:Long=System.currentTimeMillis(),val changed:Long=0,val folder:String="",val favorite:Boolean=false,
 val played:Long=0,val count:Int=0,val lyrics:String="",val offset:Int=0,val cover:String="",val locked:Boolean=false,
 val year:String="",val author:String="",val number:String="",val sampleRate:String="",val bits:String="",val trackGain:Float?=null,val albumGain:Float?=null,val peak:Float?=null):AudioSource{
 override fun uri()=Uri.parse(location)
 fun item(instance:String=UUID.randomUUID().toString())=MediaItem.Builder().setMediaId(id+"/"+instance).setUri(uri())
    .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setArtist(artist).setAlbumTitle(album).build()).build()
}
@Entity data class Playlist(@PrimaryKey val id:String=UUID.randomUUID().toString(),val name:String,val ids:String="",val artwork:String=""){
 fun members()=ids.split(',').filter{it.isNotBlank()}
}
data class NowCard(val title:String,val artist:String,val album:String,val cover:String)
data class QueueEntry(val id:String,val location:String,val title:String,val artist:String,val album:String){
 fun item(token:String)=MediaItem.Builder().setMediaId("$id/$token").setUri(Uri.parse(location))
    .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setArtist(artist).setAlbumTitle(album).build()).build()
}
@Dao interface Library {
 @Query("SELECT id, location, title, artist, album FROM Track WHERE id IN (:ids) AND id NOT IN (SELECT oldId FROM TrackAlias)")
 suspend fun queueRows(ids:List<String>):List<QueueEntry>
 @Query("SELECT id, location, size, changed, duration, file FROM Track WHERE trackGain IS NULL AND id NOT IN (SELECT oldId FROM TrackAlias) ORDER BY played DESC")
 suspend fun levelRows():List<LevelSource>
 @Query("UPDATE Track SET size=:bytes,changed=:stamp WHERE id=:id")
 suspend fun written(id:String,bytes:Long,stamp:Long)
 @Query("SELECT title,artist,cover,favorite FROM Track WHERE id=:id") suspend fun tideTrack(id:String):TideTrack?
 @Query("SELECT title,artist,album,cover FROM Track WHERE id=:id") fun nowCard(id:String):Flow<NowCard?>
 @Query("SELECT * FROM Track WHERE id NOT IN (SELECT oldId FROM TrackAlias)") suspend fun snapshot():List<Track>
 @Query("SELECT * FROM Track WHERE id NOT IN (SELECT oldId FROM TrackAlias) ORDER BY added DESC") fun all():Flow<List<Track>>
 @Query("SELECT * FROM Track WHERE id=(SELECT COALESCE(a.canonical,t.id) FROM Track t LEFT JOIN TrackAlias a ON t.id=a.oldId WHERE t.location=:uri)") suspend fun findUri(uri:String):Track?
 @Query("SELECT * FROM Track WHERE id=:id") suspend fun find(id:String):Track?
 @Query("""UPDATE Track SET trackGain=COALESCE(:trackDb,trackGain),albumGain=COALESCE(:albumDb,albumGain),peak=COALESCE(:trackPeak,peak)
    WHERE id=:id AND location=:uri AND changed=:stamp AND size=:bytes""")
 suspend fun gainOnly(id:String,uri:String,stamp:Long,bytes:Long,trackDb:Float?,albumDb:Float?,trackPeak:Float?):Int
 @Upsert suspend fun save(song:Track)
 @Query("SELECT * FROM Track WHERE file=:file AND id NOT IN (SELECT oldId FROM TrackAlias)") suspend fun byFile(file:String):List<Track>
 @Query("SELECT * FROM Playlist") suspend fun allLists():List<Playlist>
 @Query("SELECT * FROM TrackAlias") suspend fun aliases():List<TrackAlias>
 @Upsert suspend fun link(alias:TrackAlias)
 @Query("UPDATE TrackAlias SET canonical=:next WHERE canonical=:old") suspend fun relink(old:String,next:String)
 @Query("""SELECT * FROM Track WHERE id NOT IN (SELECT oldId FROM TrackAlias) AND file IN
    (SELECT file FROM Track WHERE id NOT IN (SELECT oldId FROM TrackAlias) GROUP BY file HAVING COUNT(*)>1)""")
 suspend fun collisions():List<Track>
 @Transaction suspend fun consolidate(proof:Map<String,String> = emptyMap()):Map<String,String>{
    val moved=mutableMapOf<String,String>()
    for(group in duplicateGroups(collisions(),proof)){
        val first=group.maxBy{(if(it.locked)4 else 0)+(if(it.lyrics.isNotBlank())2 else 0)+(if(it.validArt())1 else 0)}
        var master=first
        for(t in group)if(t.id!=first.id){
            master=mergedSong(master,t)
            moved[t.id]=first.id
            relink(t.id,first.id)
            link(TrackAlias(t.id,first.id))
        }
        save(master)
    }
    if(moved.isNotEmpty())for(list in allLists()){
        val members=remapIds(list.members(),moved).joinToString(","){it.second}
        if(members!=list.ids)save(list.copy(ids=members))
    }
    return aliases().associate{it.oldId to it.canonical}
 }
 @Transaction suspend fun saveScan(old:Track?,parsed:Track):Track?{
    val next=if(old==null){
        findUri(parsed.location)?.let{return it}
        val existing=byFile(parsed.file).firstOrNull{sameRecordingFile(it,parsed)}
        if(existing==null)parsed else mergedSong(existing,parsed)
    }else parsed.afterScan(old,find(old.id)?:return null)?:return null
    save(next)
    return next
 }
 @Insert suspend fun addLog(log:EditLog)
 @Query("SELECT * FROM EditLog WHERE trackId=:id ORDER BY entry DESC LIMIT 1") suspend fun latest(id:String):EditLog?
 @Query("SELECT reason FROM EditLog WHERE trackId=:id ORDER BY entry DESC LIMIT 1") fun lastReason(id:String):Flow<String?>
 @Delete suspend fun erase(log:EditLog)
 @Query("DELETE FROM EditLog WHERE trackId=:id") suspend fun clearLog(id:String)
 @Transaction suspend fun resetTracks(rows:List<Track>){
    for(t in rows){save(t);clearLog(t.id)}
 }
 @Transaction suspend fun revise(old:Track,edited:Track,reason:String):Boolean{
    val current=find(old.id)?:return false
    if(old.id!=edited.id || current.file!=old.file || current.location!=old.location)return false
    val changes=diff(old,edited)
    if(changes.isEmpty())return false
    val next=current.applyChanges(changes)?:return false
    if(current.locked!=old.locked && changes.any{it.key in 0..3})return false
    addLog(EditLog(trackId=current.id,reason=reason,delta=encodeChanges(changes)))
    save(next)
    return true
 }
 @Transaction suspend fun undo(id:String):Boolean{
    val log=latest(id)?:return false
    val current=find(id)?:return false
    val next=current.applyChanges(decodeChanges(log.delta),true)?:return false
    save(next)
    erase(log)
    return true
 }
 @Query("UPDATE Track SET title=:name WHERE id=:id AND title=:old AND locked=0")
 suspend fun tidy(id:String,old:String,name:String)
 @Transaction suspend fun fixOldNames(){
    for(t in snapshot())if(!t.locked && (hasHiName(t.file) || hasHiName(t.title) || "【】" in t.title)){
        val title=cleanTitle(t.title)
        if(t.title!=title && title.isNotBlank())tidy(t.id,t.title,title)
    }
 }
 @Query("""UPDATE Track SET
   cover=CASE WHEN cover=:oldCover AND :cover!='' THEN :cover ELSE cover END,
   lyrics=CASE WHEN lyrics='' THEN :words ELSE lyrics END,
   sampleRate=CASE WHEN :rate!='' THEN :rate ELSE sampleRate END,
   bits=CASE WHEN :depth!='' THEN :depth ELSE bits END,
   duration=CASE WHEN duration<=0 AND :dur>0 THEN :dur ELSE duration END WHERE id=:id""")
 suspend fun restore(id:String,oldCover:String,cover:String,words:String,rate:String,depth:String,dur:Long=0L)
 @Transaction suspend fun restoreAll(rows:List<Pair<Track,Track>>){
    for((old,t) in rows)restore(old.id,old.cover,t.cover,t.lyrics,t.sampleRate,t.bits,t.duration)
 }
 @Query("UPDATE Track SET duration=:dur WHERE id=:id AND duration<=0 AND :dur>0") suspend fun fixDuration(id:String,dur:Long)
 @Query("UPDATE Track SET favorite=NOT favorite WHERE id=:id") suspend fun like(id:String)
 @Query("UPDATE Track SET played=:now, count=count+1 WHERE id=:id") suspend fun heard(id:String,now:Long)
 @Query("UPDATE Track SET played=0,count=0 WHERE id=:id OR :id=''") suspend fun forget(id:String)
 @Query("UPDATE Track SET offset=offset+:amount WHERE id=:id") suspend fun shift(id:String,amount:Int)
 @Query("DELETE FROM Track WHERE id=:id OR id IN (SELECT oldId FROM TrackAlias WHERE canonical=:id)") suspend fun dropRecords(id:String)
 @Query("DELETE FROM TrackAlias WHERE canonical=:id") suspend fun unlink(id:String)
 @Transaction suspend fun remove(id:String){
    dropRecords(id)
    unlink(id)
 }
 @Query("SELECT * FROM Playlist ORDER BY name") fun lists():Flow<List<Playlist>>
 @Query("UPDATE Playlist SET ids=:next WHERE id=:id AND ids=:prior") suspend fun patchSlots(id:String,prior:String,next:String):Int
 @Query("UPDATE Track SET favorite=1 WHERE id IN (:ids)") suspend fun markFavorites(ids:List<String>)
 @Transaction suspend fun restorePortable(lists:List<Playlist>,likes:List<String>){
    lists.forEach{save(it)}
    likes.chunked(300).forEach{markFavorites(it)}
 }
 @Upsert suspend fun save(list:Playlist)
 @Delete suspend fun delete(list:Playlist)
}
@Database(entities=[Track::class,Playlist::class,EditLog::class,TrackAlias::class],version=3,exportSchema=false)
abstract class Store:RoomDatabase(){abstract fun dao():Library}

class Lingxi:Application(){
 internal val store by lazy {Room.databaseBuilder(this,Store::class.java,"lingxi.db").addMigrations(editMigration,aliasMigration).build()}
 val db by lazy {store.dao()}
 val prefs by lazy {getSharedPreferences("lingxi",MODE_PRIVATE)}
 internal val levels by lazy {LevelLibrary(this)}
 val musicRoots by lazy {MutableStateFlow(prefs.getStringSet("music.roots",null)?.toSet()
    ?:setOfNotNull(prefs.getString("tree",null)))}
 fun includeRoot(key:String,include:Boolean){
    val next=if(include)musicRoots.value+key else musicRoots.value-key
    prefs.edit().putStringSet("music.roots",next).remove("tree").apply()
    musicRoots.value=next
 }
 val scraper by lazy{Scraper(this)}
 val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
 val fileIndex by lazy{scope.async{indexFiles()}}
 val blocked by lazy{MutableStateFlow(prefs.getStringSet("folders.hidden",emptySet()).orEmpty().toSet())}
 val recovery=MutableStateFlow("")
 var repairTask:Job?=null
 val scan=MutableStateFlow("")
 var job:Job?=null
 val themes by lazy {
    val p=JSONObject(assets.open("palettes.json").bufferedReader().use{it.readText()}).getJSONArray("presets")
    List(p.length()){ i->
        val row=p.getJSONArray(i)
        Theme(row.getString(0),FloatArray(12){j->
            (Color.parseColor(row.getString(1+j/3)) shr (16-8*(j%3)) and 255)/255f
        })
    }
 }
 fun grant(uri:Uri){
    val read=Intent.FLAG_GRANT_READ_URI_PERMISSION
    runCatching{contentResolver.takePersistableUriPermission(uri,read or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)}
        .recoverCatching{contentResolver.takePersistableUriPermission(uri,read)}
 }
 fun picture(id:String,bytes:ByteArray):String{
    val o=BitmapFactory.Options().apply{inJustDecodeBounds=true}
    BitmapFactory.decodeByteArray(bytes,0,bytes.size,o)
    o.inJustDecodeBounds=false
    if(o.outWidth<=0 || o.outHeight<=0)return ""
    o.inSampleSize=imageSample(o.outWidth,o.outHeight)
    val b=BitmapFactory.decodeByteArray(bytes,0,bytes.size,o)?:return ""
    return storeImage(id,b)
 }
 fun storeImage(id:String,b:Bitmap):String{
    val stem=File(filesDir,id+System.nanoTime()).path
    for(edge in listOf(1000,160)){
        val k=minOf(1f,edge.toFloat()/maxOf(b.width,b.height))
        val image=Bitmap.createScaledBitmap(b,maxOf(1,(b.width*k).toInt()),maxOf(1,(b.height*k).toInt()),true)
        File(stem+edge+".jpg").outputStream().use{check(image.compress(Bitmap.CompressFormat.JPEG,90,it))}
        if(image!==b)image.recycle()
    }
    b.recycle()
    return stem
 }
 suspend fun readTrack(u:Uri,name:String="",size:Long=0,changed:Long=0,folder:String="",lrc:Uri?=null,jpg:Uri?=null,filter:Boolean=false):Track?{
    fileIndex.await()
    val mediaUri=if(u.authority=="com.android.externalstorage.documents" && android.os.Build.VERSION.SDK_INT>=31)
        runCatching{MediaStore.getMediaUri(this,u)}.getOrNull() else null
    suspend fun fromOtherRoot():Track?{
        if(!Docs.isTreeUri(u))return null
        val id=Docs.getDocumentId(u)
        for(key in musicRoots.value){
            val tree=Uri.parse(key)
            if(u.authority!=tree.authority || !containsDir(Docs.getTreeDocumentId(tree),id))continue
            val alt=Docs.buildDocumentUriUsingTree(tree,id)
            if(u!=alt)db.findUri(alt.toString())?.let{return it}
        }
        return null
    }
    val prev=db.findUri(u.toString())?:fromOtherRoot()?:mediaUri?.let{
        db.findUri(it.toString())?:it.lastPathSegment?.toLongOrNull()?.let{id->
            db.findUri(ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,id).toString())
                ?.takeIf{song->song.size==size && song.file==name && directoryKey(song.folder)==directoryKey(folder)}
        }
    }
    val dir=folder.ifBlank{prev?.folder.orEmpty()}.ifBlank{
        if(u.authority=="com.android.externalstorage.documents")runCatching{Docs.getDocumentId(u).substringBeforeLast('/',"")}.getOrDefault("") else ""
    }
    if(isBlocked(dir,blocked.value))return null
    if(prev!=null && (changed==0L || (prev.changed==changed && prev.size==size)) && prev.validArt() && prev.lyrics.isNotBlank() && prev.folder==dir && prev.duration>0L)return prev
    val file=name.ifBlank{runCatching{contentResolver.query(u,arrayOf("_display_name"),null,null,null)?.use{if(it.moveToFirst())it.getString(0) else null}}.getOrNull()?:u.lastPathSegment.orEmpty()}
    val (title,artist)=identify(file)
    val incoming=Track(location=u.toString(),file=file,title=title,artist=artist,folder=dir,size=size)
    val existing=if(prev==null)db.byFile(file) else emptyList()
    val key by lazy{localKey(incoming)}
    val before=prev?:existing.firstOrNull{sameRecordingFile(it,incoming) || (key!=null && key==localKey(it))}
    val t=before?:incoming
    if(before!=null && before.location!=incoming.location && before.validArt() && before.lyrics.isNotBlank() && before.folder.isNotBlank())return before
    val m=Tags()
    val parsed=try {
        m.setDataSource(this,u)
        fun get(k:Int)=m.extractMetadata(k).orEmpty().trim()
        val rawDuration=get(Tags.METADATA_KEY_DURATION).toLongOrNull()?:0
        val local=readLocal(t,u,m,lrc,jpg)
        val duration=rawDuration.takeIf{it>0}?:local.duration
        if(filter && duration in 1L..29999L && prefs.getBoolean("short",true))return null
        val levels=replayLevels(local.tags)
        val data=t.copy(trackGain=levels.track,albumGain=levels.album,peak=levels.peak,duration=duration.takeIf{it>0}?:t.duration,size=size.takeIf{it>0}?:t.size,changed=changed,file=file,folder=dir.ifBlank{t.folder},lyrics=local.lyrics,cover=local.cover,
            rate=get(Tags.METADATA_KEY_BITRATE).toIntOrNull()?:0,
            sampleRate=local.rate,
            bits=local.bits)
        val metaName=get(Tags.METADATA_KEY_TITLE)
        val metaArtist=get(Tags.METADATA_KEY_ARTIST).takeUnless(::descriptiveArtist).orEmpty()
        if(t.locked)data else data.copy(title=if(placeholderTitle(metaName) || metaName==file.substringBeforeLast('.') || '《' in metaName && name.isNotBlank() && '《' in file)title else cleanTitle(metaName),
            artist=metaArtist.ifBlank{artist}.ifBlank{t.artist},
            album=get(Tags.METADATA_KEY_ALBUM).takeIf(::usableAlbum)?:t.album,author=get(Tags.METADATA_KEY_AUTHOR).ifBlank{t.author},year=get(Tags.METADATA_KEY_YEAR).ifBlank{t.year},number=get(Tags.METADATA_KEY_CD_TRACK_NUMBER).ifBlank{t.number}).localIdentity(local.tags,true)
    }catch(e:Exception){
        val local=readLocal(t,u,null,lrc,jpg)
        if(filter && before==null && local.cover.isBlank() && local.lyrics.isBlank() && local.rate.isBlank() && local.duration<=0L)return null
        t.copy(lyrics=local.lyrics,cover=local.cover,bits=local.bits,sampleRate=local.rate,duration=local.duration.takeIf{it>0}?:t.duration).localIdentity(local.tags,true)
    }finally{runCatching{m.release()}}
    if(before!=null && parsed==before)return before
    currentCoroutineContext().ensureActive()
    return db.saveScan(before,parsed)
 }
 fun scanLibrary(directory:Uri?,roots:List<Uri> = listOfNotNull(directory)){
    if(job?.isActive==true)return
    job=scope.launch{
        var n=0;var skipped=0;var failures=0
        suspend fun add(uri:Uri,name:String,size:Long,date:Long,folder:String,lrc:Uri?=null,cover:Uri?=null){
            currentCoroutineContext().ensureActive()
            if(isBlocked(folder,blocked.value)){skipped++;return}
            if(runCatching{readTrack(uri,name,size,date,folder,lrc,cover,true)}.getOrNull()!=null)n++ else skipped++
            if((n+skipped)%10==0)scan.value="已检查 "+(n+skipped)+" 首"
        }
        scan.value="正在扫描…"
        try{
            if(roots.isEmpty()){
                val base=MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                val path=if(android.os.Build.VERSION.SDK_INT>=29)"relative_path" else "_data"
                val columns=mutableListOf("_id","_display_name","_size","date_modified",path)
                if(android.os.Build.VERSION.SDK_INT>=29)columns+="volume_name"
                contentResolver.query(base,columns.toTypedArray(),null,null,null)?.use{c->
                    while(c.moveToNext()){
                        val raw=c.getString(4).orEmpty()
                        val volume=if(columns.size>5)c.getString(5).orEmpty() else ""
                        val prefix=if(volume.isBlank() || volume=="external_primary" || volume=="external")"" else volume.uppercase(java.util.Locale.ROOT)+":"
                        val dir=if(path=="relative_path")prefix+raw.trimEnd('/') else raw.substringBeforeLast('/',"")
                        add(ContentUris.withAppendedId(base,c.getLong(0)),c.getString(1).orEmpty(),c.getLong(2),c.getLong(3),dir)
                    }
                }
            }else{
                data class Doc(val name:String,val uri:Uri,val size:Long,val date:Long)
                val visited=mutableSetOf<Pair<String?,String>>()
                suspend fun walk(tree:Uri,id:String,path:String){
                    currentCoroutineContext().ensureActive()
                    if(!visited.add(tree.authority to id))return
                    val files=mutableListOf<Doc>();val dirs=mutableListOf<Pair<String,String>>()
                    try{
                    requireNotNull(contentResolver.query(Docs.buildChildDocumentsUriUsingTree(tree,id),arrayOf("document_id","_display_name","mime_type","_size","last_modified"),null,null,null)).use{c->
                        while(c.moveToNext()){
                            currentCoroutineContext().ensureActive()
                            val key=c.getString(0);val name=c.getString(1).orEmpty()
                            if(c.getString(2)==Docs.Document.MIME_TYPE_DIR)dirs+=key to name
                            else files+=Doc(name,Docs.buildDocumentUriUsingTree(tree,key),c.getLong(3),c.getLong(4))
                        }
                    }
                    }catch(e:CancellationException){throw e}
                    catch(e:Exception){visited.remove(tree.authority to id);failures++;return}
                    val byName=files.associateBy{it.name.lowercase()}
                    val index=byName.mapValues{it.value.uri}
                    for(f in files)if(f.name.substringAfterLast('.').lowercase() in localAudioTypes)
                        add(f.uri,f.name,f.size,f.date,path,sideLyric(index,f.name),sideArt(index,f.name))
                    for((key,name) in dirs){currentCoroutineContext().ensureActive();walk(tree,key,path+"/"+name)}
                }
                for(tree in roots.distinct()){
                    val id=Docs.getTreeDocumentId(tree)
                    walk(tree,id,id)
                }
            }
            scan.value="入库或已存在 $n 首，过滤或无法读取 $skipped 首"+if(failures>0)"，$failures 个目录不可读，请重新授权" else ""
        }catch(e:CancellationException){scan.value="已停止扫描"}catch(e:Exception){scan.value="扫描中止，请检查文件权限"}
    }
 }
}