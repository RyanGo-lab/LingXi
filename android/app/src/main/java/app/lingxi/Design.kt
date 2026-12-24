package app.lingxi

import kotlin.math.*

data class Geometry(val ledge:Float,val stage:Float,val panel:Float,val wide:Boolean)
fun geometry(w:Float,h:Float,hinge:Float=0f):Geometry {
    val wide=w>=600 && hinge==0f
    val stage=if(hinge>0)max(90f,(hinge-60)/.756f) else min(w*.78f,h*if(wide).53f else .429f)
    val ledge=stage*.756f+40f
    return Geometry(ledge,stage,h-ledge-min(stage*.176f,53f),wide)
}

object ColorRules {
 fun theme(text:String):Theme?{
    val fields=text.split(Regex("[ ,，]+")).map{it.trim().removePrefix("#")}
    if(fields.size!=4 || fields.any{!it.matches(Regex("[0-9A-Fa-f]{6}"))})return null
    val rgb=FloatArray(12){i->(fields[i/3].toInt(16) shr (16-8*(i%3)) and 255)/255f}
    for(i in 0..6 step 3){
        val r=rgb[i];val g=rgb[i+1];val b=rgb[i+2]
        if(max(r,max(g,b))<.45f || g>b+.45f*max(0f,r-b))return null
    }
    for(i in listOf(0,3)){
        val diff=(0..2).sumOf{abs(rgb[i+it]-rgb[i+it+3]).toDouble()}
        if(diff<.24)return null
    }
    return Theme("自定义",rgb)
 }
 fun nearest(pixels:IntArray,options:List<Theme>):Int{
    var rr=0.0;var gg=0.0;var bb=0.0;var sum=0.0
    for(px in pixels){
        val r=(px shr 16 and 255)/255.0;val g=(px shr 8 and 255)/255.0;val b=(px and 255)/255.0
        val weight=maxOf(r,g,b)-minOf(r,g,b)
        rr+=r*weight;gg+=g*weight;bb+=b*weight;sum+=weight
    }
    if(sum==0.0)return 0
    return (1..6).minBy{i->
        val c=options[i].rgb
        (0..2).sumOf{j->
            val target=listOf(rr,gg,bb)[j]/sum
            (target-(c[j]+c[j+3]+c[j+6])/3).pow(2)
        }
    }
 }
}