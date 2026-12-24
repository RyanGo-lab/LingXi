package app.lingxi

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.io.IOException
import kotlin.math.abs

suspend fun findBrainz(app:Lingxi,title:String,artist:String,length:Long,contact:String):List<Match> = withContext(Dispatchers.IO){
    val found=mutableListOf<Match>()
    val compact=lyricQueries(title,artist).lastOrNull()?.song?.cleanSearch()?:return@withContext emptyList()
    val queries=listOf(Triple(title.cleanSearch(),artist,false),Triple(compact,artist.substringBefore('/').trim(),false),
        Triple(compact,"",false),Triple(compact,artist,true)).distinct()
    for((name,who,broad) in queries){
        ensureActive()
        try{found+=Catalog.search(app,name,who,contact,broad)}
        catch(e:CancellationException){throw e}
        catch(e:Exception){if(found.isEmpty())throw e else break}
        if(found.any{it.matchFor(title,artist,length).safe && it.release.isNotBlank()})break
    }
    candidates(found,title,artist,length)
}
enum class Goal(val label:String){COVER("补封面"),WORDS("补歌词"),BOTH("补齐资料")}
data class WorkPlan(val ids:List<String>,val goal:Goal,val correct:Boolean,val local:Boolean,val expanded:Boolean=true)
data class ScrapeState(val total:Int=0,val done:Int=0,val saved:Int=0,val skipped:Int=0,
    val review:List<String> = emptyList(),val running:Boolean=false,val song:String="",val message:String="",val covers:Int=0,val lyrics:Int=0)

internal fun Hit.autoUsable(title:String,artist:String,length:Long):Boolean{
    val fit=matchFor(title,artist,length)
    if(fit.safe)return true
    if(source!="LrcAPI" || !synced || cues<4 || fit.variant)return false
    val base=fit(title,artist,length,song,this.artist,duration)
    val withinEnd=length<=0L || lastCue<=length+4000L
    return withinEnd && base.safe && lastCue>=10000L
}

internal suspend fun bestAutoLyrics(
    app:Lingxi,
    primaryTitle:String,
    primaryArtist:String,
    length:Long,
    altTitle:String="",
    altArtist:String="",
    expanded:Boolean=true,
    trace:MutableList<String>?=null,
    seen:MutableMap<String,List<Match>>?=null
):Pair<Hit?,List<Hit>>{
    val pairs=buildList{
        if(primaryTitle.isNotBlank())add(primaryTitle to primaryArtist)
        if(altTitle.isNotBlank() && (altTitle!=primaryTitle || altArtist!=primaryArtist))add(altTitle to altArtist)
    }
    var lastHits=emptyList<Hit>()
    for((qTitle,qArtist) in pairs){
        val hits=searchLyrics(app,qTitle,qArtist,length,0,expanded,trace,seen)
        lastHits=hits
        val best=hits.firstOrNull{it.autoUsable(qTitle,qArtist,length)}
        if(best!=null)return best to hits
    }
    return null to lastHits
}

class Scraper(private val app:Lingxi){
 private val prefs=app.getSharedPreferences("scrape5",0)
 private var task:Job?=null
 private var plan=WorkPlan(prefs.getString("ids","").orEmpty().split(',').filter{it.isNotBlank()},
    Goal.entries[prefs.getInt("goal",0)],prefs.getBoolean("correct",true),prefs.getBoolean("local",false),prefs.getBoolean("expanded",false))
 val state=MutableStateFlow(ScrapeState(plan.ids.size,prefs.getInt("done",0),prefs.getInt("saved",0),prefs.getInt("skipped",0),
    prefs.getString("review","").orEmpty().split(',').filter{it.isNotBlank()},covers=prefs.getInt("covers",0),lyrics=prefs.getInt("lyrics",0)))
 private fun checkpoint(s:ScrapeState){
    prefs.edit().putInt("done",s.done).putInt("saved",s.saved).putInt("covers",s.covers).putInt("lyrics",s.lyrics).putInt("skipped",s.skipped)
        .putString("review",s.review.joinToString(",")).apply()
    state.value=s
 }
 fun discard(){
    if(task?.isActive==true)return
    prefs.edit().clear().apply()
    plan=plan.copy(ids=emptyList())
    state.value=ScrapeState()
 }
 fun pause(){task?.cancel()}
 fun start(next:WorkPlan?=null){
    if(task?.isActive==true)return
    if(next!=null){
        plan=next.copy(ids=next.ids.distinct())
        prefs.edit().clear().putString("ids",plan.ids.joinToString(",")).putInt("goal",plan.goal.ordinal)
            .putBoolean("correct",plan.correct).putBoolean("local",plan.local).putBoolean("expanded",plan.expanded).apply()
        checkpoint(ScrapeState(total=plan.ids.size))
    }
    state.value=state.value.copy(running=true,message="")
    task=app.scope.launch{
        val dirs=mutableMapOf<String,Map<String,Uri>>()
        try{
            val aliases=app.fileIndex.await()
            for(index in state.value.done until plan.ids.size){
                ensureActive()
                val id=aliases[plan.ids[index]]?:plan.ids[index]
                val song=app.db.find(id)
                val prev=state.value
                state.value=prev.copy(song=song?.title.orEmpty())
                var saved=false
                var covered=false
                var worded=false
                var review=false
                var reason=""
                if(song!=null && !isBlocked(song.folder,app.blocked.value)){
                    try{
                        val lackedCover=!song.validArt()
                        val lackedWords=song.lyrics.isBlank()
                        val result=matchSong(song,dirs)
                        ensureActive()
                        if(!isBlocked(song.folder,app.blocked.value)){
                            val change=result.first!=song
                            if(change)saved=app.db.revise(song,result.first,"一键刮削")
                            val latest=if(saved)app.db.find(id) else null
                            covered=saved && lackedCover && latest?.validArt()==true
                            worded=saved && lackedWords && latest?.lyrics?.isNotBlank()==true
                            review=result.second.isNotEmpty() || change && !saved
                            reason=if(change && !saved)"资料刚刚更新，请重新核对" else result.second
                        }
                    }catch(e:CancellationException){throw e}
                    catch(e:NetworkStatus){
                        if(e.code in listOf(429,503)){state.value=state.value.copy(message="服务限流，已暂停。请稍后继续");break}
                        review=true;reason="网络服务返回 "+e.code
                    }catch(e:Exception){review=true;reason="文件或网络读取失败"}
                }
                prefs.edit().putString("why.$id",reason.ifBlank{null}).apply()
                checkpoint(prev.copy(done=index+1,saved=prev.saved+if(saved)1 else 0,
                    covers=prev.covers+if(covered)1 else 0,
                    lyrics=prev.lyrics+if(worded)1 else 0,
                    skipped=prev.skipped+if(!saved && !review)1 else 0,
                    review=if(review)prev.review+id else prev.review,message=if(reason.isNotBlank())reason else prev.message))
            }
        }catch(e:CancellationException){state.value=state.value.copy(message="已暂停，可继续")}
        catch(e:Exception){state.value=state.value.copy(message="处理暂停，请检查存储后继续")}
        finally{state.value=state.value.copy(running=false,song="")}
    }
 }
 fun note(id:String)=prefs.getString("why.$id",null).orEmpty()
 private suspend fun matchSong(t:Track,dirs:MutableMap<String,Map<String,Uri>>):Pair<Track,String>{
    val wantsArt=plan.goal!=Goal.WORDS && !t.validArt()
    val wantsText=plan.goal!=Goal.COVER && t.lyrics.isBlank() && !instrumentalTitle(t.title)
    val wantsMeta=plan.goal==Goal.BOTH && !t.locked && (t.album.isBlank() || t.artist.isBlank() || t.year.isBlank())
    if(!wantsArt && !wantsText && !wantsMeta)return t to ""
    var result=t
    var effectiveDuration=t.duration
    if(wantsArt || wantsText || effectiveDuration<=0L){
        val files=runCatching{app.neighbours(t,dirs)}.getOrDefault(emptyMap())
        val m=MediaMetadataRetriever()
        val local=try{
            val ok=runCatching{m.setDataSource(app,t.uri())}.isSuccess
            app.readLocal(t,t.uri(),if(ok)m else null,sideLyric(files,t.file),sideArt(files,t.file))
        }finally{runCatching{m.release()}}
        if(wantsArt && local.cover.isNotBlank())result=result.copy(cover=local.cover)
        if(wantsText && local.lyrics.isNotBlank())result=result.copy(lyrics=local.lyrics)
        if(effectiveDuration<=0L && local.duration>0L)effectiveDuration=local.duration
    }
    val (title,artist)=t.searchName()
    fun patchNames(name:String,who:String){
        if(t.locked || !plan.correct)return
        result=result.copy(title=cleanTitle(name).ifBlank{title},artist=who.ifBlank{artist})
    }
    var problem=""
    suspend fun fetch(part:String,block:suspend ()->Unit){
        try{block()}
        catch(e:CancellationException){throw e}
        catch(e:NetworkStatus){
            if(e.code==429 || e.code==503)throw e
            problem=part+"服务返回 "+e.code
        }
        catch(e:Exception){problem=part+" · "+problemName(e)}
    }
    if(!plan.local && title.isNotBlank()){
        val seen=mutableMapOf<String,List<Match>>()
        var matchedTitle=title
        var matchedArtist=artist
        // Resolve official album/cover first so lyrics lookup benefits from verified title, artist and duration.
        if(wantsArt && !result.validArt() || wantsMeta)fetch("专辑"){
            val found=findRecordings(app,title,artist,effectiveDuration,seen=seen)
            val ranked=found.filter{it.matchFor(title,artist,effectiveDuration).safe}
            val ambiguous=artist.isBlank() && ranked.map{normalizedSong(it.artist)}.distinct().size>1
            val rows=if(ambiguous)emptyList() else ranked
            if(wantsArt && !result.validArt() && rows.isEmpty())problem=when{
                found.isEmpty()->"曲库未返回封面候选"
                ambiguous->"同名同长的歌手不止一位，请预览封面"
                else->"已有候选，歌手、版本或时长待核对"
            }
            var match=rows.firstOrNull()
            if(wantsArt && !result.validArt()){
                var last:Exception?=null
                for(row in rows.distinctBy{it.artLinks().firstOrNull().orEmpty()}.take(3)){
                    val art=try{loadCover(app,t,row)}
                    catch(e:CancellationException){throw e}
                    catch(e:Exception){
                        if(e is NetworkStatus && e.code in listOf(429,503))throw e
                        last=e;continue
                    }
                    if(art.isNotBlank()){result=result.copy(cover=art);match=row;break}
                }
                if(!result.validArt())last?.let{problem="封面 · "+problemName(it)}
            }
            match?.let{m->
                if(m.title.isNotBlank())matchedTitle=cleanTitle(m.title)
                if(m.artist.isNotBlank())matchedArtist=m.artist
                if(effectiveDuration<=0L && m.length>0L)effectiveDuration=m.length
                patchNames(m.title,m.artist)
                if(!t.locked)result=result.copy(album=t.album.ifBlank{m.album},year=t.year.ifBlank{m.year},
                    author=t.author.ifBlank{m.composer},number=t.number.ifBlank{m.trackNo})
            }
        }
        if(wantsText && result.lyrics.isBlank())fetch("歌词"){
            val trace=mutableListOf<String>()
            val (best,hits)=bestAutoLyrics(app,matchedTitle,matchedArtist,effectiveDuration,title,artist,plan.expanded,trace,seen)
            if(best!=null){
                result=result.copy(lyrics=best.words)
                patchNames(best.song,best.artist)
            }else if(problem.isEmpty()){
                problem=(if(hits.isEmpty())"未找到歌词" else "有候选，歌手、版本或时长需核对")+" · "+trace.distinct().joinToString("，")
            }
        }
    }
    if(result.title!=t.title || result.artist!=t.artist)result=result.copy(locked=true)
    val reason=when{
        problem.isNotEmpty()->problem
        wantsArt && !result.validArt()->"没有可靠匹配的封面"
        wantsText && result.lyrics.isBlank()->"没有可靠匹配的歌词"
        wantsMeta && (result.album.isBlank() || result.artist.isBlank())->"专辑或歌手待核对"
        else->""
    }
    return result to reason
 }
}
