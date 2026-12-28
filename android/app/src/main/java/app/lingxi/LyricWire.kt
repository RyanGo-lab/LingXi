package app.lingxi

import java.net.*
import java.io.ByteArrayOutputStream
import javax.net.ssl.SSLException

internal fun SourceQuery.address():String{
    fun encode(s:String)=URLEncoder.encode(s,"UTF-8").replace("+","%20")
    val base=if(extra)"https://api.lrc.cx/jsonapi?title=" else
        "https://lrclib.net/api/search?"+if(query.free)"q=" else "track_name="
    return base+encode(query.song)+if(query.artist.isBlank())"" else
        (if(extra)"&artist=" else "&artist_name=")+encode(query.artist)
}

// A cover service may send a plain HTTP Location for an HTTPS-capable CDN.
// Never transmit a request over cleartext or forward contact details across hosts.
internal fun artLocation(origin:String,current:String,location:String?):String?{
    if(location.isNullOrBlank())return null
    val uri=runCatching{URI(current).resolve(location.trim())}.getOrNull()?:return null
    val host=uri.host?.lowercase()?:return null
    if(uri.scheme !in listOf("http","https") || uri.port!=-1 || uri.userInfo!=null)return null
    if(origin.startsWith("https://coverartarchive.org/")){
        if(host=="coverartarchive.org" || host=="archive.org" || host.endsWith(".archive.org"))
            return "https:"+uri.rawSchemeSpecificPart
        return null
    }
    return safeImage(uri.toString()).ifEmpty{null}
}

internal fun requestBytes(url:String,contact:String,timeout:Int,checkActive:()->Unit):ByteArray{
    val art=url.startsWith("https://coverartarchive.org/") || url.startsWith("https://api.lrc.cx/cover?") ||
        (safeImage(url).isNotEmpty() && !url.startsWith("https://api.lrc.cx/"))
    val limit=(if(art)12 else 4)*1024*1024
    val start=System.nanoTime()
    val visited=mutableSetOf<String>()
    var current=url
    while(true){
        checkActive()
        if(visited.size>=6 || !visited.add(current))throw ProtocolException("redirect loop")
        val conn=URL(current).openConnection() as HttpURLConnection
        conn.connectTimeout=timeout;conn.readTimeout=timeout
        conn.useCaches=false
        if(art)conn.instanceFollowRedirects=false
        conn.setRequestProperty("User-Agent","Lingxi/1.3.0 ("+(if(art)"" else contact).ifBlank{"Android app.lingxi"}+")")
        try{
            val code=conn.responseCode
            if(art && code in listOf(301,302,303,307,308)){
                current=artLocation(url,current,conn.getHeaderField("Location"))?:throw ProtocolException("cover redirect")
                if(System.nanoTime()-start>25000000000L)throw SocketTimeoutException()
                continue
            }
            if(code!=200)throw NetworkStatus(code,retryMs=retryDelay(conn.getHeaderField("Retry-After"),System.currentTimeMillis()))
            return conn.inputStream.use{input->
                val out=ByteArrayOutputStream()
                val buf=ByteArray(8192)
                while(true){
                    checkActive()
                    if(System.nanoTime()-start>25000000000L)throw SocketTimeoutException()
                    val n=input.read(buf);if(n<0)break
                    check(out.size()+n<=limit);out.write(buf,0,n)
                }
                out.toByteArray()
            }
        }finally{conn.disconnect()}
    }
}
internal fun problemName(e:Exception)=when(e){
    is NetworkStatus->when(e.code){404->"未收录";429->"请求限流";else->"HTTP "+e.code}
    is ProtocolException->"封面跳转地址无效或不受支持"
    is UnknownHostException->"域名解析失败"
    is SSLException->"安全连接失败"
    is SocketTimeoutException->"连接超时"
    is java.io.IOException->"无法连接"
    else->"返回格式异常"
}
