package app.lingxi

enum class Scene(val label:String,val title:String){
 LIFE("伙伴","生命律动"),WORDS("歌词","沉浸歌词"),RECORD("黑胶","黑胶专辑");
 companion object{
    fun restore(name:String?,old:Int):Scene=entries.find{it.name==name}?:when(old){
        1,2->RECORD
        else->LIFE
    }
 }
}
fun playLength(ms:Long):String{
 val m=ms/60000
 return when{m>=60->(m/60).toString()+" 小时 "+m%60+" 分";m>0->m.toString()+" 分钟";else->clock(ms)}
}
fun insertionIndex(ids:List<String>,next:String?,previous:String?,fallback:Int):Int{
 val after=ids.indexOf(next)
 val before=ids.indexOf(previous)
 return when{after>=0->after;before>=0->before+1;else->fallback.coerceIn(0,ids.size)}
}
fun seekTarget(x:Float,width:Int,duration:Long):Long?{
 if(width<1 || duration<=0)return null
 return ((x/width).coerceIn(0f,1f)*duration).toLong()
}
