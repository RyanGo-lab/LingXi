package app.lingxi

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.unit.*
import kotlin.math.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

@Composable fun DiscArt(ui: Ui) {
    val song = ui.current
    val motor = remember { DiscMotor() }
    var angle by remember { mutableFloatStateOf(0f) }
    val playing = ui.playing
    LaunchedEffect(playing) {
        var last = 0L
        snapshotFlow { ui.frame }.collect { now ->
            if (last != 0L && (playing || motor.speed > 0f)) {
                motor.step((now - last) / 1e9f, playing)
                angle = motor.angle
            }
            last = now
        }
    }
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(song?.id) {
        reveal.snapTo(0f)
        reveal.animateTo(1f, tween(780, easing = CubicBezierEasing(.2f,.74f,.2f,1f)))
    }
    var contact by remember(song?.id) { mutableStateOf(Offset.Zero) }
    val tilt = animateOffsetAsState(contact,spring(.74f,320f),label="sleeve tilt")
    val lift = animateFloatAsState(if (playing) 1f else 0f, tween(820), label="sleeve lift")
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val layout = remember(maxWidth, maxHeight) { discLayout(maxWidth.value, maxHeight.value) }
        if (layout.diameter < 2f) return@BoxWithConstraints
        val light = ui.lights
        Canvas(Modifier.fillMaxSize()) {
            ui.frame
            val d = layout.diameter * density
            val c = center + Offset(layout.recordX, layout.recordY) * density
            val a = light.tint(.10f)
            val b = light.tint(.84f)
            fun haze(o:Offset, r:Float, color:Color, opacity:Float) {
                drawCircle(Brush.radialGradient(listOf(color.copy(opacity), color.copy(0f)),o,r),r,o)
            }
            haze(c, d*.76f, a, .32f + .13f*light.level)
            haze(c + Offset(.27f,-.27f)*d, d*.43f, b, .29f + .15f*light.high)
            val horizon = center.y + layout.water*density
            val p = Offset(center.x, horizon)
            scale(1f, .085f, p) { haze(p, d*.70f, a, .27f + .12f*light.bass) }
            // Broken horizontal highlights, with the same palette as the partners.
            val sheen = Brush.horizontalGradient(
                listOf(a.copy(0f),a,Pearl,b,b.copy(0f)), p.x-d*.62f,p.x+d*.62f
            )
            drawLine(sheen,p-Offset(d*.62f,0f),p+Offset(d*.62f,0f),.65.dp.toPx(),alpha=.46f)
            if (!Diagnostics.pressured) repeat(32) { i ->
                val q = (i+.5f)/32f
                val f = ((i* .618034f)%1f)
                val length = d*(.018f + .16f*(1-q)*(1-q) + .042f*light.bar(f))
                val x = p.x + d*((f-.5f)*(.91f-.48f*q) + .024f*sin(i+angle*.034906585f))
                val y = horizon + d*(.007f + .13f*q*q)
                drawLine(sheen,Offset(x-length,y),Offset(x+length,y),(.48f+.64f*q)*density,
                    StrokeCap.Round, alpha=(.22f+.31f*light.bar(f))*(1-q))
            }
        }
        val jacket = RoundedCornerShape((layout.sleeve*.042f).dp)
        Crossfade(song?.id, Modifier.fillMaxSize(), tween(470), label="pressing") { id ->
            val t = if (id==song?.id) song else ui.stored.firstOrNull { it.id==id }
            Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {
                Box(Modifier.size(layout.diameter.dp).graphicsLayer {
                    val slide = (1f-reveal.value)*.072f
                    translationX = (layout.recordX-layout.diameter*slide)*density
                    translationY = (layout.recordY+layout.diameter*slide*.42f)*density
                }.shadow(14.dp,CircleShape),contentAlignment=Alignment.Center) {
                    Lacquer()
                    Canvas(Modifier.fillMaxSize()) {
                        ui.frame
                        val r = size.minDimension/2
                        val tint = light.tint(.20f)
                        val iris = light.tint(.82f)
                        val specular = Brush.sweepGradient(listOf(
                            tint.copy(0f),tint.copy(.36f),Pearl.copy(.48f),iris.copy(.21f),
                            iris.copy(0f),iris.copy(0f),tint.copy(0f)),center)
                        rotate(156f + 6f*sin(angle*.017453292f) + 3f*light.bass) {
                            drawCircle(specular,r*.696f,style=Stroke(r*.56f),alpha=.19f+.23f*light.level)
                        }
                        drawCircle(tint.copy(.6f),r*.99f,style=Stroke(.75.dp.toPx()))
                        drawCircle(iris.copy(.70f),r*.365f,style=Stroke(1.dp.toPx()))
                        // Micro-reflections run with the vinyl while the main light stays fixed.
                        rotate(angle) {
                            for(i in 0..11) {
                                val rr = (.42f + i*.048f)*r
                                drawArc(if(i%2==0)tint else Pearl, 137.5f*i, 7f+9f*light.bar(i/12f),
                                    false,center-Offset(rr,rr),Size(rr*2,rr*2),
                                    alpha=.16f+.16f*light.high,style=Stroke(.56.dp.toPx()))
                            }
                        }
                    }
                    Box(Modifier.fillMaxSize(.342f).graphicsLayer { rotationZ=angle }.clip(CircleShape)) {
                        Cover(t,Modifier.fillMaxSize())
                    }
                    Canvas(Modifier.fillMaxSize()) {
                        val r=size.minDimension/2
                        drawCircle(White.copy(.65f),r*.345f,style=Stroke(.65.dp.toPx()))
                        drawCircle(Color(0xdd091222),r*.061f)
                        drawCircle(Brush.linearGradient(listOf(White, Color(0xff617890),Foam),
                            center-Offset(r*.03f,r*.03f),center+Offset(r*.03f,r*.03f)),r*.043f)
                        drawCircle(Color(0xff0a1525),r*.016f)
                    }
                }
                Box(Modifier.size(layout.sleeve.dp).pointerInput(song?.id) {
                    // Observe the contact point without consuming the player's tap or flick.
                    awaitEachGesture {
                        val down=awaitFirstDown(false,PointerEventPass.Initial)
                        try {
                            var finger=down
                            while(finger.pressed){
                                contact=Offset((2f*finger.position.x/size.width-1).coerceIn(-1f,1f),
                                    (2f*finger.position.y/size.height-1).coerceIn(-1f,1f))
                                val e=awaitPointerEvent(PointerEventPass.Final)
                                if(e.changes.size!=1) break
                                finger=e.changes.first()
                                if(finger.isConsumed && (finger.position-down.position).getDistance()>viewConfiguration.touchSlop)break
                            }
                        } finally { contact=Offset.Zero }
                    }
                }.graphicsLayer {
                    ui.frame
                    val rise = lift.value
                    val touch=tilt.value
                    val pulse=jacketPulse(light.bass,light.hit)
                    val drift=sin(light.body*1.55f)*light.level
                    cameraDistance=14f*density*layout.sleeve
                    rotationX=-touch.y*5f+1.9f*pulse
                    rotationY=touch.x*5f+2.4f*drift
                    scaleX=1f+.012f*pulse
                    scaleY=scaleX
                    translationX = (layout.jacketX + layout.diameter*.032f*(1f-reveal.value))*density
                    translationY = (layout.jacketY + layout.diameter*(.014f*(1f-rise)-.018f*pulse))*density
                    rotationZ = -3.2f - 1.25f*rise + .65f*drift
                }.shadow(18.dp,jacket).clip(jacket)){
                    Cover(t,Modifier.fillMaxSize(),true)
                    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(
                        White.copy(.12f),Color.Transparent,Color.Transparent,White.copy(.085f))))
                        .border(.85.dp,Brush.linearGradient(listOf(White.copy(.76f),White.copy(.12f),
                            White.copy(.42f))),jacket))
                    Canvas(Modifier.fillMaxSize()) {
                        ui.frame
                        val touch=tilt.value
                        val glow=(.115f*light.high+.07f*light.level+.12f*touch.getDistance()).coerceIn(0f,.24f)
                        if(glow>.003f && !Diagnostics.pressured){
                            val x=size.width*(.5f+.54f*sin(light.body*1.45f)+.27f*touch.x)
                            val axis=Offset(size.width*.38f,size.height*.16f)
                            val mid=Offset(x,center.y)
                            drawRect(Brush.linearGradient(listOf(Color.Transparent,light.tint(.1f).copy(.34f),
                                White,light.tint(.85f).copy(.24f),Color.Transparent),mid-axis,mid+axis),alpha=glow)
                        }
                    }
                    Box(Modifier.fillMaxHeight().fillMaxWidth(.045f).background(
                        Brush.horizontalGradient(listOf(Color.Black.copy(.30f),White.copy(.21f),
                            Color.Black.copy(.09f),Color.Transparent))))
                }
            }
        }
    }
}

// Keep the dense, stationary grooves in a separate display list.
@Composable private fun Lacquer() {
    Canvas(Modifier.fillMaxSize().graphicsLayer()) {
        val r = size.minDimension / 2
        val dark = Color(0xff030714)
        drawCircle(dark)
        drawCircle(Brush.sweepGradient(
            0f to dark, .08f to Color(0xff12172d), .135f to Color(0xff4a516c),
            .16f to Color(0xff202a43), .235f to dark, .42f to Color(0xff111629),
            .53f to dark, .595f to Color(0xff192a41), .644f to Color(0xff5b6780),
            .665f to Color(0xff2d354f), .735f to dark, .90f to Color(0xff15172a), 1f to dark
        ),r*.982f)
        val count = (r*.33f).toInt().coerceIn(28,100)
        for(i in 0 until count) {
            val rr = r*(.405f + .563f*i/count)
            val band = i%17==0
            drawCircle(Color.Black.copy(if(band).73f else .37f),rr,
                style=Stroke(r*(if(band) .58f else .22f)/count))
            drawCircle(White.copy(if(band) .19f else .072f),rr+r*.22f/count,
                style=Stroke(r*.125f/count))
        }
        drawCircle(Color(0xff050b18),r*.39f)
        drawCircle(White.copy(.32f),r*.972f,style=Stroke(.48.dp.toPx()))
        drawCircle(White.copy(.19f),r*.397f,style=Stroke(.55.dp.toPx()))
    }
}
