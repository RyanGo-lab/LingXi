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
data class WorkPlan(val ids:List<String>,val goal:Goal,val correct:Boolean,val local:Boolean,val expanded:Boolean=true,val refresh:Boolean=false,val broad:Boolean=false,val fingerprint:Boolean=false)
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
        val usable=hits.filter{it.autoUsable(qTitle,qArtist,length)}
        val best=if(qArtist.isBlank() && usable.map{normalizedSong(it.artist)}.distinct().size>1)null else usable.firstOrNull()
        if(best!=null)return best to hits
    }
    return null to lastHits
}

internal fun updateReview(previous:List<String>,id:String,pending:Boolean):List<String> =
    if(pending){if(id in previous)previous else previous+id}else previous-id
internal fun Track.unknownIdentity()=placeholderTitle(title) || artist.isBlank() || descriptiveArtist(artist)
internal fun Track.onlyMissing(new:Track)=new.copy(
    title=if(!locked && placeholderTitle(title))new.title else title,
    artist=if(!locked && (artist.isBlank() || descriptiveArtist(artist)))new.artist else artist,
    album=if(!locked && (!usableAlbum(album) || folderAlbum()))new.album else album,
    lyrics=lyrics.ifBlank{new.lyrics},year=year.ifBlank{new.year},author=author.ifBlank{new.author},number=number.ifBlank{new.number})
class Scraper(private val app:Lingxi){
 private val prefs=app.getSharedPreferences("scrape5",0)
 internal val vault=PrintVault(app)
 private var task:Job?=null
 private var plan=WorkPlan(prefs.getString("ids","").orEmpty().split(',').filter{it.isNotBlank()},
    Goal.entries[prefs.getInt("goal",0)],prefs.getBoolean("correct",true),prefs.getBoolean("local",false),prefs.getBoolean("expanded",false),prefs.getBoolean("refresh",false),prefs.getBoolean("broad",false),prefs.getBoolean("fingerprint",false))
 val state=MutableStateFlow(ScrapeState(plan.ids.size,prefs.getInt("done",0),prefs.getInt("saved",0),prefs.getInt("skipped",0),
    prefs.getString("review","").orEmpty().split(',').filter{it.isNotBlank()},covers=prefs.getInt("covers",0),lyrics=prefs.getInt("lyrics",0)))
 private fun checkpoint(s:ScrapeState){
    prefs.edit().putInt("done",s.done).putInt("saved",s.saved).putInt("covers",s.covers).putInt("lyrics",s.lyrics).putInt("skipped",s.skipped)
        .putString("review",s.review.joinToString(",")).apply()
    state.value=s
 }
 fun discard(){
    if(task?.isActive==true)return
    plan=plan.copy(ids=emptyList())
    prefs.edit().remove("ids").apply()
    checkpoint(ScrapeState(review=state.value.review))
 }
 suspend fun clearCovered():Int{
    if(state.value.running)return -1
    val ids=state.value.review
    val covered=withContext(Dispatchers.IO){ids.filter{app.db.find(it)?.validArt()==true}.toSet()}
    if(state.value.running)return -1
    val current=state.value
    val keep=current.review.filterNot{it in covered}
    prefs.edit().apply{for(id in covered)remove("why.$id")}.apply()
    checkpoint(current.copy(review=keep))
    return current.review.size-keep.size
 }
 fun reviewed(id:String){
    if(state.value.running)return
    prefs.edit().remove("why.$id").apply()
    checkpoint(state.value.copy(review=state.value.review-id))
 }
 fun pause(){task?.cancel()}
 val resumingPrint get()=plan.fingerprint && state.value.done<state.value.total
 internal fun start(next:WorkPlan?=null,keys:PrintKeys?=null){
    val requested=next?:plan
    if(requested.fingerprint && (keys==null || keys.client.isBlank() || next!=null && state.value.done<state.value.total))return
    if(task?.isActive==true)return
    if(next!=null){
        plan=next.copy(ids=next.ids.distinct())
        prefs.edit().putBoolean("broad",plan.broad).putBoolean("fingerprint",plan.fingerprint).putString("ids",plan.ids.joinToString(",")).putInt("goal",plan.goal.ordinal)
            .putBoolean("correct",plan.correct).putBoolean("local",plan.local).putBoolean("expanded",plan.expanded).putBoolean("refresh",plan.refresh).apply()
        checkpoint(ScrapeState(total=plan.ids.size,review=state.value.review))
    }
    state.value=state.value.copy(running=true,message="")
    task=app.scope.launch{
        val dirs=mutableMapOf<String,Map<String,Uri>>()
        try{
            var auto=if(!plan.local && !plan.fingerprint && plan.goal!=Goal.WORDS && vault.enabled)vault.read() else null
            var warning=""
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
                if(song!=null && !song.validArt() && (!plan.fingerprint || song.unknownIdentity() && !song.locked) && !isBlocked(song.folder,app.blocked.value)){
                    try{
                        val lackedCover=!song.validArt()
                        val lackedWords=song.lyrics.isBlank()
                        val first=if(plan.fingerprint)song to "" else matchSong(song,dirs)
                        val partial=song.onlyMissing(first.first)
                        val active=if(plan.fingerprint)keys else auto?.takeIf{vault.enabled && !partial.validArt() && partial.unknownIdentity() && !partial.locked}
                        val result=if(active!=null)try{
                            val print=try{localPrint(app,song)}catch(e:CancellationException){throw e}
                                catch(_:LinkageError){throw LookupStopped("本机指纹组件不可用")}
                                catch(_:Exception){null}
                            val identity=if(print!=null)lookupPrint(print,active) else null
                            when{
                                print==null->song to "无法从此文件提取指纹"
                                identity==null->song to "没有唯一可靠的指纹匹配"
                                song.locked && (likeness(song.title,identity.title)<.94 || likeness(song.artist,identity.artist)<.9)->
                                    song to "保留锁定资料，指纹候选为 "+identity.artist+" · "+identity.title
                                else->{
                                    val seed=partial.copy(title=identity.title,artist=identity.artist)
                                    val more=matchSong(seed,dirs,true)
                                    partial.onlyMissing(more.first) to more.second
                                }
                            }
                        }catch(e:CancellationException){throw e}
                        catch(e:LookupStopped){
                            if(plan.fingerprint)throw e
                            auto=null;warning=e.note
                            first.first to warning
                        }catch(e:Exception){first.first to "补查失败，已保留普通结果"}
                        else first
                        ensureActive()
                        if(!isBlocked(song.folder,app.blocked.value)){
                            val filled=song.onlyMissing(result.first)
                            val change=filled!=song
                            if(change)saved=app.db.revise(song,filled,"一键刮削")
                            val latest=if(saved)app.db.find(id) else null
                            covered=saved && latest?.validArt()==true && (lackedCover || latest.cover!=song.cover)
                            worded=saved && latest?.lyrics?.isNotBlank()==true && (lackedWords || latest.lyrics!=song.lyrics)
                            review=result.second.isNotEmpty() || change && !saved
                            android.util.Log.i("LXScrape","row="+(index+1)+" cover="+covered+" words="+worded+" review="+review)
                            reason=if(change && !saved)"资料刚刚更新，请重新核对" else result.second
                        }
                    }catch(e:CancellationException){throw e}
                    catch(e:LookupStopped){state.value=state.value.copy(message=e.note);break}
                    catch(e:NetworkStatus){
                        review=true;reason="网络服务返回 "+e.code
                    }catch(e:Exception){review=true;reason="文件或网络读取失败"}
                }
                prefs.edit().putString("why.$id",reason.ifBlank{null}).apply()
                checkpoint(prev.copy(done=index+1,saved=prev.saved+if(saved)1 else 0,
                    covers=prev.covers+if(covered)1 else 0,
                    lyrics=prev.lyrics+if(worded)1 else 0,
                    skipped=prev.skipped+if(!saved && !review)1 else 0,
                    review=updateReview(prev.review,id,review),message=warning.ifBlank{reason}))
            }
        }catch(e:CancellationException){state.value=state.value.copy(message="已暂停，可继续")}
        catch(e:Exception){state.value=state.value.copy(message="处理暂停，请检查存储后继续")}
        finally{state.value=state.value.copy(running=false,song="")}
    }
 }
 fun note(id:String)=prefs.getString("why.$id",null).orEmpty()
 private suspend fun matchSong(t:Track,dirs:MutableMap<String,Map<String,Uri>>,identified:Boolean=false):Pair<Track,String>{
    val refresh=plan.refresh && !plan.local && plan.goal!=Goal.WORDS && t.validArt()
    val wantsArt=plan.goal!=Goal.WORDS && (!t.validArt() || refresh)
    val wantsText=plan.goal!=Goal.COVER && !instrumentalTitle(t.title) && t.lyrics.isBlank()
    val wantsMeta=plan.goal==Goal.BOTH && !t.locked && (!usableAlbum(t.album) || t.folderAlbum() || t.artist.isBlank() ||
        descriptiveArtist(t.artist) || t.year.isBlank() || placeholderTitle(t.title) || '《' in trimVideoTags(t.title) || '「' in t.artist || '『' in t.artist)
    if(!wantsArt && !wantsText && !wantsMeta)return t to ""
    val correct=plan.correct && plan.goal==Goal.BOTH && !t.locked && !plan.fingerprint && !identified
    val files=runCatching{app.neighbours(t,dirs)}.getOrDefault(emptyMap())
    val m=MediaMetadataRetriever()
    val local=try{
        val ok=runCatching{m.setDataSource(app,t.uri())}.isSuccess
        app.readLocal(t,t.uri(),if(ok)m else null,sideLyric(files,t.file),sideArt(files,t.file))
    }finally{runCatching{m.release()}}
    var result=if(wantsMeta)t.localIdentity(local.tags,correct) else t
    val effectiveDuration=t.duration.takeIf{it>0}?:local.duration
    if(wantsArt && local.cover.isNotBlank())result=result.copy(cover=local.cover)
    var protectSide=false
    if(wantsText){
        var words=local.lyrics
        if(needsChinese(words)){
            val custom=java.io.File(app.filesDir,"zh-"+t.id+".lrc")
            protectSide=custom.isFile
            if(!protectSide){
                val side=translatedSide(files,t.file)
                val text=runCatching{side?.let{app.contentResolver.openInputStream(it)?.use{f->decodeText(f.bounded(1024*1024))}}}.getOrNull()
                if(!text.isNullOrBlank())words=parallelChinese(words,text)
                if(t.lyrics.isNotBlank()){
                    val original=sideLyric(files,t.file)
                    val edition=runCatching{original?.let{app.contentResolver.openInputStream(it)?.use{f->decodeText(f.bounded(1024*1024))}}}.getOrNull()
                    if(!edition.isNullOrBlank())words=translatedEdition(words,edition)
                }
            }
        }
        if(words.isNotBlank())result=result.copy(lyrics=words)
    }
    if(wantsMeta && result.lyrics!=t.lyrics)result=result.localIdentity(local.tags,correct)
    val (title,artist)=result.searchName()
    fun patchNames(name:String,who:String){
        if(!correct)return
        result=result.copy(title=if(placeholderTitle(result.title) || '《' in result.title)cleanTitle(name).ifBlank{title} else result.title,
            artist=if(result.artist.isBlank() || descriptiveArtist(result.artist))who.ifBlank{artist} else result.artist)
    }
    var problem=""
    suspend fun fetch(part:String,block:suspend ()->Unit){
        try{block()}
        catch(e:CancellationException){throw e}
        catch(e:NetworkStatus){
            problem=part+" · "+e.source+" "+e.code+"，已跳过该来源"
        }
        catch(e:Exception){problem=part+" · "+problemName(e)}
    }
    val onlySeries=title.matches(Regex("""(?i).*(?:(?<![a-z])(?:OP|ED)|主题曲|片头曲|片尾曲)\s*\d*""")) && artist.isBlank()
    if(onlySeries)problem="只有作品或片头片尾标记，请补充曲名"
    if(!onlySeries && !plan.local && title.isNotBlank() && !placeholderTitle(title) && !title.matches(Regex("""\d{8}[_-]\d{6}"""))){
        var seekArt=wantsArt && (refresh || !result.validArt())
        val release=local.tags["MUSICBRAINZALBUMID"].orEmpty().trim()
        if(seekArt && release.matches(Regex("(?i)[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}"))){
            val byId=Match(title,artist,result.album,result.year,effectiveDuration,release)
            try{
                val art=app.picture(t.id,fetchArtBytes(app,byId))
                if(art.isNotEmpty()){result=result.copy(cover=art);seekArt=false}
            }catch(e:CancellationException){throw e}
            catch(_:Exception){ /* A failed release lookup must not block the remaining sources. */ }
        }

        val seen=mutableMapOf<String,List<Match>>()
        var matchedTitle=title
        var matchedArtist=artist
        // Resolve official album/cover first so lyrics lookup benefits from verified title, artist and duration.
        if(seekArt || wantsMeta)fetch("专辑"){
            val lastEdit=if(refresh)app.db.latest(t.id) else null
            val automaticAlbum=lastEdit?.reason=="一键刮削" &&
                decodeChanges(lastEdit.delta).any{it.key==2 && it.after==t.album}
            val hint=if(automaticAlbum || result.folderAlbum())local.tags["ALBUM"]?.takeIf(::usableAlbum).orEmpty()
                else result.album.takeIf(::usableAlbum).orEmpty()
            val found=findRecordings(app,title,artist,effectiveDuration,seen=seen,album=hint,automatic=true,broad=plan.broad)
            val official=found.filter{it.canAutoCover(title,artist,effectiveDuration,hint)}
            val others=if(refresh)emptyList() else found.filter{it.alternateArt(title,artist,effectiveDuration,hint,plan.broad) || it.confirmedArt(found,title,artist,effectiveDuration,hint)}
            val ranked=(official+others).distinct()
            val ambiguous=artist.isBlank() && ranked.map{normalizedSong(it.artist)}.distinct().size>1
            val rows=if(ambiguous)emptyList() else ranked
            if(seekArt && rows.isEmpty())problem=when{
                found.isEmpty()->"曲库未返回封面候选"
                ambiguous->"同名同长的歌手不止一位，请预览封面"
                else->"已有候选，歌手、版本或时长待核对"
            }
            var match=rows.firstOrNull()
            if(seekArt){
                var last:Exception?=null
                for(row in rows.distinctBy{it.artLinks().firstOrNull().orEmpty()}.take(3)){
                    val art=try{app.picture(t.id,fetchArtBytes(app,row))}
                    catch(e:CancellationException){throw e}
                    catch(e:Exception){
                        // A different candidate may use a different image host.
                        last=e;continue
                    }
                    if(art.isNotBlank()){result=result.copy(cover=art);match=row;break}
                }
                if(rows.isNotEmpty() && result.cover==t.cover)problem=last?.let{"封面 · "+problemName(it)}?:"未找到可靠发行封面"
            }
            if(match!=null && match !in official && (!match.matchFor(title,artist,effectiveDuration).safe || match.length==0L))
                problem="已找到补充来源的封面，请核对版本"
            match?.let{m->
                if(m.title.isNotBlank() && m.matchFor(title,artist,effectiveDuration).safe)matchedTitle=recordingTitle(cleanTitle(m.title))
                if(m.artist.isNotBlank())matchedArtist=m.artist
                // Keep unknown local duration unknown. A web result cannot verify its own timing.
                patchNames(m.title,m.artist)
                if((!t.locked || automaticAlbum) && plan.goal==Goal.BOTH)result=result.copy(album=hint.ifBlank{m.album},year=result.year.ifBlank{m.year},
                    author=result.author.ifBlank{m.composer},number=result.number.ifBlank{m.trackNo})
            }
        }
        if(wantsText && !protectSide && (result.lyrics.isBlank() || needsChinese(result.lyrics)))fetch("歌词"){
            val trace=mutableListOf<String>()
            val (best,hits)=bestAutoLyrics(app,matchedTitle,matchedArtist,effectiveDuration,title,artist,plan.expanded,trace,seen)
            if(result.lyrics.isNotBlank()){
                val original=result.lyrics
                val paired=hits.asSequence().filter{it.coverage.paired>0 && it.autoUsable(matchedTitle,matchedArtist,effectiveDuration)}
                    .map{translatedEdition(original,it.words)}.filter{it!=original}.maxByOrNull{coverage(it).paired}
                if(paired!=null)result=result.copy(lyrics=paired)
            }else if(best!=null){
                val dual=hits.asSequence().filter{it!==best && it.coverage.paired>0 &&
                    it.autoUsable(matchedTitle,matchedArtist,effectiveDuration)}
                    .map{translatedEdition(best.words,it.words)}.filter{it!=best.words}.maxByOrNull{coverage(it).paired}
                result=result.copy(lyrics=dual?:best.words)
                patchNames(best.song,best.artist)
            }else if(problem.isEmpty()){
                problem=(if(hits.isEmpty())"未找到歌词" else "有候选，歌手、版本或时长需核对")+" · "+trace.distinct().joinToString("，")
            }
        }
    }
    // Reserve the edit lock for user edits. Future scans may supply better tags.
    val reason=when{
        problem.isNotEmpty()->problem
        wantsArt && !result.validArt()->"没有可靠匹配的封面"
        wantsText && result.lyrics.isBlank()->"没有可靠匹配的歌词"
        wantsArt && result.validArt()->""
        wantsMeta && (!usableAlbum(result.album) || result.folderAlbum() || result.artist.isBlank() || descriptiveArtist(result.artist))->"专辑或歌手待核对"
        else->""
    }
    return result to reason
 }
}
