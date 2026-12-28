package app.lingxi

import androidx.media3.common.C
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

class EleventhTest {
    private val sampleThemes = listOf(
        Theme("海息", floatArrayOf(.07f, .87f, 1f, .32f, .31f, 1f, .91f, .28f, .80f, .70f, .95f, 1f)),
        Theme("潮蓝", floatArrayOf(.18f, .62f, 1f, .30f, .45f, .96f, .48f, .38f, .95f, .80f, .93f, 1f))
    )

    @Test fun analyzerSanitizesNonFiniteAndInvalidRate() {
        val fft = Analyzer()
        val poisoned = FloatArray(2048) { i ->
            when (i % 7) {
                0 -> Float.NaN
                1 -> Float.POSITIVE_INFINITY
                2 -> Float.NEGATIVE_INFINITY
                else -> (0.4 * sin(2 * PI * 880 * i / 48000)).toFloat()
            }
        }
        val s = fft.analyze(poisoned, 48000, 1000L)
        assertTrue(s.bass.isFinite() && s.bass in 0f..1f)
        assertTrue(s.mid.isFinite() && s.mid in 0f..1f)
        assertTrue(s.high.isFinite() && s.high in 0f..1f)
        assertTrue(s.rms.isFinite() && s.rms >= 0f)
        assertTrue(s.centroid.isFinite() && s.centroid >= 0f)
        assertTrue(s.hit.isFinite() && s.hit in 0f..1f)
        assertTrue(s.bins.all { it.isFinite() && it in 0f..1f })

        val badRate = fft.analyze(FloatArray(2048) { 0.5f }, 0, 2000L)
        assertEquals(0f, badRate.rms, 0f)
        assertTrue(badRate.bins.all { it == 0f })

        val shortBuf = fft.analyze(FloatArray(16) { 0.5f }, 44100, 3000L)
        assertEquals(0f, shortBuf.rms, 0f)
    }

    @Test fun lightingSurvivesPoisonedSpectrumAndRecovers() {
        val l = Lighting()
        val clean = Analyzer().analyze(
            FloatArray(2048) { i -> (0.5 * sin(2 * PI * 880 * i / 48000)).toFloat() },
            48000,
            100L
        )
        repeat(10) { l.step(1f / 60f, clean, false, 0, sampleThemes, 1f) }

        val badBins = FloatArray(96) { if (it % 2 == 0) Float.NaN else Float.POSITIVE_INFINITY }
        val toxic = Spectrum(
            ms = 200L,
            bass = Float.NaN,
            mid = Float.POSITIVE_INFINITY,
            high = Float.NEGATIVE_INFINITY,
            rms = Float.NaN,
            centroid = Float.NaN,
            hit = Float.NaN,
            bins = badBins
        )
        l.step(1f / 60f, toxic, false, 0, sampleThemes, 1f)
        l.step(Float.NaN, toxic, false, 0, sampleThemes, Float.NaN)
        l.step(Float.POSITIVE_INFINITY, toxic, false, 0, sampleThemes, 1f)
        l.step(-1f, toxic, false, 0, sampleThemes, -2f)

        // Force-corrupt public state and confirm self-healing on next step.
        l.level = Float.NaN
        l.hit = Float.NaN
        l.body = Float.NaN
        l.phase = Float.NaN
        l.colors.fill(Float.NaN)
        l.step(1f / 60f, clean, false, 0, sampleThemes, 1f)

        fun assertHealthy() {
            assertTrue(l.bass.isFinite() && l.bass in 0f..1f)
            assertTrue(l.mid.isFinite() && l.mid in 0f..1f)
            assertTrue(l.high.isFinite() && l.high in 0f..1f)
            assertTrue(l.hit.isFinite() && l.hit in 0f..1f)
            assertTrue(l.level.isFinite() && l.level in 0f..1f)
            assertTrue(l.phase.isFinite())
            assertTrue(l.body.isFinite())
            assertTrue(l.clock.isFinite())
            assertTrue(l.colors.all { it.isFinite() && it in 0f..1f })
            assertTrue(l.bar(0.5f).isFinite() && l.bar(0.5f) in 0f..1f)
            assertTrue(l.bar(Float.NaN).isFinite() && l.bar(Float.NaN) in 0f..1f)
            val c1 = l.tint(0.06f)
            val c2 = l.tint(Float.NaN)
            assertTrue(c1.red.isFinite() && c1.green.isFinite() && c1.blue.isFinite())
            assertTrue(c2.red.isFinite() && c2.green.isFinite() && c2.blue.isFinite())
        }
        assertHealthy()

        repeat(30) { l.step(1f / 60f, clean, false, 0, sampleThemes, 1f) }
        assertHealthy()
        assertTrue("Lighting failed to recover normal level", l.level > 0.1f)
    }

    @Test fun pcmSampleSanitizesNonFiniteAndShortBuffers() {
        val floats = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
            .putFloat(Float.NaN)
            .putFloat(Float.POSITIVE_INFINITY)
            .putFloat(Float.NEGATIVE_INFINITY)
            .putFloat(0.25f)
        floats.flip()
        assertEquals(0f, pcmSample(floats, C.ENCODING_PCM_FLOAT), 0f)
        assertEquals(0f, pcmSample(floats, C.ENCODING_PCM_FLOAT), 0f)
        assertEquals(0f, pcmSample(floats, C.ENCODING_PCM_FLOAT), 0f)
        assertEquals(0.25f, pcmSample(floats, C.ENCODING_PCM_FLOAT), 0f)

        val tiny = ByteBuffer.allocate(1).order(ByteOrder.LITTLE_ENDIAN).put(42)
        tiny.flip()
        assertEquals(0f, pcmSample(tiny, C.ENCODING_PCM_16BIT), 0f)
        assertEquals(0f, pcmSample(tiny, C.ENCODING_PCM_24BIT), 0f)
        assertEquals(0f, pcmSample(tiny, C.ENCODING_PCM_32BIT), 0f)
        assertEquals(0f, pcmSample(tiny, C.ENCODING_PCM_FLOAT), 0f)
        assertEquals(0f, pcmSample(tiny, 999999), 0f)
    }

    @Test fun monitorOfferPreservesCursorAndSurvivesToxicAndFloodInput() {
        Monitor.clear()
        val buf = ByteBuffer.allocate(8192).order(ByteOrder.LITTLE_ENDIAN)
        repeat(4096) { i -> buf.putShort((sin(i * 2 * PI * 880 / 48000) * 12000).toInt().toShort()) }
        buf.position(128)
        buf.limit(4096)

        // Invalid parameters must be safely ignored and never mutate caller position/limit.
        Monitor.offer(buf, 128, 4096, 1000_000L, 0, 2, C.ENCODING_PCM_16BIT)
        Monitor.offer(buf, 128, 4096, 1000_000L, 48000, 0, C.ENCODING_PCM_16BIT)
        Monitor.offer(buf, 4096, 128, 1000_000L, 48000, 2, C.ENCODING_PCM_16BIT)
        assertEquals(128, buf.position())
        assertEquals(4096, buf.limit())

        // Feed toxic Float32 buffer containing NaN/Infinity; verify worker produces finite Spectrum and stays alive.
        val toxic = ByteBuffer.allocate(2048 * 4).order(ByteOrder.LITTLE_ENDIAN)
        repeat(2048) { i ->
            toxic.putFloat(
                when (i % 5) {
                    0 -> Float.NaN
                    1 -> Float.POSITIVE_INFINITY
                    2 -> Float.NEGATIVE_INFINITY
                    else -> (0.4 * sin(i * 2 * PI * 880 / 48000)).toFloat()
                }
            )
        }
        toxic.position(0)
        toxic.limit(toxic.capacity())
        Monitor.offer(toxic, 0, toxic.capacity(), 5000_000L, 48000, 1, C.ENCODING_PCM_FLOAT)
        assertEquals(0, toxic.position())
        assertEquals(toxic.capacity(), toxic.limit())
        var s: Spectrum? = null
        for (i in 0..100) {
            s = Monitor.at(5022)
            if (s != null) break
            Thread.sleep(5)
        }
        assertNotNull(s)
        assertTrue(s!!.rms.isFinite() && s.bass.isFinite() && s.mid.isFinite() && s.high.isFinite() && s.hit.isFinite())
        assertTrue(s.bins.all { it.isFinite() })

        // Flood more than 32 slots concurrently with clears to verify no slot leak or deadlock.
        val chunk = ByteBuffer.allocate(8192).order(ByteOrder.LITTLE_ENDIAN)
        repeat(4096) { i -> chunk.putShort((sin(i * 2 * PI * 880 / 48000) * 14000).toInt().toShort()) }
        repeat(64) { step ->
            Monitor.offer(chunk, 0, 8192, (10_000L + step * 50L) * 1000L, 48000, 1, C.ENCODING_PCM_16BIT)
            if (step % 16 == 0) Monitor.at(10_020L + step * 50L)
        }
        assertEquals(8192, chunk.position())
        assertEquals(8192, chunk.limit())

        // After flood + clear, normal analysis must still succeed promptly.
        Monitor.clear()
        val start = 30_000L
        Monitor.offer(chunk, 0, 8192, start * 1000L, 48000, 1, C.ENCODING_PCM_16BIT)
        var recovered: Spectrum? = null
        for (i in 0..120) {
            recovered = Monitor.at(start + 40)
            if (recovered != null) break
            Thread.sleep(5)
        }
        assertNotNull("Monitor worker failed to recover after flood", recovered)
        assertTrue(recovered!!.mid > 0.5f)
        Monitor.clear()
    }

    @Test fun alacConfigParsesStandardAndWrappedCookies() {
        val raw24 = byteArrayOf(
            0x00, 0x00, 0x10, 0x00, // frameLength = 4096
            0x00,                   // compatibleVersion = 0
            0x10,                   // bitDepth = 16
            0x28, 0x0a, 0x0e,       // pb=40, mb=10, kb=14
            0x02,                   // channels = 2
            0x00, 0xff.toByte(),    // maxRun = 255
            0x00, 0x00, 0x38, 0xef.toByte(),
            0x00, 0x0d, 0xfa.toByte(), 0x99.toByte(),
            0x00, 0x00, 0xac.toByte(), 0x44 // sampleRate = 44100
        )
        val c1 = AlacConfig.parse(raw24)
        assertNotNull(c1)
        assertEquals(4096, c1!!.frameLength)
        assertEquals(16, c1.bitDepth)
        assertEquals(2, c1.numChannels)
        assertEquals(44100, c1.sampleRate)
        assertEquals(C.ENCODING_PCM_16BIT, c1.pcmEncoding)

        val wrapped28 = ByteArray(4) + raw24
        assertEquals(c1, AlacConfig.parse(wrapped28))

        val box36 = byteArrayOf(0, 0, 0, 36, 'a'.code.toByte(), 'l'.code.toByte(), 'a'.code.toByte(), 'c'.code.toByte(), 0, 0, 0, 0) + raw24
        assertEquals(c1, AlacConfig.parse(box36))

        assertNull(AlacConfig.parse(ByteArray(12)))
    }

    @Test fun alacDecodesUncompressedStereo16BitFrame() {
        val cfg = AlacConfig(4, 0, 16, 40, 10, 14, 2, 255, 1024, 0, 44100)
        val core = AlacCore(cfg)
        // Build CPE (tag=1), elem=0(4b), unused=0(12b), hasSize=1(1b), bytesShifted=0(2b), escape=1(1b),
        // numSamples=2(32b), samples: L0=0x1234, R0=-0x0123 (0xFEDD), L1=-1 (0xFFFF), R1=0x7FFF, ID_END=7(3b)
        val bits = StringBuilder()
        fun put(v: Int, n: Int) {
            for (i in n - 1 downTo 0) bits.append(((v ushr i) and 1))
        }
        put(1, 3)      // ID_CPE
        put(0, 4)      // tag
        put(0, 12)     // unused
        put(1, 1)      // hasSize
        put(0, 2)      // bytesShifted
        put(1, 1)      // escapeFlag = uncompressed
        put(2, 32)     // numSamples = 2
        put(0x1234, 16)
        put(0xFEDD, 16)
        put(0xFFFF, 16)
        put(0x7FFF, 16)
        put(7, 3)      // ID_END
        while (bits.length % 8 != 0) bits.append('0')
        val packet = ByteArray(bits.length / 8) { idx ->
            bits.substring(idx * 8, idx * 8 + 8).toInt(2).toByte()
        }
        val out = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN)
        val decoded = core.decodeFrame(packet, 0, packet.size, out)
        assertEquals(2, decoded)
        out.flip()
        assertEquals(0x1234.toShort(), out.short)
        assertEquals((-0x0123).toShort(), out.short)
        assertEquals((-1).toShort(), out.short)
        assertEquals(0x7FFF.toShort(), out.short)
    }

    @Test fun embeddedReadsMp4MvhdDurationAndAlacRateBits() {
        fun box(type: String, body: ByteArray): ByteArray {
            val buf = ByteBuffer.allocate(8 + body.size)
            buf.putInt(8 + body.size)
            buf.put(type.toByteArray(Charsets.ISO_8859_1))
            buf.put(body)
            return buf.array()
        }
        val ftyp = box("ftyp", "M4A \u0000\u0000\u0000\u0000M4A isom".toByteArray(Charsets.ISO_8859_1))
        val mvhdBody = ByteBuffer.allocate(100).apply {
            put(0) // version 0
            put(byteArrayOf(0, 0, 0)) // flags
            putInt(0); putInt(0) // creation/mod
            putInt(44100) // timescale
            putInt(14_952_252) // duration -> 339053 ms
        }.array()
        val alacCookie = byteArrayOf(
            0, 0, 0, 0, // version/flags inside inner alac
            0x00, 0x00, 0x10, 0x00,
            0x00, 0x18, // 24-bit
            0x28, 0x0a, 0x0e,
            0x02, 0x00, 0xff.toByte(),
            0, 0, 0, 0, 0, 0, 0, 0,
            0x00, 0x01, 0x77, 0x00 // 96000 Hz
        )
        val innerAlac = box("alac", alacCookie)
        val outerAlac = box("alac", ByteArray(28) + innerAlac)
        val stsd = box("stsd", ByteArray(8) + outerAlac)
        val moov = box("moov", box("mvhd", mvhdBody) + box("trak", box("mdia", box("minf", box("stbl", stsd)))))
        val embedded = Embedded().read((ftyp + moov).inputStream())
        assertEquals(339053L, embedded.duration)
        assertEquals(96000, embedded.rate)
        assertEquals(24, embedded.bits)
    }

    @Test fun officialItunesCoverOutranksLrcApiAndCompilations() {
        val compilation = Match(
            "晴天", "周杰倫", "抖音热歌精选合集", "2022", 269000, "",
            "https://is1-ssl.mzstatic.com/image/thumb/a/1000x1000bb.jpg", source = "Apple Music"
        )
        val official = Match(
            "晴天", "周杰倫", "葉惠美", "2003", 269000, "",
            "https://is1-ssl.mzstatic.com/image/thumb/b/1000x1000bb.jpg", source = "Apple Music"
        )
        val lrcMatch = Match(
            "晴天", "周杰伦", "网络合集", "2020", 269000, "",
            "https://p1.music.126.net/unofficial.jpg", source = "LrcAPI"
        )
        assertFalse(isOfficialRelease(compilation))
        assertTrue(isOfficialRelease(official))
        assertEquals(listOf(official.image), official.artLinks())
        assertEquals(listOf("JP", "US"), itunesCountries("鏡面の波", "YURiKA"))
        assertEquals(listOf("CN", "TW", "US", "JP"), itunesCountries("晴天", "周杰伦"))
        assertEquals(listOf("US", "JP"), itunesCountries("Weight of the World", "YoRHa"))

        val ranked = rankRecordings(listOf(lrcMatch, compilation, official), "晴天", "周杰伦", 269000)
        assertEquals("葉惠美", ranked.first().album)
        assertEquals("Apple Music", ranked.first().source)
    }

    @Test fun autoLyricsAcceptsSyncedLongOutroAndRejectsOverflow() {
        val good = Hit("鏡面の波", "YURiKA", "", 0L, "[00:10.00]a\n[01:00.00]b\n[02:00.00]c\n[02:40.00]d", true, "LrcAPI", lastCue = 160_000L, cues = 4)
        assertTrue(good.autoUsable("鏡面の波", "YURiKA", 268_000L))
        val overflow = good.copy(lastCue = 310_000L)
        assertFalse(overflow.autoUsable("鏡面の波", "YURiKA", 268_000L))
        val wrongVersion = good.copy(song = "鏡面の波 (Instrumental)")
        assertFalse(wrongVersion.autoUsable("鏡面の波", "YURiKA", 268_000L))
    }

    @Test fun restoredFromLocalClearsScrapedFieldsAndKeepsUserHistory() {
        val scraped = Track(
            id = "track-1",
            location = "content://media/external/audio/media/7",
            file = "YURiKA - 鏡面の波.flac",
            title = "错误刮削标题",
            artist = "错误歌手",
            album = "野图合集",
            year = "2099",
            author = "错作者",
            number = "99",
            duration = 268000L,
            size = 33248120L,
            favorite = true,
            played = 123456L,
            count = 12,
            lyrics = "[00:01.00]错歌词",
            offset = 1500,
            cover = "/tmp/bad_cover_",
            locked = true
        )
        val local = Found(
            cover = "/tmp/embedded_cover_",
            lyrics = "",
            rate = "44100",
            bits = "16",
            tags = emptyMap(),
            duration = 268000L
        )
        val restored = scraped.restoredFromLocal(local, metaTitle = "鏡面の波", metaArtist = "YURiKA")
        assertEquals("鏡面の波", restored.title)
        assertEquals("YURiKA", restored.artist)
        assertEquals("", restored.album)
        assertEquals("", restored.year)
        assertEquals("/tmp/embedded_cover_", restored.cover)
        assertEquals("", restored.lyrics)
        assertEquals(0, restored.offset)
        assertFalse(restored.locked)
        assertTrue(restored.favorite)
        assertEquals(12, restored.count)
        assertEquals(123456L, restored.played)
    }

    @Test fun pageMarksEncodeDecodePersistsLibraryAndSkipsEphemeral() {
        val marks = linkedMapOf(
            "list:全部\u0001/\u0001\u0001\u00010\u0001false\u00010" to PageMark(128, 42, "song-128#0"),
            "directories:" to PageMark(4, 10, "Music/CloudMusic"),
            "home" to PageMark(12, 8, "song-12#0"),
            "lyrics:tmp" to PageMark(9, 0, "9")
        )
        val encoded = encodePageMarks(marks)
        val decoded = decodePageMarks(encoded)
        assertEquals(3, decoded.size)
        assertEquals(PageMark(128, 42, "song-128#0"), decoded["list:全部\u0001/\u0001\u0001\u00010\u0001false\u00010"])
        assertEquals(PageMark(4, 10, "Music/CloudMusic"), decoded["directories:"])
        assertEquals(PageMark(12, 8, "song-12#0"), decoded["home"])
        assertNull(decoded["lyrics:tmp"])
    }

    @Test fun mp3TagRewriteIsBitExactOnAudioPayloadAndReadable() {
        val fakeAudio = ByteArray(4096) { i -> ((i * 37 + 11) and 0xFF).toByte() }
        // Make sure audio begins with an MP3 sync word (0xFF 0xFB)
        fakeAudio[0] = 0xFF.toByte()
        fakeAudio[1] = 0xFB.toByte()
        val fakeJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 4, 0xFF.toByte(), 0xD9.toByte())
        val tmp = java.io.File.createTempFile("mp3tag-", ".mp3")
        try {
            val updates = mapOf(
                "TITLE" to "涅槃 (Phoenix)",
                "ARTIST" to "英雄联盟",
                "ALBUM" to "S9 主题曲",
                "DATE" to "2019",
                "LYRICS" to "[00:01.00]What are you willing to lose"
            )
            Mp3Tag.copyChecked(fakeAudio.inputStream(), tmp, updates, fakeJpeg)
            val embedded = Embedded().read(tmp.inputStream())
            assertEquals("[00:01.00]What are you willing to lose", embedded.lyrics)
            assertArrayEquals(fakeJpeg, embedded.art)
            assertEquals("[00:01.00]What are you willing to lose", tmp.inputStream().use { id3Lyrics(it) })
            // Re-write a second time to verify old ID3 header stripping preserves exact audio bytes
            val tmp2 = java.io.File.createTempFile("mp3tag2-", ".mp3")
            try {
                Mp3Tag.copyChecked(tmp.inputStream(), tmp2, updates + ("TITLE" to "RISE"), fakeJpeg)
                val all = tmp2.readBytes()
                val tail = all.copyOfRange(all.size - fakeAudio.size, all.size)
                assertArrayEquals(fakeAudio, tail)
            } finally { tmp2.delete() }
        } finally { tmp.delete() }
    }

    @Test fun monitorLiveFallbackHandlesPtsOffsetAndStopsAfterClear() {
        Monitor.clear()
        val buf = ByteBuffer.allocate(8192).order(ByteOrder.LITTLE_ENDIAN)
        repeat(4096) { i -> buf.putShort((sin(i * 2 * PI * 880 / 48000) * 14000).toInt().toShort()) }
        Monitor.offer(buf, 0, 8192, 5000_000L, 48000, 1, C.ENCODING_PCM_16BIT)
        var exact: Spectrum? = null
        for (i in 0..100) {
            exact = Monitor.at(5040L)
            if (exact != null) break
            Thread.sleep(5)
        }
        assertNotNull(exact)
        // Even if playback position is offset by 500 ms from container PTS, live() still supplies active spectrum.
        assertNull(Monitor.at(5540L))
        val live = Monitor.live(5540L)
        assertNotNull(live)
        assertTrue(live!!.mid > 0.5f)
        Monitor.clear()
        assertNull(Monitor.live(5540L))
    }
}
