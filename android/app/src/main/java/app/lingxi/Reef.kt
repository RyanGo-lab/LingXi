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
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import kotlinx.coroutines.*
import kotlin.math.*

import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.imageResource

// A static ink wash. The light theme needs neither a full-screen bitmap nor a particle clock.
@Composable internal fun MorningMist(modifier:Modifier){
    Canvas(modifier.graphicsLayer{}){
        val w=size.width;val h=size.height
        drawRect(Brush.verticalGradient(listOf(Color(0xffb2d7e3),Color(0xffdfebf1),Color(0xffc5d5e7))))
        val sun=Offset(.79f*w,.07f*h)
        drawCircle(Brush.radialGradient(listOf(Color(0xa7fff2dc),Color(0x00fff2dc)),sun,w*.54f),w*.54f,sun)
        for(i in 0..3){
            val y=h*(.74f+i*.042f)
            val p=Path().apply{
                moveTo(0f,y);cubicTo(.39f*w,y-.17f*h,.64f*w,y+.17f*h,w,y-.085f*h)
            }
            drawPath(p,Color(0x86f3fbff),style=Stroke(.72f*density))
            p.lineTo(w,h);p.lineTo(0f,h);p.close()
            drawPath(p,Color(0x0c346d94))
        }
    }
}

// Fixed artwork and glass edge have no frame dependency. Only the small lighting layer redraws.
@Composable internal fun CoastImage(modifier:Modifier,night:Boolean=Appearance.night){
    Image(painterResource(if(night)R.drawable.moonlit else R.drawable.morning),null,modifier,
        contentScale=ContentScale.FillBounds)
}
@Composable internal fun Lagoon(height:Dp,ledge:Dp){
    val night=Appearance.night
    val base=if(night)Depth else Color(0xffe8f6ff)
    val top=WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
    // Keep the layout origin below system icons, but paint the water up to the display edge.
    Box(Modifier.fillMaxWidth().height(ledge+13.dp).layout{measurable,c->
        val extra=top.roundToPx()
        val expanded=measurable.measure(Constraints.fixed(c.maxWidth,c.maxHeight+extra))
        layout(c.maxWidth,c.maxHeight){expanded.place(0,-extra)}
    }){
        if(Appearance.original)MorningMist(Modifier.fillMaxSize()) else CoastImage(Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(base.copy(.84f),base.copy(.47f),Color.Transparent),
            endY=with(LocalDensity.current){(87.dp+top).toPx()})))
    }
    val texture=if(Appearance.original)null else ImageBitmap.imageResource(if(night)R.drawable.abyss else R.drawable.pearl)
    // Draw underneath the tab row. The list itself ends before the tabs.
    val below=WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding()+69.dp
    Canvas(Modifier.fillMaxSize().layout{child,c->
        val full=child.measure(Constraints.fixed(c.maxWidth,c.maxHeight+below.roundToPx()))
        layout(c.maxWidth,c.maxHeight){full.place(0,0)}
    }.graphicsLayer{}){
        val y=ledge.toPx()
        val w=size.width
        val a=min(height.toPx()*.106f,34.dp.toPx())
        val edge=Path().apply{
            moveTo(0f,y-a*.9f)
            cubicTo(w*.16f,y-a*1.27f,w*.25f,y+a*.01f,w*.49f,y)
            cubicTo(w*.7f,y,w*.81f,y-a*1.14f,w,y-a*.61f)
        }
        val sheet=Path().apply{addPath(edge);lineTo(w,size.height);lineTo(0f,size.height);close()}
        clipPath(sheet){
            val top=(y-a*1.3f).toInt()
            if(texture!=null)drawImage(texture,dstOffset=IntOffset(0,top),dstSize=IntSize(w.toInt(),(size.height.toInt()-top).coerceAtLeast(1)))
            else drawRect(Brush.verticalGradient(listOf(Color(0xffe1eef3),Color(0xffc3d6e8)),y,size.height))
            val bottom=size.height-below.toPx()
            val frost=if(night)Color(0xff09213c) else Color(0xffc1dbee)
            drawRect(Brush.verticalGradient(0f to frost.copy(0f),.56f to frost.copy(.34f),1f to frost.copy(.52f),
                startY=bottom-19.dp.toPx(),endY=size.height))
            val corner=Path().apply{
                moveTo(0f,bottom+17*density)
                cubicTo(w*.44f,bottom-48*density,w*.77f,bottom+77*density,w,bottom-23*density)
            }
            val edgeTint=if(night)Color(0xff70d8ff) else Color(0xff6295cf)
            drawPath(corner,edgeTint.copy(.064f),style=Stroke(9*density))
            drawPath(corner,Brush.horizontalGradient(listOf(edgeTint.copy(.43f),Color.Transparent,White.copy(.42f))),
                style=Stroke(.76f*density))
            drawRect(Brush.verticalGradient(listOf(Color(0xff67dfff).copy(.21f),Color.Transparent),y-a,y+a*2))
        }
        val rim=Brush.horizontalGradient(listOf(Color(0xff8defff),White,Color(0xffc6d5ff),White,Color(0xffb6caff)))
        drawPath(edge,rim,alpha=.17f,style=Stroke(5.dp.toPx()))
        drawPath(edge,rim,alpha=.92f,style=Stroke(1.15.dp.toPx()))
    }
}

// Each shaft is an elongated light falloff. The static reef and text never move.
internal fun DrawScope.scatter(f:ReefLight,l:Lighting,pose:Pose,home:Boolean){
    val w=size.width;val h=size.height
    if(w<=0f || h<=0f)return
    val simple=Appearance.original
    val energy=f.bloom
    val pulse=f.impact
    val shimmer=f.glint
    val sweep=sin(f.wave*PI.toFloat()).coerceAtLeast(0f)
    if(energy+pulse+shimmer+f.flash+sweep<.008f)return
    val sea=l.tint(.12f)
    val iris=l.tint(.86f)
    val sun=if(Appearance.night)Color(0xff89ecff) else Color(0xfffff6d4)
    fun pool(p:Offset,r:Float,c:Color,alpha:Float){
        if(alpha<.006f)return
        drawCircle(Brush.radialGradient(listOf(c,c.copy(0f)),p,r),r,p,alpha.coerceIn(0f,1f))
    }
    val horizon=if(home)h*.75f else h
    val origin=Offset(w*(.76f+.033f*sin(f.phase)),if(home)0f else -min(h*.24f,85*density))
    val depth=min(horizon,w*.92f)
    val focus=Offset(w*.5f+pose.dx,horizon*.57f+pose.dy*.35f)
    pool(focus,if(home)min(w*.48f,h*.41f) else min(w*.53f,h*.65f),l.tint(.35f+energy*.34f),.33f*energy+.26f*pulse)
    run {
        repeat(if(simple)1 else 5){j->
            val angle=9f+11f*j+sin(f.phase*(1+j%2)+j)*4.2f+pulse*(j-2)*1.6f
            val ray=Offset(origin.x,depth*.46f)
            val half=if(j%2==0).158f else .064f
            rotate(angle,origin){
                scale(half*(1f+.31f*energy),1f,ray){
                    pool(ray,depth*.46f,if(j%2==0)sun else White,
                        (if(home)1f else .53f)*(.27f*energy+.22f*pulse+.21f*shimmer+.22f*sweep))
                }
            }
        }
        if(home && !simple)repeat(2){i->
            val t=f.phase+i*3.14f
            val p=Offset(if(i==0).067f*w else .94f*w,h*(.45f+.045f*sin(t)))
            pool(p,min(w,h)*.235f,if(i==0)sea else iris,.32f*energy+.4f*pulse+.15f*shimmer)
            repeat(9){j->
                val a=(.5f+.5f*cos(3*t+j*2.4f))*shimmer
                val q=p+Offset(w*.11f*sin(5.1f*j+t),h*.16f*cos(3.8f*j+t))
                if(a>.08f)drawCircle(White.copy(.93f*a),density*(.48f+1.14f*a),q)
            }
        }
    }
    if(home && f.flash>0f){
        // The spill is drawn behind the animal and crosses the old title / shelf clips.
        val p=Offset(f.touchX*w,f.touchY*h)
        val fade=f.flash
        val radius=depth*(.21f+.18f*(1f-fade))
        rotate(-24f,p){
            scale(1.37f,.73f,p){
                drawCircle(Brush.radialGradient(
                    0f to White.copy(.60f),.18f to sun.copy(.40f),
                    .52f to sea.copy(.13f),.84f to sea.copy(.018f),1f to sea.copy(0f),
                    center=p,radius=radius),radius,p,fade)
            }
        }
    }
}

// One open reflection follows the curved glass, without rings under the fins.
@Composable internal fun EdgeLight(ui:Ui,f:ReefLight){
    val night=Appearance.night
    val line=remember{Path()}
    Canvas(Modifier.fillMaxSize().graphicsLayer{}){
        ui.frame
        val y=size.height*.756f
        val w=size.width
        val a=min(size.height*.106f,34.dp.toPx())
        val gleam=sin(f.wave*PI.toFloat()).coerceAtLeast(0f)
        val mix=(.4f*f.bloom+.75f*f.impact+.32f*gleam).coerceIn(0f,1f)
        if(mix<.005f)return@Canvas
        val x=w*(.12f+.76f*f.wave)
        val hue=ui.lights.tint(f.wave)
        line.reset()
        line.moveTo(0f,y-a*.90f)
        line.cubicTo(w*.16f,y-a*1.27f,w*.25f,y+a*.01f,w*.49f,y)
        line.cubicTo(w*.7f,y,w*.81f,y-a*1.14f,w,y-a*.61f)
        val tint=Brush.horizontalGradient(listOf(Color.Transparent,ui.lights.tint(.12f),ui.lights.tint(.83f),Color.Transparent))
        val glint=Brush.horizontalGradient(listOf(hue.copy(0f),if(night)White else hue,hue.copy(0f)),x-w*.22f,x+w*.22f)
        drawPath(line,tint,alpha=mix*.55f,style=Stroke(3.2f*density))
        drawPath(line,glint,alpha=gleam*.95f,style=Stroke(1.8f*density))
        val p=Offset(w*(.51f+.18f*sin(f.phase)),y+6*density)
        scale(1f,.19f,p){
            drawCircle(Brush.radialGradient(listOf(ui.lights.tint(.24f+.46f*f.bloom),Color.Transparent),p,w*.41f),w*.41f,p,mix*.56f)
        }
    }
}

@Composable internal fun BoxScope.ReefIndicator(w:Dp,slide:Float){
    val night=Appearance.night
    Canvas(Modifier.align(Alignment.Center).width(w*4).height(49.dp)){
        val x=(slide+.5f)*w.toPx()
        val r=min(w.toPx()*.44f,32.dp.toPx())
        val c=Offset(x,center.y)
        val glow=if(night)Color(0xff40dcff) else Color(0xff506de3)
        scale(1.22f,.76f,c){
            drawCircle(Brush.radialGradient(listOf(glow.copy(.18f),glow.copy(0f)),c,r),r,c)
        }
        val y=size.height-2.dp.toPx()
        drawLine(Brush.horizontalGradient(listOf(glow.copy(.1f),Blue,glow.copy(.1f)),x-r*.44f,x+r*.44f),
            Offset(x-r*.44f,y),Offset(x+r*.44f,y),2*density,StrokeCap.Round)
    }
}
