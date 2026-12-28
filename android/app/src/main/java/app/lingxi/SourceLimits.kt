package app.lingxi

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.sync.Mutex

internal fun retryDelay(value:String?,now:Long):Long {
    val raw=value?.trim()?:return 0
    return raw.toLongOrNull()?.coerceIn(0,86400)?.times(1000)
        ?:runCatching{(java.time.ZonedDateTime.parse(raw,java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME)
            .toInstant().toEpochMilli()-now).coerceIn(0L,86400000L)}.getOrDefault(0)
}
internal class SourceLimits {
    private val gates=ConcurrentHashMap<String,Gate>()
    fun gate(name:String)=gates.computeIfAbsent(name){Gate()}
    class Gate{
        val lock=Mutex()
        var last=0L
        var code=0
        private var strikes=0
        private var until=0L
        fun remaining(now:Long)=(until-now).coerceAtLeast(0L)
        fun ok(){strikes=0;until=0L;code=0}
        fun fail(status:Int,now:Long,retry:Long){
            if(status !in listOf(0,403,408,429,500,502,503,504))return
            code=if(status==0)503 else status
            val base=if(status==429)60000L else 15000L
            until=now+maxOf(retry,base*(1L shl strikes.coerceAtMost(4)))
            strikes++
        }
    }
}
