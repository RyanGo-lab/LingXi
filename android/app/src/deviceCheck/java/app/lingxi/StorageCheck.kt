package app.lingxi

import android.graphics.BitmapFactory
import androidx.room.Room
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],application=Lingxi::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StorageCheck{
    private val app get()=RuntimeEnvironment.getApplication() as Lingxi
    @Test fun redirectedCover()=runBlocking{
        org.junit.Assume.assumeTrue(System.getProperty("liveCovers")=="yes")
        withContext(Dispatchers.IO){
            val t=Track(location="file:///sample.flac",file="sample.flac",title="Ma Meilleure Ennemie",artist="Stromae、Pomme")
            val m=Match(t.title,t.artist,"","",0,"")
            val bytes=fetchArtBytes(app,m)
            println("cover bytes "+bytes.size)
            val stem=app.picture(t.id,bytes)
            val name="redirect.db"
            fun open()=Room.databaseBuilder(app,Store::class.java,name).build()
            val initial=open()
            try{
                initial.dao().save(t)
                assertTrue(initial.dao().revise(t,t.copy(cover=stem),"在线封面"))
            }finally{initial.close()}
            val reopened=open()
            try{
                val current=reopened.dao().find(t.id)!!
                assertEquals(t.copy(cover=stem),current)
                assertTrue(current.validArt())
                for(size in listOf(160,1000))assertNotNull(BitmapFactory.decodeFile(current.cover+size+".jpg"))
                assertTrue(reopened.dao().undo(t.id))
                assertEquals(t,reopened.dao().find(t.id))
            }finally{reopened.close()}
        }
    }
    @Test fun chosenLyricsPersist()=runBlocking{
        withContext(Dispatchers.IO){
            val t=Track(location="file:///two.flac",file="two.flac",title="Two",offset=400)
            val second=Hit("Two","B","",0,"[00:04.00]Second",true)
            app.db.save(t)
            assertTrue(app.db.useLyrics(t,second))
            val next=t.copy(lyrics=second.words,offset=0)
            assertEquals(next,app.db.find(t.id))
            assertFalse(app.db.useLyrics(next,second))
            assertFalse(app.db.useLyrics(t,second.copy(words="Stale")))
            assertTrue(app.db.useLyrics(next,second.copy(words="Third")))
            assertTrue(app.db.undo(t.id))
            assertEquals(next,app.db.find(t.id))
            assertTrue(app.db.undo(t.id))
            assertEquals(t,app.db.find(t.id))
        }
    }
    @Test fun publicCoverBatch()=runBlocking{
        org.junit.Assume.assumeTrue(System.getProperty("liveCovers")=="yes")
        withContext(Dispatchers.IO){
            val tracks=listOf(
                Track(location="content://media/external/audio/media/303",file="Ticking Away.flac",title="Ticking Away",artist="【无畏契约】2023",duration=204000),
                Track(location="content://media/external/audio/media/304",file="Midnight City.flac",title="Midnight City",artist="M83",duration=243000),
                Track(location="content://media/external/audio/media/305",file="直到你降临.flac",title="直到你降临",artist="阿肆"))
            tracks.forEach{app.db.save(it)}
            app.scraper.start(WorkPlan(tracks.map{it.id},Goal.COVER,true,false))
            withTimeout(155000){while(app.scraper.state.value.running)delay(100)}
            app.store.close()
            val again=Room.databaseBuilder(app,Store::class.java,"lingxi.db").build()
            try{
                tracks.forEach{
                    val song=again.dao().find(it.id)!!
                    println(song.title+" / "+song.artist+" / "+song.album+" saved="+song.validArt()+" "+app.scraper.note(song.id))
                }
                assertEquals(app.scraper.state.value.message,tracks.size,app.scraper.state.value.covers)
                tracks.forEach{
                    val song=again.dao().find(it.id)!!
                    assertTrue(song.validArt())
                    for(size in listOf(160,1000))assertNotNull(BitmapFactory.decodeFile(song.cover+size+".jpg"))
                }
            }finally{again.close()}
        }
    }
    @Test fun migrateOldLibrary()=runBlocking{
        withContext(Dispatchers.IO){
            val name="upgrade.db"
            val song=Track(location="content://media/external/audio/media/25",file="One.flac",title="One",favorite=true)
            val original=Room.databaseBuilder(app,Store::class.java,name).build()
            original.dao().save(song)
            original.close()
            android.database.sqlite.SQLiteDatabase.openDatabase(app.getDatabasePath(name).path,null,0).use{
                it.execSQL("DROP TABLE TrackAlias")
                it.execSQL("DROP INDEX index_Track_file")
                it.version=2
            }
            val next=Room.databaseBuilder(app,Store::class.java,name).addMigrations(aliasMigration).build()
            try{
                assertEquals(song,next.dao().snapshot().single())
                assertTrue(next.dao().consolidate().isEmpty())
            }finally{next.close()}
        }
    }
    @Test fun scanAndReopen()=runBlocking{
        withContext(Dispatchers.IO){
            val store=Room.databaseBuilder(app,Store::class.java,"scan.db").build()
            val db=store.dao()
            val a=Track(location="content://media/external/audio/media/101",file="Midnight City.flac",
                size=34000000,folder="A音乐/CMusic2025/",title="Midnight City",favorite=true,count=2)
            val b=a.copy(id="saf",location="content://com.android.externalstorage.documents/tree/primary%3AMusic/document/a",
                folder="primary:A音乐/CMusic2025",favorite=false,lyrics="kept",count=3)
            db.save(a);db.save(b)
            db.save(Playlist(name="Mix",ids=a.id+","+b.id))
            assertEquals(b.id,db.consolidate()[a.id])
            assertEquals(b.id,db.findUri(a.location)?.id)
            assertEquals(b.id,db.allLists().single().ids)
            assertTrue(db.snapshot().single().favorite)
            assertEquals(5,db.snapshot().single().count)
            db.consolidate()
            db.saveScan(null,a.copy(id="new",location="content://media/external_primary/audio/media/101",count=0))
            assertEquals("kept",db.snapshot().single().lyrics)
            assertEquals(5,db.snapshot().single().count)
            db.remove(b.id)
            assertTrue(db.aliases().isEmpty())
            assertNull(db.find(a.id))
            assertNull(db.findUri(a.location))
            store.close()
        }
    }
    @Test fun thumbnailAndDatabase()=runBlocking{
        withContext(Dispatchers.IO){
            val song=Track(location="content://media/external/audio/media/101",file="one.flac",title="One")
            val raw=javaClass.getResourceAsStream("/fixture-cover.png")!!.use{it.readBytes()}
            val stem=app.picture(song.id,raw)
            assertTrue(stem.isNotEmpty())
            val name="check.db"
            fun open()=Room.databaseBuilder(app,Store::class.java,name).build()
            val db=open()
            try{
                db.dao().save(song)
                assertTrue(db.dao().revise(song,song.copy(cover=stem),"一键刮削"))
            }finally{db.close()}
            val again=open()
            try{
                val track=again.dao().find(song.id)!!
                assertTrue(track.validArt())
                for(size in listOf(160,1000))assertNotNull(BitmapFactory.decodeFile(track.cover+size+".jpg"))
                assertTrue(again.dao().undo(track.id))
                assertEquals(song,again.dao().find(song.id))
            }finally{again.close()}
        }
    }
}
