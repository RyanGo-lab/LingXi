package app.lingxi

import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract as Docs
import android.provider.MediaStore
import android.app.RecoverableSecurityException
import android.content.IntentSender
import java.io.*
import java.security.MessageDigest
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// A MediaStore scan yields content://media/... while a persisted folder grant belongs
// to the document provider. Resolve the current row, never search by filename.
private const val STORAGE="com.android.externalstorage.documents"
internal fun relativeDocumentId(volume:String,path:String,name:String):String?{
    if(name.isBlank() || '/' in name || name=="." || name==".." || path.startsWith('/'))return null
    val segments=path.trimEnd('/').split('/')
    if(segments.any{it=="." || it==".."})return null
    val disk=when{
        volume=="external_primary"->"primary"
        volume.matches(Regex("[a-zA-Z0-9]+(-[a-zA-Z0-9]+)+"))->volume.uppercase(java.util.Locale.ROOT)
        else->return null
    }
    return disk+":"+(segments.filter{it.isNotEmpty()}+name).joinToString("/")
}
internal fun treeCovers(root:String,id:String):Boolean{
    if(root.isBlank() || id.isBlank())return false
    if(id.substringAfter(':').split('/').any{it=="." || it==".."})return false
    return root==id || id.startsWith(root.trimEnd('/')+"/") || root.endsWith(":") && id.startsWith(root)
}
private fun Lingxi.localDocument(source:Uri):Uri?{
    if(source.authority==STORAGE && Docs.isDocumentUri(this,source))return source
    if(source.authority!=MediaStore.AUTHORITY || Build.VERSION.SDK_INT<29)return null
    // Resolve the exact MediaStore row first. Some providers deny getDocumentUri
    // without a grant on the standalone document even when the tree is writable.
    val mapped=runCatching{
        contentResolver.query(source,arrayOf("volume_name","relative_path","_display_name"),null,null,null)?.use{row->
            if(!row.moveToFirst())return@use null
            val id=relativeDocumentId(row.getString(0).orEmpty(),row.getString(1)?:return@use null,
                row.getString(2).orEmpty())?:return@use null
            Docs.buildDocumentUri(STORAGE,id)
        }
    }.getOrNull()
    return mapped?:runCatching{MediaStore.getDocumentUri(this,source)}.getOrNull()?.takeIf{it.authority==STORAGE}
}
internal sealed interface Access {
    data class Ready(val uri:Uri):Access
    data class Consent(val sender:IntentSender):Access
    data class Folder(val hint:Uri?):Access
}
internal fun Lingxi.probe(source:Uri,afterFolder:Boolean=false):Access {
    val media=if(source.authority==MediaStore.AUTHORITY)source
        else if(Build.VERSION.SDK_INT>=29 && Docs.isDocumentUri(this,source))
            runCatching{MediaStore.getMediaUri(this,source)}.getOrNull() else null
    val local=localDocument(source)?:media?.let{localDocument(it)}
    val options=linkedSetOf<Uri>()
    val grants=contentResolver.persistedUriPermissions.filter{it.isWritePermission && it.isReadPermission}
    for(doc in listOfNotNull(local,source).distinct()){
        if(!Docs.isDocumentUri(this,doc))continue
        val id=Docs.getDocumentId(doc)
        grants.filter{it.uri.authority==doc.authority && Docs.isTreeUri(it.uri)}.forEach{
            val root=Docs.getTreeDocumentId(it.uri)
            if(treeCovers(root,id))options.add(Docs.buildDocumentUriUsingTree(it.uri,id))
        }
        val single=Docs.buildDocumentUri(requireNotNull(doc.authority),id)
        if(grants.any{it.uri==single})options.add(single)
    }
    options.add(source)
    if(media!=null)options.add(media)
    var legacy:IntentSender?=null
    for(uri in options){
        try{
            // Do not truncate anything until the complete edited copy passes verification.
            contentResolver.openFileDescriptor(uri,"rw")?.use{return Access.Ready(uri)}
        }catch(e:Exception){
            if(Build.VERSION.SDK_INT==29 && e is RecoverableSecurityException)
                legacy=e.userAction.actionIntent.intentSender
        }
    }
    val parent=local?.let{Docs.getDocumentId(it).substringBeforeLast('/',"")}
    // Request the individual MediaStore item directly. Do not chain a folder picker
    // and a second, unrelated write consent for the same item.
    legacy?.let{return Access.Consent(it)}
    if(Build.VERSION.SDK_INT>=30 && media!=null){
        runCatching{MediaStore.createWriteRequest(contentResolver,listOf(media)).intentSender}.getOrNull()
            ?.let{return Access.Consent(it)}
    }
    if(!afterFolder && !parent.isNullOrBlank() &&
        (Build.VERSION.SDK_INT<30 || !parent.substringAfter(':').equals("Download",true)))
        return Access.Folder(Docs.buildDocumentUri(STORAGE,parent))
    return Access.Folder(local?:source)
}

private val writes=Mutex()
private fun InputStream.fingerprint():ByteArray=use{
    val sha=MessageDigest.getInstance("SHA-256")
    val chunk=ByteArray(128*1024)
    while(true){val n=read(chunk);if(n<0)break;sha.update(chunk,0,n)}
    sha.digest()
}

internal fun replaceVerified(original:File,edited:File,read:()->InputStream,write:()->OutputStream){
    val before=original.inputStream().fingerprint()
    val expected=edited.inputStream().fingerprint()
    // Catch changes by another editor or a stale alias before opening the writer.
    check(read().fingerprint().contentEquals(before))
    fun publish(file:File,digest:ByteArray){
        write().use{out->file.inputStream().use{it.copyTo(out,128*1024)}}
        check(read().fingerprint().contentEquals(digest))
    }
    try{publish(edited,expected)}
    catch(e:Exception){
        if(!runCatching{read().fingerprint().contentEquals(before)}.getOrDefault(false)){
            try{publish(original,before)}catch(failed:Exception){throw RestoreNeeded(failed)}
        }
        throw e
    }
}
internal class NoWriteSpace:IOException()
internal class SourceChanged:IOException()
internal class RestoreNeeded(cause:Exception):IOException(cause)
internal fun Lingxi.backup(t:Track)=File(noBackupFilesDir,"original-"+UUIDSafe(t.id)+"."+t.file.substringAfterLast('.').lowercase())
private fun UUIDSafe(id:String)=java.util.UUID.nameUUIDFromBytes(id.toByteArray()).toString()

internal suspend fun Lingxi.writeOriginal(t:Track,dest:Uri,restore:Boolean=false)=writes.withLock{
    require(supportsDirectTagWrite(t.file))
    val old=backup(t)
    fun read()=requireNotNull(contentResolver.openInputStream(dest))
    fun output()=requireNotNull(contentResolver.openOutputStream(dest,"wt"))
    if(restore){
        check(old.isFile && old.length()>0)
        output().use{out->old.inputStream().use{it.copyTo(out,128*1024)}}
        check(old.inputStream().fingerprint().contentEquals(read().fingerprint()))
        db.written(t.id,old.length(),System.currentTimeMillis()/1000L)
        old.delete()
        return@withLock
    }
    if(old.exists())throw RestoreNeeded(IOException())
    val space=android.os.StatFs(noBackupFilesDir.path).availableBytes
    if(space<=t.size*2+24L*1024*1024)throw NoWriteSpace()
    val temp=File.createTempFile("tags-", ".tmp",cacheDir)
    val staging=File.createTempFile("source-", ".tmp",noBackupFilesDir)
    try{
        read().use{input->staging.outputStream().use{input.copyTo(it,128*1024);it.fd.sync()}}
        if(dest!=t.uri() && t.uri().authority==MediaStore.AUTHORITY){
            val current=contentResolver.openInputStream(t.uri())?:throw SourceChanged()
            if(!current.fingerprint().contentEquals(staging.inputStream().fingerprint()))throw SourceChanged()
        }
        val edits=mapOf("TITLE" to t.title,"ARTIST" to t.artist,"ALBUM" to t.album,"DATE" to t.year,
            "TRACKNUMBER" to t.number,"COMPOSER" to t.author,"LYRICS" to t.lyrics).filterValues{it.isNotBlank()}
        val pic=t.cover.takeIf{it.isNotEmpty()}?.let{
            val cover=File(it+"1000.jpg")
            if(!cover.isFile)throw FileNotFoundException("cover")
            cover.readBytes()
        }
        writeTagsChecked(staging,temp,edits,pic)
        check(staging.renameTo(old))
        try{
            replaceVerified(old,temp,::read,::output)
        }catch(e:RestoreNeeded){throw e}
        catch(e:Exception){old.delete();throw e}
        old.delete()
        db.written(t.id,temp.length(),System.currentTimeMillis()/1000L)
    }finally{temp.delete();staging.delete()}
}
