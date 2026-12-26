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

// A permission belongs to a URI, not to the filename displayed in the library.
internal fun Lingxi.destinations(source:Uri):List<Uri>{
    val options=linkedSetOf(source)
    if(Docs.isDocumentUri(this,source)){
        val id=Docs.getDocumentId(source)
        options.add(Docs.buildDocumentUri(source.authority!!,id))
        contentResolver.persistedUriPermissions.filter{it.isWritePermission && it.uri.authority==source.authority && Docs.isTreeUri(it.uri)}.forEach{
            val root=Docs.getTreeDocumentId(it.uri)
            if(id==root || id.startsWith(root.trimEnd('/')+"/") || root.endsWith(":") && id.startsWith(root))
                options.add(Docs.buildDocumentUriUsingTree(it.uri,id))
        }
        if(Build.VERSION.SDK_INT>=29)runCatching{MediaStore.getMediaUri(this,source)}.getOrNull()?.let{options.add(it)}
    }
    return options.toList()
}

internal sealed interface Access {
    data class Ready(val uri:Uri):Access
    data class Consent(val sender:IntentSender):Access
    data object Folder:Access
}
internal fun Lingxi.probe(source:Uri):Access {
    val options=destinations(source)
    for(uri in options){
        try{
            // Never use "w" or "wt" for an access probe.
            contentResolver.openFileDescriptor(uri,"rw")?.use{return Access.Ready(uri)}
        }catch(e:Exception){
            if(Build.VERSION.SDK_INT==29 && e is RecoverableSecurityException)
                return Access.Consent(e.userAction.actionIntent.intentSender)
        }
    }
    if(Build.VERSION.SDK_INT>=30)options.firstOrNull{it.authority==MediaStore.AUTHORITY}?.let{
        runCatching{MediaStore.createWriteRequest(contentResolver,listOf(it)).intentSender}.getOrNull()?.let{sender->return Access.Consent(sender)}
    }
    return Access.Folder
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
    require(space>t.size*2+24L*1024*1024)
    val temp=File.createTempFile("tags-", ".tmp",cacheDir)
    val staging=File.createTempFile("source-", ".tmp",noBackupFilesDir)
    try{
        read().use{input->staging.outputStream().use{input.copyTo(it,128*1024);it.fd.sync()}}
        val edits=mapOf("TITLE" to t.title,"ARTIST" to t.artist,"ALBUM" to t.album,"DATE" to t.year,
            "TRACKNUMBER" to t.number,"COMPOSER" to t.author,"LYRICS" to t.lyrics).filterValues{it.isNotBlank()}
        val pic=t.cover.takeIf{it.isNotEmpty()}?.let{File(it+"1000.jpg").takeIf{it.isFile}?.readBytes()}
        staging.inputStream().buffered().use{writeTagsChecked(t.file,it,temp,edits,pic)}
        check(staging.renameTo(old))
        try{
            replaceVerified(old,temp,::read,::output)
        }catch(e:RestoreNeeded){throw e}
        catch(e:Exception){old.delete();throw e}
        old.delete()
        db.written(t.id,temp.length(),System.currentTimeMillis()/1000L)
    }finally{temp.delete();staging.delete()}
}
