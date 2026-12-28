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

@Composable fun RowScope.Quick(label:String,icon:ImageVector,action:()->Unit){
 Column(Modifier.weight(1f).clip(round).clickable(onClick=action).padding(vertical=10.dp),horizontalAlignment=Alignment.CenterHorizontally){
    Icon(icon,null,tint=Foam,modifier=Modifier.size(22.dp))
    Spacer(Modifier.height(5.dp))
    Label(label,12,Pearl)
 }
}
@Composable fun SongAction(label:String,sub:String="",icon:ImageVector=I.ChevronRight,action:()->Unit){
 Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick=action).padding(8.dp,12.dp),verticalAlignment=Alignment.CenterVertically){
    Icon(icon,null,tint=if(icon==I.DeleteOutline)Color(0xffffb6bc) else Foam,modifier=Modifier.size(22.dp))
    Spacer(Modifier.width(16.dp))
    Column(Modifier.weight(1f)){
        Label(label,15,Pearl,true)
        if(sub.isNotEmpty())Text(sub,fontSize=12.sp,color=Dusk,lineHeight=17.sp)
    }
 }
 HorizontalDivider(Modifier.padding(start=46.dp),color=White.copy(.075f))
}
@OptIn(ExperimentalFoundationApi::class)
@Composable fun CollectionSearch(ui:Ui){
 val clearScope=rememberCoroutineScope()
 var clearing by remember{mutableStateOf(false)}
 val clearCovered:()->Unit={
    if(!clearing){
        clearing=true
        clearScope.launch{
            try{
                val n=ui.app.scraper.clearCovered()
                if(n>0 && ui.group=="待核对"){
                    ui.pages.selecting=false
                    ui.pages.selected=emptySet()
                }
                val message=when{
                    n<0->"请先暂停整理"
                    n==0->"没有已补封面的记录"
                    else->"已移出 "+n+" 首，歌曲和封面已保留"
                }
                android.widget.Toast.makeText(ui.app,message,android.widget.Toast.LENGTH_SHORT).show()
            }finally{clearing=false}
        }
    }
}
 androidx.compose.foundation.text.BasicTextField(ui.search,{ui.search=it},singleLine=true,
    modifier=Modifier.fillMaxWidth().glass(24),textStyle=LocalTextStyle.current.copy(color=Ink,fontSize=15.sp),
    cursorBrush=SolidColor(Blue),decorationBox={input->
        Row(Modifier.padding(start=15.dp,end=4.dp).heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically){
            Icon(I.Search,null,tint=Mist,modifier=Modifier.size(21.dp))
            Spacer(Modifier.width(9.dp))
            Box(Modifier.weight(1f)){
                if(ui.search.isEmpty())Label("歌曲、歌手、专辑或文件名",14,Mist)
                input()
            }
            if(ui.search.isNotEmpty())Btn(I.Close,"清空"){ui.search=""}
        }
    })
 val scroll=ui.position("filters")
 LaunchedEffect(ui.group,scroll.maxValue){
    if(ui.group=="文件夹" || ui.group=="待核对"){
        if(scroll.maxValue==Int.MAX_VALUE)return@LaunchedEffect
        scroll.scrollTo(scroll.maxValue)
    }
 }
 Row(Modifier.padding(top=10.dp).horizontalScroll(scroll),horizontalArrangement=Arrangement.spacedBy(7.dp)){
    listOf("全部","收藏","最近","常听","歌单","缺歌词","缺封面","待整理","待核对","文件夹").forEach{title->
        val selected=ui.group==title
        val bg=if(selected)Brush.horizontalGradient(listOf(Color(0xff215998),Color(0xff515dc4))) else Brush.horizontalGradient(listOf(Snow.copy(.78f),Snow.copy(.5f)))
        Box(Modifier.clip(CircleShape).background(bg).combinedClickable(
            onLongClick=if(title=="待核对")clearCovered else null,
            onLongClickLabel=if(title=="待核对")"移出已有封面的记录" else null
        ){
            if(title=="文件夹" && selected)ui.libraryFolder=null
            ui.group=title;ui.pages.selecting=false;ui.pages.selected=emptySet()
        }.padding(16.dp,10.dp)){
            Label(title,13,if(selected)White else Ink,selected)
        }
    }
 }
}
