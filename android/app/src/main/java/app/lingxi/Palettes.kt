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

import java.util.Locale

fun Ui.palette(index:Int,cover:Boolean=false){
 theme=index;follow=cover
 prefs.edit().putInt("theme"+loop,index).putBoolean("follow"+loop,cover).apply()
}
@OptIn(ExperimentalFoundationApi::class)
@Composable fun Partner(ui:Ui){
 Column(Modifier.fillMaxSize().padding(horizontal=16.dp)){
    Heading("音乐伙伴",ui)
    BoxWithConstraints(Modifier.fillMaxSize()){
        val availableHeight=maxHeight
        val panels:@Composable ()->Unit={
            Column(Modifier.fillMaxWidth().verticalScroll(ui.position("palettes"))){
                Group{
                    Row(Modifier.fillMaxWidth().padding(vertical=5.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        listOf("水母",if(ui.dolphin)"海豚" else "幼鲸","流光海马").forEachIndexed{i,name->
                            val selected=ui.pet==i
                            val focus by animateFloatAsState(if(selected)1f else 0f,tween(290),label="partner focus")
                            val cardShape=RoundedCornerShape(20.dp)
                            Column(Modifier.weight(1f).clip(cardShape)
                                .background(Brush.verticalGradient(listOf(White.copy(.22f+.67f*focus),Foam.copy(.07f+.52f*focus))))
                                .border(.9.dp,Brush.linearGradient(listOf(White.copy(.95f),Blue.copy(.07f+.30f*focus))),cardShape)
                                .combinedClickable(onClick={ui.selectPet(i)},
                                    onLongClickLabel=if(ui.dolphin)"换回幼鲸" else "换成海豚",
                                    onLongClick=if(i==1)({ui.selectPet(1,true)}) else null).padding(vertical=6.dp),horizontalAlignment=Alignment.CenterHorizontally){
                                PetImage(ui,i,Modifier.height(54.dp).fillMaxWidth().graphicsLayer{
                                    scaleX=.89f+.13f*focus;scaleY=scaleX;translationY=-2*density*focus
                                })
                                Label(name,12,if(selected)Blue else Mist,selected)
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Mode(ui)
                    Extras(ui)
                }
                Spacer(Modifier.height(10.dp))
                Group{
                    CoastGallery(ui)
                    Spacer(Modifier.height(12.dp))
                    Rule()
                    WaveGain(ui)
                }
                Spacer(Modifier.height(10.dp))
            }
        }
        if(maxWidth>=590.dp || maxHeight<390.dp){
            Row(Modifier.fillMaxSize()){
                Stage(ui,false,Modifier.weight(1f).fillMaxHeight()){}
                Box(Modifier.weight(1f)){panels()}
            }
        }else Column{
            Stage(ui,false,Modifier.weight(1f).fillMaxWidth()){}
            Box(Modifier.heightIn(max=availableHeight*.61f)){panels()}
        }
    }
 }
}
@Composable fun PalettePicker(ui:Ui){
 var channel by remember{mutableIntStateOf(0)}
 val zones=remember{ui.custom.trim().split(Regex("[ ,，]+")).map{android.graphics.Color.parseColor("#"+it.removePrefix("#"))}.toMutableStateList()}
 fun hex()=zones.joinToString(" "){String.format(Locale.ROOT,"%06X",it and 0xffffff)}
 val theme=ColorRules.theme(hex())
 Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
    listOf("左侧","中心","右侧","高光").forEachIndexed{i,name->
        Column(Modifier.clip(round).clickable{channel=i}.padding(5.dp),horizontalAlignment=Alignment.CenterHorizontally){
            Box(Modifier.size(37.dp).border(if(i==channel)2.dp else 1.dp,if(i==channel)Blue else White,CircleShape).padding(4.dp).background(Color(zones[i]),CircleShape))
            Label(name,12,if(i==channel)Blue else Mist)
        }
    }
 }
 val hue=remember{Brush.sweepGradient((0..36).map{Color.hsv(it*10f,.86f,1f)})}
 fun select(p:Offset,size:IntSize){
    val dx=p.x-size.width/2f;val dy=p.y-size.height/2f
    val h=((atan2(dy,dx)*180/PI+360)%360).toFloat()
    val s=(hypot(dx,dy)*2/min(size.width,size.height)).coerceIn(.1f,1f)*.86f
    zones[channel]=Color.hsv(h,s,1f).toArgb()
 }
 Box(Modifier.fillMaxWidth().padding(vertical=14.dp),contentAlignment=Alignment.Center){
    Canvas(Modifier.size(195.dp).pointerInput(channel){detectTapGestures{select(it,size)}}.pointerInput(channel){
        detectDragGestures{c,_->c.consume();select(c.position,size)}
    }){
        drawCircle(hue)
        drawCircle(Brush.radialGradient(listOf(White,Color.Transparent),center,size.width/2))
        val hsv=FloatArray(3);android.graphics.Color.colorToHSV(zones[channel],hsv)
        val a=hsv[0]*PI.toFloat()/180
        val q=center+Offset(cos(a),sin(a))*(min(1f,hsv[1]/.86f)*size.width*.5f)
        drawCircle(Ink,10.dp.toPx(),q);drawCircle(White,9.dp.toPx(),q);drawCircle(Color(zones[channel]),6.dp.toPx(),q)
    }
 }
 Box(Modifier.fillMaxWidth().height(26.dp).clip(CircleShape).background(Brush.horizontalGradient(zones.take(3).map{Color(it)})))
 if(theme==null)Text("请拉开相邻色差，黄或绿仅可用于高光",fontSize=13.sp,color=Mist,modifier=Modifier.padding(vertical=9.dp))
 Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
    TextButton(onClick={ui.palette(0);ui.sheet=""}){Text("恢复自由配色")}
    Button(enabled=theme!=null,onClick={
        val raw=hex();ui.custom=raw;ui.palettes=ui.app.themes+requireNotNull(theme)
        ui.prefs.edit().putString("custom",raw).apply();ui.palette(7);ui.sheet=""
    }){Text("应用")}
 }
}
