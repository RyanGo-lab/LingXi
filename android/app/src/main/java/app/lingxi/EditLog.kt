package app.lingxi

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import org.json.JSONArray

@Entity
data class EditLog(@PrimaryKey(autoGenerate=true) val entry:Long=0,val trackId:String,val reason:String,val delta:String)

val editMigration=object:Migration(1,2){
 override fun migrate(db:SupportSQLiteDatabase){
    db.execSQL("CREATE TABLE IF NOT EXISTS EditLog (entry INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, trackId TEXT NOT NULL, reason TEXT NOT NULL, delta TEXT NOT NULL)")
 }
}
fun Track.fields()=listOf(title,artist,album,year,cover,lyrics,offset.toString(),locked.toString(),author,number)
fun Track.withFields(a:List<String>)=copy(title=a[0],artist=a[1],album=a[2],year=a[3],cover=a[4],lyrics=a[5],offset=a[6].toInt(),locked=a[7].toBoolean(),author=a[8],number=a[9])
data class Difference(val key:Int,val before:String,val after:String)
fun diff(old:Track,edited:Track):List<Difference>{
    val a=old.fields();val b=edited.fields()
    return a.indices.filter{a[it]!=b[it]}.map{Difference(it,a[it],b[it])}
}
fun Track.applyChanges(changes:List<Difference>,undo:Boolean=false):Track?{
    val current=fields().toMutableList()
    for(d in changes){
        if(current[d.key]!=(if(undo)d.after else d.before))return null
        current[d.key]=if(undo)d.before else d.after
    }
    return withFields(current)
}
fun encodeChanges(changes:List<Difference>)=JSONArray().apply{
    changes.forEach{put(JSONArray().put(it.key).put(it.before).put(it.after))}
}.toString()
fun decodeChanges(raw:String):List<Difference>{
    val array=JSONArray(raw)
    return List(array.length()){i->val row=array.getJSONArray(i);Difference(row.getInt(0),row.getString(1),row.getString(2))}
}
