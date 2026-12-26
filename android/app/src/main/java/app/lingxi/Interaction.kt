package app.lingxi

import android.net.Uri
import android.os.*
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import kotlinx.coroutines.*
import kotlin.math.*

import androidx.compose.ui.graphics.drawscope.Stroke

internal fun petKind(slot:Int,home:Boolean,dolphin:Boolean):Int =
    if(slot==1 && dolphin) { if(home)6 else 7 } else slot + (if(home)0 else 3)

fun Ui.react(){
 tap=1f
 if(extras)burst=frame
}
fun Ui.expression(at:Long):Float{
 if(!extras || burst==0L)return 0f
 val age=(at-burst)/1e9f
 return if(age in 0f..1.15f)sin(PI.toFloat()*age/1.15f).pow(2) else 0f
}
internal class Pose {
    // Reserve space for the crown and tail, ease towards the limits instead of clipping.
    fun keepInView(width:Float,height:Float,span:Float){
        val reach=.422f+.072f*abs(sin(angle))
        side=min(side,min(span*1.08f,min(width,height)*.46f/reach))
        fun soft(v:Float,space:Float):Float{
            val range=max(1f,space*.50f-side*reach)
            return range*tanh(v/range)
        }
        dx=soft(dx,width);dy=soft(dy,height)
    }
    fun pin(height:Float,span:Float){
        dx=0f
        dy=height*.256f-84f*span/640f
        angle=0f
        side=span
    }
    var dx=0f;var dy=0f;var side=0f;var angle=0f
}
@Composable internal fun Details(ui:Ui,kind:Int,pose:Pose){
 Canvas(Modifier.fillMaxSize()){
    val now=ui.frame
    val elapsed=(now-ui.burst)/1e9f
    if(!ui.extras || ui.burst==0L || elapsed !in 0f..2.65f)return@Canvas
    if(pose.side<=0f)return@Canvas
    val l=ui.lights
    if(kind>=6)return@Canvas
    val home=kind<3
    val origin=center+Offset(pose.dx,pose.dy)
    val unit=pose.side/640f
    val pivot=if(kind==7)203f else 238f
    val c=cos(pose.angle);val s=sin(pose.angle)
    fun anchor(x:Float,y:Float):Offset{
        val a=x-256f;val b=y-pivot
        return origin+Offset(a*c-b*s,pivot-256f+a*s+b*c)*unit
    }
    // Delfi responds with the eyelids, tail and flippers instead of particles.
    when(kind%3){
        1->{
            // Fanned spray at the crown, with drag and gravity. Rings disperse after the apex.
            val head=when(kind){6->anchor(221f,115f);7->anchor(355f,108f);1->anchor(222f,124f);else->anchor(312f,130f)}
            repeat(11){j->
                val t=(elapsed-j*.035f)/1.68f
                if(t>0 && t<1){
                    val seed=sin(23.7f*j)
                    val velocity=if(home)95f else 151f
                    val intensity=sin(PI.toFloat()*t).pow(.65f)
                    val p=head+Offset(seed*68*t+8*sin(5*t+j),-velocity*(2.56f+cos(j*2.3f)*.36f)*t+velocity*1.89f*t*t)*unit
                    val opacity=intensity*((p.y+12*density)/(36*density)).coerceIn(0f,1f)
                    val r=(2f+4.2f*(.5f+.5f*seed)+t*2.4f)*unit
                    drawCircle(Color(0xffb7faff).copy(.16f*opacity),r,p)
                    drawCircle(White.copy(.65f*opacity),r,p,style=Stroke(.72f*density))
                    drawCircle(White.copy(opacity*.9f),r*.21f,p-Offset(.32f,.33f)*r)
                }
            }
        }
        0->{
            val crown=if(home)anchor(260f,165f) else anchor(340f,106f)
            repeat(13){j->
                val t=(elapsed-j*.046f)/1.76f
                if(t>0 && t<1){
                    val angle=2.4f*j+.6f*t
                    val p=crown+Offset(cos(angle)*1.18f,sin(angle)*.68f)*(unit*(38+148*t))-Offset(0f,39*t*unit)
                    val alpha=sin(PI.toFloat()*t)
                    val r=(1.4f+1.1f*sin(j*3.8f))*unit
                    drawCircle(Brush.radialGradient(listOf(l.tint(j/13f).copy(alpha*.54f),Color.Transparent),p,r*5),r*5,p)
                    drawCircle(White.copy(alpha*.89f),r,p)
                }
            }
        }
        else->Unit
    }
 }
}
