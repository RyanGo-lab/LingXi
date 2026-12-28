package app.lingxi

import android.media.*
import android.net.Uri
import android.os.SystemClock
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.nio.*

data class LevelSource(val id:String,val location:String,val size:Long,val changed:Long,val duration:Long,val file:String){
    val stamp get()="$size|$changed|$location"
}
internal fun Track.levelSource()=LevelSource(id,location,size,changed,duration,file)
internal class LevelLibrary(private val app:Lingxi){
    private val cache by lazy{app.getSharedPreferences("loudness.v1",0)}
    val status=MutableStateFlow("")
    val running=MutableStateFlow(false)
    private var job:Job?=null
    fun read(t:LevelSource):Measured?{
        val value=cache.getString(t.id,null)?.split('|',limit=3)?:return null
        if(value.size!=3 || value[2]!=t.stamp)return null
        val l=value[0].toDoubleOrNull()?:return null
        val p=value[1].toDoubleOrNull()?:return null
        if(l !in -71.0..30.0 || p !in 1e-10..16.0)return null
        return Measured(l,p)
    }
    fun toggle(){
        if(running.value){job?.cancel();return}
        running.value=true
        job=app.scope.launch{
            var available=0;var skipped=0
            try{
                val rows=app.db.levelRows()
                for((i,row) in rows.withIndex()){
                    ensureActive()
                    status.value="分析中 ${i+1} / ${rows.size}"
                    if(read(row)!=null){available++;continue}
                    val result=try{
                        withTimeoutOrNull(180000){measure(app,Uri.parse(row.location),row.duration,row.file)}
                    }catch(e:CancellationException){throw e}catch(_:Exception){null}
                    if(result==null){skipped++;continue}
                    cache.edit().putString(row.id,"${result.lufs}|${result.peak}|${row.stamp}").apply()
                    available++
                    delay(60)
                }
                status.value=if(rows.isEmpty())"没有需要补测的歌曲" else "可用 $available 首 · 跳过 $skipped 首"
            }catch(e:CancellationException){
                status.value="已停止 · 保留 $available 首结果";throw e
            }catch(_:Exception){status.value="分析中断，已保留结果"}
            finally{running.value=false}
        }
    }
}

// One decoder at a time, no audio output. Do not publish results from a partial
// decode. Return null for multichannel, changing formats, silence and timeouts.
internal suspend fun measure(app:Lingxi,uri:Uri,expectedMs:Long,name:String=uri.lastPathSegment.orEmpty()):Measured?{
    if(uri.scheme!="content" && uri.scheme!="file")return null
    if(name.substringAfterLast('.').lowercase() in setOf("aiff","aif","aifc","au","snd")){
        return app.contentResolver.openInputStream(uri)?.buffered()?.use{stream->
            val h=AiffPcm.read(stream)
            val m=IntegratedLevel(h.hz,h.channels)
            val data=ByteArray(24576)
            val buf=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
            val input=java.io.DataInputStream(stream)
            var remaining=h.bytes
            while(remaining>0){
                currentCoroutineContext().ensureActive()
                val bytes=minOf(data.size.toLong(),remaining).toInt()
                input.readFully(data,0,bytes)
                h.native(data,bytes)
                buf.clear();buf.limit(bytes)
                while(buf.hasRemaining())for(c in 0 until h.channels){
                    val sample=if(h.floating)buf.float.toDouble() else when(h.bits){
                        16->buf.short/32768.0
                        24->((buf.get().toInt() and 255) or ((buf.get().toInt() and 255) shl 8) or (buf.get().toInt() shl 16))/8388608.0
                        else->buf.int/2147483648.0
                    }
                    m.sample(sample,c)
                }
                remaining-=bytes
            }
            m.finish()
        }
    }
    val ex=MediaExtractor()
    var decoder:MediaCodec?=null
    try{
        ex.setDataSource(app,uri,null)
        val track=(0 until ex.trackCount).firstOrNull{
            ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/")==true
        }?:return null
        ex.selectTrack(track)
        val format=ex.getTrackFormat(track)
        val duration=if(format.containsKey(MediaFormat.KEY_DURATION))format.getLong(MediaFormat.KEY_DURATION)/1000 else expectedMs
        val mime=format.getString(MediaFormat.KEY_MIME)?:return null
        var meter:IntegratedLevel?=null
        var rate=0;var ch=0;var encoding=0
        fun configure(f:MediaFormat){
            val hz=f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val count=f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            require(rate==0 || (hz==rate && count==ch))
            rate=hz;ch=count
            encoding=if(f.containsKey(MediaFormat.KEY_PCM_ENCODING))f.getInteger(MediaFormat.KEY_PCM_ENCODING)
                else AudioFormat.ENCODING_PCM_16BIT
            if(meter==null)meter=IntegratedLevel(rate,ch)
        }
        var chunks=0
        suspend fun feed(b:ByteBuffer){
            val sink=requireNotNull(meter)
            b.order(ByteOrder.LITTLE_ENDIAN)
            val width=when(encoding){
                AudioFormat.ENCODING_PCM_FLOAT,AudioFormat.ENCODING_PCM_32BIT->4
                AudioFormat.ENCODING_PCM_16BIT->2
                AudioFormat.ENCODING_PCM_8BIT->1
                AudioFormat.ENCODING_PCM_24BIT_PACKED->3
                else->error("unsupported PCM")
            }
            require(b.remaining()%(ch*width)==0)
            while(b.hasRemaining())for(c in 0 until ch){
                val sample=when(encoding){
                    AudioFormat.ENCODING_PCM_FLOAT->b.float.toDouble()
                    AudioFormat.ENCODING_PCM_16BIT->b.short/32768.0
                    AudioFormat.ENCODING_PCM_8BIT->((b.get().toInt() and 255)-128)/128.0
                    AudioFormat.ENCODING_PCM_24BIT_PACKED->((b.get().toInt() and 255) or ((b.get().toInt() and 255) shl 8) or (b.get().toInt() shl 16))/8388608.0
                    else->b.int/2147483648.0
                }
                sink.sample(sample,c)
            }
            if(++chunks%32==0)delay(1)
        }
        if(mime=="audio/raw"){
            configure(format)
            val b=ByteBuffer.allocateDirect(1024*1024)
            while(true){
                currentCoroutineContext().ensureActive()
                b.clear()
                val n=ex.readSampleData(b,0)
                if(n<0)break
                b.position(0);b.limit(n);feed(b)
                if(!ex.advance())break
            }
        }else{
            val codec=MediaCodec.createDecoderByType(mime)
            decoder=codec
            codec.configure(format,null,null,0);codec.start()
            var end=false
            val info=MediaCodec.BufferInfo()
            var last=SystemClock.elapsedRealtime()
            while(true){
                currentCoroutineContext().ensureActive()
                if(SystemClock.elapsedRealtime()-last>8000)return null
                if(!end){
                    val i=codec.dequeueInputBuffer(2000)
                    if(i>=0){
                        val b=requireNotNull(codec.getInputBuffer(i))
                        b.clear()
                        val n=ex.readSampleData(b,0)
                        if(n<0){
                            codec.queueInputBuffer(i,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            end=true
                        }else{
                            codec.queueInputBuffer(i,0,n,ex.sampleTime,0)
                            ex.advance()
                        }
                    }
                }
                val i=codec.dequeueOutputBuffer(info,if(end)5000 else 0)
                if(i==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED)configure(codec.outputFormat)
                if(i>=0){
                    try{
                        if(info.size>0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG==0){
                            if(meter==null)configure(codec.outputFormat)
                            val b=requireNotNull(codec.getOutputBuffer(i))
                            b.position(info.offset);b.limit(info.offset+info.size)
                            feed(b)
                            last=SystemClock.elapsedRealtime()
                        }
                    }finally{codec.releaseOutputBuffer(i,false)}
                    if(info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM!=0)break
                }
            }
        }
        val m=meter?:return null
        val actual=m.frames*1000/rate
        if(duration>0 && kotlin.math.abs(actual-duration)>maxOf(350L,duration/25))return null
        return m.finish()
    }finally{
        try{decoder?.release()}finally{ex.release()}
    }
}
