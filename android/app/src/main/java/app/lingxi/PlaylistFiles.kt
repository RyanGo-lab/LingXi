package app.lingxi

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

private fun xmlRows(bytes:ByteArray,strings:List<String>?,accept:(List<String>)->Unit){
    require(!String(bytes,Charsets.UTF_8).contains("<!DOCTYPE",true)){"不支持带外部定义的表格"}
    val parser=Xml.newPullParser()
    parser.setInput(ByteArrayInputStream(bytes),null)
    var value=StringBuilder()
    var type=""
    var column=0
    var row=mutableListOf<String>()
    var field=false
    var events=0
    while(parser.next()!=XmlPullParser.END_DOCUMENT){
        require(++events<900000){"表格过大"}
        val key=parser.name
        when(parser.eventType){
            XmlPullParser.START_TAG->when(key){
                "row"->row=mutableListOf()
                "si"->value=StringBuilder()
                "c"->{
                    type=parser.getAttributeValue(null,"t").orEmpty()
                    val addr=parser.getAttributeValue(null,"r").orEmpty().takeWhile{it in 'A'..'Z'}
                    column=if(addr.isEmpty())row.size else addr.take(3).fold(0){sum,ch->sum*26+(ch-'A'+1)}-1
                    value=StringBuilder()
                }
                "v","t"->field=true
            }
            XmlPullParser.TEXT->if(field&&value.length<1024)value.append(parser.text.take(1024))
            XmlPullParser.END_TAG->when(key){
                "v","t"->field=false
                "si"->if(strings==null)accept(listOf(value.toString()))
                "c"->if(strings!=null&&column in 0..63){
                    while(row.size<=column)row.add("")
                    row[column]=if(type=="s")strings.getOrNull(value.toString().toIntOrNull()?:-1).orEmpty() else value.toString()
                }
                "row"->if(strings!=null&&row.any{it.isNotBlank()})accept(row)
            }
        }
    }
}
internal fun spreadsheet(bytes:ByteArray):List<ImportSong>{
    var sheet:ByteArray?=null
    val strings=ArrayList<String>()
    val table=ArrayList<List<String>>()
    var remaining=16*1024*1024
    ZipInputStream(ByteArrayInputStream(bytes)).use{z->
        var files=0
        while(true){
            val entry=z.nextEntry?:break
            require(++files<=512){"工作簿文件过多"}
            val data=z.bounded(remaining)
            remaining-=data.size
            when(entry.name){
                "xl/sharedStrings.xml"->xmlRows(data,null){require(strings.size<80000);strings+=it.first()}
                "xl/worksheets/sheet1.xml"->sheet=data
            }
        }
    }
    xmlRows(requireNotNull(sheet){"未找到首个工作表，请另存为 CSV"},strings){
        require(table.size<10004){"工作表超过一万行，请拆分后导入"}
        table+=it
    }
    return parseTable(table)
}
internal fun ContentResolver.readSongs(uri:Uri):Pair<String,List<ImportSong>>{
    val file=runCatching{query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use{if(it.moveToFirst())it.getString(0) else null}}.getOrNull().orEmpty()
    val bytes=requireNotNull(openInputStream(uri)).use{it.bounded(6*1024*1024)}
    val list=when{
        file.endsWith(".xlsx",true)||bytes.take(2)==listOf(80.toByte(),75.toByte())->spreadsheet(bytes)
        file.endsWith(".xls",true)->error("请将旧版 Excel 另存为 XLSX 或 CSV")
        else->parseCollection(decodeText(bytes),file)
    }
    return file.substringBeforeLast('.').ifBlank{"导入歌单"} to list
}
