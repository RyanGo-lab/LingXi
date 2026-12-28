package app.lingxi

import kotlin.math.*

internal val eqHz=listOf(31,62,125,250,500,1000,2000,4000,8000,16000)
internal data class Listening(val name:String,val hint:String,val gain:List<Int>)
internal val profiles=listOf(
    Listening("均衡","",List(10){0}),
    Listening("清晰人声","歌声被伴奏盖住时，收一点低频，让字音更清楚。",listOf(-2,-1,-1,-1,0,1,2,2,1,0)),
    Listening("温暖低音","鼓点偏薄时，增加低频厚度，减少刺耳的高音。",listOf(2,3,3,1,0,0,0,-1,-1,0)),
    Listening("夜间轻听","适合小音量，轻抬两端并压低突发的大音量。",listOf(1,2,1,0,0,1,0,-1,1,1)),
    Listening("通透明亮","耳机听起来发闷时，突出弦乐和镲片的细节。",listOf(-1,0,-1,-1,0,0,1,2,2,2)),
    Listening("钢琴弦乐","让钢琴的触键更清楚，保留琴身的温暖共鸣。",listOf(0,0,1,1,0,1,1,2,1,1)),
    Listening("流行节拍","适合流行和电子乐，强调节拍与明亮的旋律。",listOf(2,3,1,0,-1,0,1,1,2,1)),
    Listening("柔化齿音","女声的嘶声太明显时，柔化中高频。",listOf(0,0,1,0,0,0,-1,-2,-3,-1)),
    Listening("对白播客","减少低沉的底噪，让对白更靠前、更好听清。",listOf(-5,-4,-3,-1,0,1,2,2,0,-2)),
    Listening("摇滚现场","让底鼓和吉他更突出，减少低中频的拥挤感。",listOf(1,2,2,-1,-2,0,2,2,1,0))
)
internal fun Listening.setting():Eq{
    val base=Eq(eqHz.mapIndexed{i,hz->Band(hz.toDouble(),gain[i].toDouble(),1.38)},compress=name=="夜间轻听")
    val peak=base.responsePlot().maxOrNull()?:0.0
    return base.copy(preamp=if(peak>.01)-kotlin.math.ceil(peak+.3) else 0.0)
}
internal fun Eq.graphic()=bands.size==12 && bands.all{it.channel==0} && bands[10].shape==ShapeEQ.LSC && bands[11].shape==ShapeEQ.HSC &&
    eqHz.indices.all{bands[it].shape==ShapeEQ.PK && bands[it].hz==eqHz[it].toDouble()}
internal fun Eq.withTone()=copy(bands=bands+listOf(Band(110.0,0.0,.707,ShapeEQ.LSC),Band(6500.0,0.0,.707,ShapeEQ.HSC)))
internal fun Eq.adjust(index:Int,gain:Double):Eq{
    if(index<0)return copy(preamp=gain.coerceIn(-24.0,6.0))
    return copy(bands=bands.mapIndexed{i,b->if(i==index)b.copy(gain=gain.coerceIn(-12.0,12.0)) else b})
}

// Log-spaced, constant-Q graphical layouts for the professional editor.
internal fun isoBands(n:Int):List<Band>{
    val centers=when(n){
        10->eqHz.map{it.toDouble()}
        15->listOf(25,40,63,100,160,250,400,630,1000,1600,2500,4000,6300,10000,16000).map{it.toDouble()}
        31->listOf(20.0,25.0,31.5,40.0,50.0,63.0,80.0,100.0,125.0,160.0,200.0,250.0,315.0,400.0,
            500.0,630.0,800.0,1000.0,1250.0,1600.0,2000.0,2500.0,3150.0,4000.0,
            5000.0,6300.0,8000.0,10000.0,12500.0,16000.0,20000.0)
        else->{
            require(n in 5..32)
            List(n){i->20.0*1000.0.pow(i.toDouble()/(n-1))}
        }
    }
    val ratio=1000.0.pow(1.0/(n-1))
    val q=when(n){31->4.318;15->2.145;10->1.414;else->sqrt(ratio)/(ratio-1)}
    return centers.map{Band(it,0.0,q)}
}
