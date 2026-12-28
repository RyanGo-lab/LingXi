package app.lingxi

import java.io.InputStream
import java.util.Locale

internal data class HeadphoneEq(val model:String,val filters:List<Band>,val trim:Double){
    companion object{
        private val localized=mapOf("索尼" to "sony","三星" to "samsung","苹果" to "apple",
            "华为" to "huawei","漫步者" to "edifier","森海塞尔" to "sennheiser",
            "小米" to "xiaomi","一加" to "oneplus","铁三角" to "audio-technica","小米红米" to "redmi","红米" to "redmi")
        private val transport=Regex("""^(?:le[ _-]+|ble[ _-]+|\[le\]\s*)""")
        private val budsSuffix=Regex("""^((?:samsung )?galaxy buds[^()]*) \([0-9a-f]{4}\)$""")
        internal fun canonical(name:String):String{
            val folded=java.text.Normalizer.normalize(name.trim(),java.text.Normalizer.Form.NFKC).lowercase(Locale.ROOT)
            val clean=budsSuffix.replace(transport.replaceFirst(folded,""),"$1")
            val brand=localized.keys.filter{clean.startsWith(it)}.maxByOrNull{it.length}
            return if(brand==null)clean else localized.getValue(brand)+" "+clean.drop(brand.length).trimStart()
        }
        private fun key(label:String)=label.lowercase(Locale.ROOT).filter{it.isLetterOrDigit() || it=='+'}
        private val brands=setOf("sony","apple","samsung","huawei","xiaomi","bose","sennheiser","jbl","anker",
            "oneplus","beats","honor","oppo","edifier","jabra","nothing","shure","technics","beyerdynamic","audio-technica")
        // Store keys and line numbers only, never thousands of decoded EQ graphs.
        // A collision stays ambiguous independent of file order.
        internal class Index(input:InputStream){
            private val exact=HashMap<String,Int>()
            private val aliases=HashMap<String,Int>()
            private val starts=ArrayList<Long>()
            private fun add(map:MutableMap<String,Int>,label:String,line:Int){
                val k=key(label)
                if(k.length>=5)map[k]=if(k in map)-1 else line
            }
            init{
                val bytes=input.use{it.readBytes()}
                var start=0
                for(end in 0..bytes.size){
                    if(end!=bytes.size && bytes[end].toInt()!=10)continue
                    val i=starts.size
                    starts.add(start.toLong())
                    val row=String(bytes,start,end-start,Charsets.UTF_8)
                    start=end+1
                    val label=row.substringBefore('\t')
                    add(exact,label,i)
                    val short=label.substringAfter(' ',"")
                    if(label.substringBefore(' ').lowercase(Locale.ROOT) in brands &&
                        (short.any{it.isDigit()} || short.startsWith("AirPods",true) || short.startsWith("Galaxy Buds",true))){
                        add(aliases,short,i)
                    }
                }
            }
            fun line(name:String):Int{
                val k=key(canonical(name))
                return exact[k]?:aliases[k]?:-1
            }
            fun find(name:String,open:()->InputStream):HeadphoneEq?{
                val i=line(name)
                if(i<0)return null
                return open().use{stream->
                    var left=starts[i]
                    while(left>0){
                        val n=stream.skip(left)
                        if(n>0)left-=n else if(stream.read()<0)return null else left--
                    }
                    val row=stream.bufferedReader().readLine()?:return null
                    if(line(row.substringBefore('\t'))!=i)return null
                    parse(row)
                }
            }
        }
        fun lookup(input:InputStream,name:String):HeadphoneEq?{
            val data=input.use{it.readBytes()}
            return Index(data.inputStream()).find(name){data.inputStream()}
        }
        private fun parse(row:String):HeadphoneEq{
            val (label,pre,params)=row.split('\t')
            val filters=params.split(';').map{
                val (type,hz,db,q)=it.split(',')
                Band(hz.toDouble(),(db.toDouble()*.5).coerceIn(-5.0,4.0),q.toDouble(),ShapeEQ.valueOf(type))
            }
            val peak=Eq(filters).responsePlot().maxOrNull()?:0.0
            return HeadphoneEq(label,filters,minOf(0.0,pre.toDouble()*.5,-peak-.3))
        }
    }
}
