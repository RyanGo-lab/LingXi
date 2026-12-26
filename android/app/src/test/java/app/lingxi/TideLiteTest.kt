package app.lingxi

import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.runBlocking

class TideLiteTest {
    @Test fun zenKeepsTheOriginalPartnerScale(){
        val initial=partnerSpan(false,1812f,1340f,1812,1340)
        assertEquals(1340*1.14f,initial,.01f)
        for(h in 1340..2096 step 7)assertEquals(initial,partnerSpan(false,1812f,h.toFloat(),1812,1340),.01f)
        assertTrue(partnerSpan(false,800f,1340f,1812,1340)<initial)
    }
    private val mono="[00:01]Alpha\n[00:07]Beta\n[02:55]Gamma"
    private val dual=mono+"\n[00:01]甲\n[00:07]乙\n[02:55]丙"
    private fun hit(raw:String)=Hit("Blue","Ada","",180000L,raw,true)
    @Test fun confirmationPrefersMatchedBilingualTrack()=runBlocking{
        var calls=0
        val found=collectLyrics("Blue","Ada",180000L,false,true){
            calls++
            listOf(hit(if(calls==1)mono else dual))
        }
        assertEquals(2,calls)
        assertEquals(dual,found.first().words)
        assertEquals(3,found.first().coverage.paired)
    }
    @Test fun failedConfirmationStopsAfterOneExtraQuery()=runBlocking{
        var calls=0
        val found=collectLyrics("Blue","Ada",180000L,false,true){
            calls++
            if(calls==1)listOf(hit(mono)) else throw java.io.IOException()
        }
        assertEquals(2,calls)
        assertEquals(mono,found.single().words)
    }
    @Test fun alternatingTextRequiresCompletePairs(){
        assertEquals(2,parseLrc("Alpha\n甲\nBeta\n乙").size)
        assertEquals(4,parseLrc("Alpha\n甲\nBeta\nGamma").size)
        val cue=parseLrc("[00:01]<00:01.00>Alpha\n甲\n[00:02]Beta\n乙").first()
        assertEquals("Alpha\n甲",cue.text)
        assertTrue(cue.words.isNotEmpty())
        assertEquals("Alpha",parseLrc("[00:01]Alpha\n甲\n[00:02]Beta").first().text)
    }
    @Test fun repeatedTranslationsMustAgree(){
        val rows=listOf(Line(0,"Alpha\n甲"),Line(123,"Alpha"))
        assertEquals("Alpha\n甲",completeRefrains(rows)[1].text)
        assertEquals("Alpha",completeRefrains(rows+Line(456,"Alpha\n乙"))[1].text)
    }
}
