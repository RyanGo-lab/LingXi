package app.lingxi

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.AudioFormat
import android.os.SystemClock
import androidx.annotation.Keep
import java.nio.ByteOrder
import kotlinx.coroutines.*
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

@Keep internal object Prints {
    init {System.loadLibrary("lxprint")}
    external fun create(rate:Int,channels:Int):Long
    external fun push(p:Long,data:ShortArray,count:Int):Boolean
    external fun finish(p:Long):String?
    external fun close(p:Long)
}

internal data class LocalPrint(val code:String,val seconds:Int)
internal suspend fun localPrint(app:Lingxi,song:Track):LocalPrint=withContext(Dispatchers.IO){
    val ext=MediaExtractor()
    var decoder:MediaCodec?=null
    var handle=0L
    try{
        ext.setDataSource(app,song.uri(),null)
        val index=(0 until ext.trackCount).first{ext.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/")==true}
        ext.selectTrack(index)
        val format=ext.getTrackFormat(index)
        val seconds=(if(song.duration>0)song.duration/1000 else format.getLong(MediaFormat.KEY_DURATION)/1000000).toInt()
        require(seconds in 10..86400)
        val codec=MediaCodec.createDecoderByType(requireNotNull(format.getString(MediaFormat.KEY_MIME)))
        decoder=codec
        codec.configure(format,null,null,0)
        codec.start()
        val info=MediaCodec.BufferInfo()
        var eos=false
        var total=0L
        var perSecond=0
        var chunk=ShortArray(8192)
        val deadline=SystemClock.elapsedRealtime()+25000
        while(true){
            ensureActive()
            check(SystemClock.elapsedRealtime()<deadline)
            if(!eos){
                val i=codec.dequeueInputBuffer(5000)
                if(i>=0){
                    val data=requireNotNull(codec.getInputBuffer(i))
                    data.clear()
                    val n=ext.readSampleData(data,0)
                    if(n<0){
                        codec.queueInputBuffer(i,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        eos=true
                    }else{
                        codec.queueInputBuffer(i,0,n,ext.sampleTime,0)
                        ext.advance()
                    }
                }
            }
            val i=codec.dequeueOutputBuffer(info,5000)
            if(i<0)continue
            try{
                if(info.size>0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG==0){
                    val out=codec.getOutputFormat(i)
                    val hz=out.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    val ch=out.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    require(ch in 1..2 && hz in 8000..192000)
                    if(handle==0L){
                        handle=Prints.create(hz,ch)
                        check(handle!=0L)
                        perSecond=hz*ch
                    }
                    check(perSecond==hz*ch)
                    val pcm=if(out.containsKey(MediaFormat.KEY_PCM_ENCODING))out.getInteger(MediaFormat.KEY_PCM_ENCODING) else AudioFormat.ENCODING_PCM_16BIT
                    val b=requireNotNull(codec.getOutputBuffer(i)).order(ByteOrder.LITTLE_ENDIAN)
                    b.position(info.offset);b.limit(info.offset+info.size)
                    val width=when(pcm){2->2;4,22->4;21->3;else->error("PCM")}
                    val n=minOf(info.size/width,(120L*perSecond-total).toInt())
                    if(chunk.size<n)chunk=ShortArray(n)
                    if(pcm==2)b.asShortBuffer().get(chunk,0,n) else repeat(n){k->
                        chunk[k]=when(pcm){
                            4->(b.float.coerceIn(-1f,1f)*32767).toInt().toShort()
                            21->{b.get();b.short}
                            else->(b.int shr 16).toShort()
                        }
                    }
                    if(n>0)check(Prints.push(handle,chunk,n))
                    total+=n
                }
            }finally{codec.releaseOutputBuffer(i,false)}
            if(info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM!=0 || (perSecond>0 && total>=120L*perSecond))break
        }
        check(handle!=0L && total>=perSecond*8L)
        LocalPrint(requireNotNull(Prints.finish(handle)).also{check(it.length>15)},seconds)
    }finally{
        if(handle!=0L)Prints.close(handle)
        decoder?.release()
        ext.release()
    }
}

internal class LookupStopped(val note:String):Exception()
internal class PrintKeys(val client:String,val user:String)
internal data class PrintHit(val title:String,val artist:String,val score:Double)
internal fun uniquePrint(matches:List<PrintHit>):PrintHit?{
    val choices=matches.filter{it.title.isNotBlank() && it.artist.isNotBlank()}
        .sortedByDescending{it.score}.distinctBy{normalizedSong(it.title) to normalizedSong(it.artist)}
    val best=choices.firstOrNull()?:return null
    return best.takeIf{it.score>=.86 && (choices.size==1 || it.score-choices[1].score>=.08)}
}
internal fun readPrint(root:JSONObject,seconds:Int):PrintHit?{
    if(root.optString("status")!="ok"){
        val error=root.optJSONObject("error")?.optInt("code")
        throw LookupStopped(when(error){
            21->"服务要求个人密钥，请在补查时填写"
            14->"指纹服务限流，请稍后继续"
            else->"指纹查询未获准，请检查应用密钥和个人密钥（错误 "+error+"）"
        })
    }
    val results=root.optJSONArray("results")?:return null
    val matches=mutableListOf<PrintHit>()
    for(i in 0 until results.length()){
        val r=results.optJSONObject(i)?:continue
        val items=r.optJSONArray("recordings")?:continue
        for(j in 0 until items.length()){
            val row=items.optJSONObject(j)?:continue
            val duration=row.optInt("duration")
            if(duration>0 && kotlin.math.abs(duration-seconds)>8)continue
            val artists=row.optJSONArray("artists")?:continue
            val who=(0 until artists.length()).mapNotNull{artists.optJSONObject(it)?.optString("name")}.joinToString(" / ")
            matches+=PrintHit(row.optString("title").take(300),who.take(300),r.optDouble("score",0.0))
        }
    }
    return uniquePrint(matches)
}
private val lookupHttp by lazy {OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
    .callTimeout(14,TimeUnit.SECONDS).retryOnConnectionFailure(false).build()}
internal suspend fun lookupPrint(track:LocalPrint,keys:PrintKeys):PrintHit?=withContext(Dispatchers.IO){
    delay(450)
    val req=Request.Builder().url("https://api.acoustid.org/v2/lookup")
        .header("Acoustid-App-Key",keys.client)
        .apply{if(keys.user.isNotBlank())header("Acoustid-User-Key",keys.user)}
        .post(FormBody.Builder().add("meta","recordings").add("duration",track.seconds.toString())
            .add("fingerprint",track.code).build()).build()
    try{
        lookupHttp.newCall(req).execute().use{response->
            val raw=response.body?.byteStream()?.use{it.bounded(1024*1024)}?:throw LookupStopped("指纹服务无响应")
            if(response.code in listOf(429,503))throw LookupStopped("指纹服务繁忙，请稍后继续")
            readPrint(JSONObject(String(raw,Charsets.UTF_8)),track.seconds)
        }
    }catch(e:CancellationException){throw e}
    catch(e:LookupStopped){throw e}
    catch(_:Exception){throw LookupStopped("暂时无法连接指纹服务，进度已保留")}
}
