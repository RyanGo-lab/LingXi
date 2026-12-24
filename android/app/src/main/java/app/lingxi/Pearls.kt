package app.lingxi

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.*
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlin.math.*

@Composable internal fun CoastGallery(ui:Ui){
    val current=if(ui.follow)ui.coverMatch else ui.theme
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        Label("流光色彩",15,Ink,true,Modifier.weight(1f))
        TextButton(onClick={ui.palette(0,!ui.follow)}){
            Text(if(ui.follow)"已取封面色" else "取封面色",color=if(ui.follow)Blue else Mist,fontSize=12.sp)
        }
        TextButton(onClick={ui.sheet="custom"}){Text("自定义",fontSize=12.sp,color=if(ui.theme==7)Blue else Mist)}
    }
    Row(Modifier.fillMaxWidth().selectableGroup(),horizontalArrangement=Arrangement.spacedBy(3.dp)){
        ui.app.themes.forEachIndexed{index,t->
            val selected=index==current && !ui.follow
            val focus by animateFloatAsState(if(selected)1f else 0f,spring(.78f,390f),label="paint")
            val pigments=remember(t){
                if(index==0)listOf(0xff30edc3,0xff14caf9,0xff4756ff,0xffc64aff,0xffff486e,0xffff956e,0xffff99ca).map{Color(it)}
                else (0..2).map{Color(t.rgb[3*it],t.rgb[3*it+1],t.rgb[3*it+2])}
            }
            Canvas(Modifier.weight(1f).height(46.dp).semantics{contentDescription=t.name}
                .selectable(selected,role=Role.RadioButton){ui.palette(index)}){
                val w=min(size.width-6.dp.toPx(),46.dp.toPx()).coerceAtLeast(1f)
                val h=(19+5*focus).dp.toPx()
                val a=Offset(center.x-w/2,center.y-h/2)
                val curve=CornerRadius(7.dp.toPx())
                if(focus>.01f)drawRoundRect(Ink.copy(.70f*focus),a-Offset(2.5f,2.5f)*density,
                    Size(w+5*density,h+5*density),CornerRadius(9*density),style=Stroke(1.2f*density))
                drawRoundRect(Brush.linearGradient(pigments,a,a+Offset(w,h*.53f)),a,Size(w,h),curve)
            }
        }
    }
    val name=if(ui.follow)"跟随封面" else ui.palettes[current].name
    PaletteCaption(ui,name)
}

@Composable private fun PaletteCaption(ui:Ui,name:String){
    // Colour glyphs directly so software rendering and GPU drawing use the same mask.
    val tick by remember(ui){derivedStateOf{ui.frame/42000000L}}
    val phase=(tick%200)/200f
    fun pigment(x:Float):Color{
        val q=abs((x+phase*2f+1f)%2f-1f)
        return lerp(ui.lights.tint(q),Ink,.38f)
    }
    val ink=Brush.horizontalGradient(List(9){pigment(it/8f)})
    androidx.compose.foundation.text.BasicText(name,
        modifier=Modifier.padding(start=3.dp,top=2.dp,bottom=2.dp),
        style=androidx.compose.ui.text.TextStyle(brush=ink,fontFamily=calligraphy,fontSize=17.sp,
            lineHeight=23.sp,letterSpacing=1.3.sp,fontWeight=FontWeight.Medium))
}
internal fun waveGain(x:Float,width:Float,margin:Float):Float=
    ((x-margin)/(width-2*margin).coerceAtLeast(1f)).coerceIn(0f,1f)*1.8f

@Composable internal fun WaveGain(ui:Ui){
    val max=1.8f
    fun save(){ui.prefs.edit().putFloat("gain"+ui.loop,ui.gain).apply()}
    val percent=(ui.gain*100).roundToInt()
    Row(Modifier.fillMaxWidth().padding(top=9.dp),verticalAlignment=Alignment.CenterVertically){
        Label("律动幅度",14,Ink,true,Modifier.weight(1f))
        Text(when{percent==0->"静止";percent<70->"轻柔";percent<=118->"舒展";else->"澎湃"}+"   "+percent+"%",
            fontSize=12.sp,color=Mist)
    }
    Canvas(Modifier.fillMaxWidth().height(52.dp)
        .semantics{
            contentDescription="律动幅度"
            progressBarRangeInfo=ProgressBarRangeInfo(ui.gain.coerceIn(0f,max),0f..max)
            setProgress{ui.gain=it.coerceIn(0f,max);save();true}
        }.pointerInput(ui.loop){detectTapGestures{ui.gain=waveGain(it.x,size.width.toFloat(),12.dp.toPx());save()}}
        .pointerInput(ui.loop){detectHorizontalDragGestures(onDragEnd={save()},onDragCancel={save()}){c,_->
            c.consume();ui.gain=waveGain(c.position.x,size.width.toFloat(),12.dp.toPx())
        }}){
        ui.frame
        val m=12.dp.toPx()
        val span=(size.width-2*m).coerceAtLeast(1f)
        val count=(span/4.25.dp.toPx()).toInt().coerceAtLeast(8)
        val l=ui.lights
        val ink=Brush.horizontalGradient(listOf(l.tint(.03f),l.tint(.5f),l.tint(.96f)))
        for(i in 0..count){
            val q=i.toFloat()/count
            val x=m+span*q
            val h=(1.3f+(2+7f*q)*(.64f+.36f*sin(q*26))+l.bar(q)*5f)*density
            val p=Offset(x,center.y-h)
            val end=Offset(x,center.y+h)
            if(q<=ui.gain/max)drawLine(ink,p,end,2.1f*density,StrokeCap.Round)
            else drawLine(Mist.copy(.29f),p,end,2f*density,StrokeCap.Round)
        }
        val point=Offset(m+span*ui.gain/max,center.y)
        drawCircle(Brush.radialGradient(listOf(Ink.copy(.22f),Color.Transparent),point,16*density),16*density,point)
        drawCircle(White,10*density,point)
        drawCircle(l.tint(.48f),6.8f*density,point)
        drawCircle(White.copy(.82f),2*density,point-Offset(2f,2f)*density)
    }
}
