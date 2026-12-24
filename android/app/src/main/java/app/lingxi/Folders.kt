package app.lingxi

data class MusicFolder(val path:String,val count:Int){
    val label get()=path.substringAfterLast('/').ifBlank{"未提供目录"}
}
fun musicFolders(songs:List<Track>):List<MusicFolder> = songs.groupingBy{directoryKey(it.folder)}.eachCount()
    .map{MusicFolder(it.key,it.value)}.sortedWith(compareBy<MusicFolder>{it.path.isEmpty()}
        .thenByDescending{it.count}.thenBy{it.path})

// Directory boundaries are significant. Never match "Recorder2" when "Recorder" is hidden.
fun directoryKey(path:String):String{
 val p=path.trimEnd('/').removePrefix("/storage/emulated/0/").removePrefix("primary:").trim('/')
 return p
}
fun isBlocked(path:String,rules:Set<String>):Boolean{
 if(path.isBlank() || rules.isEmpty())return false
 val key=directoryKey(path)
 if(key.isBlank())return false
 return rules.any{
    val dir=it.removePrefix("+").removePrefix("=")
    key==dir || it.startsWith("+") && key.startsWith(dir+"/")
 }
}
fun Lingxi.setHidden(rule:String,hidden:Boolean){
 val next=if(hidden)blocked.value+rule else blocked.value-rule
 prefs.edit().putStringSet("folders.hidden",next).apply()
 blocked.value=next
}

internal fun containsDir(root:String,path:String)=root.isNotBlank() &&
    (root==path || path.startsWith(root.trimEnd('/')+"/"))

internal fun Track.afterScan(old:Track,current:Track):Track? {
    if(id!=old.id || current.id!=old.id || current.location!=old.location || current.file!=old.file)return null
    val manual=current.locked || current.locked!=old.locked ||
        current.title!=old.title || current.artist!=old.artist || current.year!=old.year || current.album!=old.album
    val data=if(manual)copy(title=current.title,artist=current.artist,album=current.album,year=current.year,
        author=current.author,number=current.number) else this
    return data.copy(locked=current.locked,played=current.played,count=current.count,
        favorite=current.favorite,offset=current.offset,
        lyrics=if(current.lyrics!=old.lyrics)current.lyrics else lyrics,
        cover=if(current.cover!=old.cover)current.cover else cover)
}
