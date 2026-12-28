package app.lingxi
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import android.graphics.*
import android.graphics.drawable.AdaptiveIconDrawable
import java.io.*
import java.util.zip.*
import kotlinx.coroutines.*
import org.json.JSONObject

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Lingxi::class,qualifiers="zh-rCN-w393dp-h852dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TransferCheck {
 @Test fun xlsx(){
    val out=ByteArrayOutputStream()
    ZipOutputStream(out).use{z->
        fun put(name:String,text:String){z.putNextEntry(ZipEntry(name));z.write(text.toByteArray());z.closeEntry()}
        put("xl/worksheets/sheet1.xml","""<worksheet><sheetData><row><c r="A1" t="s"><v>0</v></c><c r="C1" t="s"><v>1</v></c></row><row><c r="A2" t="inlineStr"><is><t>海</t></is></c><c r="C2" t="s"><v>2</v></c></row></sheetData></worksheet>""")
        put("xl/sharedStrings.xml","<sst><si><t>歌名</t></si><si><t>歌手</t></si><si><t>聆汐</t></si></sst>")
    }
    assertEquals(ImportSong("海","聆汐"),spreadsheet(out.toByteArray()).single())
 }
 @Test fun migrate(){
    val app=RuntimeEnvironment.getApplication() as Lingxi
    val a=Track(id="one",title="清晨",artist="聆汐",file="清晨.mp3",location="content://private/1",favorite=true)
    val b=a.copy(id="two",title="月",file="月.mp3",location="content://private/2")
    val json=exportPortable(listOf(a,b),listOf(Playlist(name="清单",ids="one,two,one")),app.prefs)
    assertFalse(json.contains("content://"))
    val copy=a.copy(id="local",favorite=false)
    val plan=planRestore(json,listOf(copy),listOf("清单"))
    assertEquals(listOf("local"),plan.likes)
    assertEquals("清单 (2)",plan.lists.first().name)
    assertEquals(listOf("local",b.portable().pending(),"local"),plan.lists.first().members())
    assertEquals(2,plan.gaps)
    runBlocking(Dispatchers.IO){
        app.db.save(copy)
        app.db.restorePortable(plan.lists,plan.likes)
        assertTrue(app.db.find("local")!!.favorite)
        assertEquals(2,app.db.allLists().size)
        val list=plan.lists.first()
        assertEquals(1,app.db.patchSlots(list.id,list.ids,"local,two,local"))
        assertEquals(0,app.db.patchSlots(list.id,list.ids,"bad"))
    }
    app.prefs.edit().putInt("appearance",2).putBoolean("pen",false).apply()
    restorePrefs(app.prefs,JSONObject("""{"appearance":7,"system.lock":true,"pet":1,"pet.playful":false}"""))
    assertEquals(2,app.prefs.getInt("appearance",0));assertFalse(app.prefs.getBoolean("pen",true))
    assertFalse(app.prefs.contains("system.lock"));assertEquals(1,app.prefs.getInt("pet",0))
 }
 @Test fun icon(){
    val app=RuntimeEnvironment.getApplication() as Lingxi
    val icon=app.getDrawable(R.mipmap.ic_launcher) as AdaptiveIconDrawable
    assertNotNull(icon.monochrome)
    val bitmap=Bitmap.createBitmap(864,288,Bitmap.Config.ARGB_8888)
    val c=Canvas(bitmap)
    icon.setBounds(0,0,288,288)
    icon.draw(c)
    c.translate(288f,0f)
    for(radius in listOf(144f,60f)){
        val count=c.save()
        c.clipPath(Path().apply{addRoundRect(0f,0f,288f,288f,radius,radius,Path.Direction.CW)})
        icon.background.setBounds(-72,-72,360,360);icon.background.draw(c)
        c.restoreToCount(count);c.translate(288f,0f)
    }
    File("build/tide").mkdirs()
    File("build/tide/launcher.png").outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
 }
}
