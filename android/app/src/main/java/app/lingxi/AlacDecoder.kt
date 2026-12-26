package app.lingxi

import android.os.Handler
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.decoder.CryptoConfig
import androidx.media3.decoder.DecoderException
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.decoder.SimpleDecoder
import androidx.media3.decoder.SimpleDecoderOutputBuffer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DecoderAudioRenderer
import java.nio.ByteBuffer
import java.nio.ByteOrder

@androidx.annotation.OptIn(UnstableApi::class)
internal data class AlacConfig(
    val frameLength: Int,
    val compatibleVersion: Int,
    val bitDepth: Int,
    val pb: Int,
    val mb: Int,
    val kb: Int,
    val numChannels: Int,
    val maxRun: Int,
    val maxFrameBytes: Int,
    val avgBitRate: Int,
    val sampleRate: Int
) {
    val pcmEncoding: Int
        get() = when (bitDepth) {
            16 -> C.ENCODING_PCM_16BIT
            24 -> C.ENCODING_PCM_24BIT
            32 -> C.ENCODING_PCM_32BIT
            else -> C.ENCODING_INVALID
        }

    val bytesPerSample: Int
        get() = when (bitDepth) {
            16 -> 2
            24 -> 3
            32 -> 4
            else -> 0
        }

    companion object {
        fun parse(raw: ByteArray): AlacConfig? {
            val off = when {
                raw.size >= 36 && raw[4] == 'a'.code.toByte() && raw[5] == 'l'.code.toByte() &&
                    raw[6] == 'a'.code.toByte() && raw[7] == 'c'.code.toByte() -> 12
                raw.size == 28 -> 4
                raw.size >= 24 -> 0
                else -> return null
            }
            fun u8(i: Int) = raw[off + i].toInt() and 0xFF
            fun u16(i: Int) = (u8(i) shl 8) or u8(i + 1)
            fun u32(i: Int) = (u8(i) shl 24) or (u8(i + 1) shl 16) or (u8(i + 2) shl 8) or u8(i + 3)

            val frameLength = u32(0)
            val compatibleVersion = u8(4)
            val bitDepth = u8(5)
            val pb = u8(6)
            val mb = u8(7)
            val kb = u8(8)
            val numChannels = u8(9)
            val maxRun = u16(10)
            val maxFrameBytes = u32(12)
            val avgBitRate = u32(16)
            val sampleRate = u32(20)

            if (compatibleVersion != 0) return null
            if (frameLength !in 1..65536) return null
            if (bitDepth !in intArrayOf(16, 24, 32)) return null
            if (numChannels !in 1..2) return null
            if (sampleRate !in 8000..384000) return null
            if (kb !in 1..31) return null
            return AlacConfig(
                frameLength, compatibleVersion, bitDepth, pb, mb, kb,
                numChannels, maxRun, maxFrameBytes, avgBitRate, sampleRate
            )
        }

        fun fromFormat(format: Format): AlacConfig? {
            if (format.sampleMimeType != MimeTypes.AUDIO_ALAC) return null
            for (csd in format.initializationData) {
                parse(csd)?.let { return it }
            }
            return null
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
internal class AlacDecodeException(message: String, cause: Throwable? = null) :
    DecoderException(message, cause)

private class AlacBitReader(
    private val data: ByteArray,
    private val startOffset: Int,
    length: Int
) {
    private val endBit = (startOffset + length) * 8
    var bitPos = startOffset * 8
        private set

    val bitsRemaining: Int
        get() = (endBit - bitPos).coerceAtLeast(0)

    fun readBit(): Int {
        if (bitPos >= endBit) return 0
        val byteIdx = bitPos ushr 3
        val bitIdx = 7 - (bitPos and 7)
        bitPos++
        return (data[byteIdx].toInt() ushr bitIdx) and 1
    }

    fun readBits(count: Int): Int {
        if (count <= 0) return 0
        var n = count
        var out = 0
        while (n > 0) {
            if (bitPos >= endBit) {
                out = out shl n
                bitPos += n
                return out
            }
            val byteIdx = bitPos ushr 3
            val bitOffset = bitPos and 7
            val avail = 8 - bitOffset
            val take = if (n < avail) n else avail
            val shift = avail - take
            val mask = (1 shl take) - 1
            out = (out shl take) or ((data[byteIdx].toInt() ushr shift) and mask)
            bitPos += take
            n -= take
        }
        return out
    }

    fun peekBits(count: Int): Int {
        val saved = bitPos
        val v = readBits(count)
        bitPos = saved
        return v
    }

    fun advance(count: Int) {
        bitPos += count
    }

    fun byteAlign() {
        val rem = bitPos and 7
        if (rem != 0) bitPos += 8 - rem
    }
}

// Pure-Kotlin Apple Lossless (ALAC) frame decoder following the Apple ALAC specification.
internal class AlacCore(val config: AlacConfig) {
    private val maxSamples = config.frameLength
    private val predU = IntArray(maxSamples)
    private val predV = IntArray(maxSamples)
    private val mixU = IntArray(maxSamples)
    private val mixV = IntArray(maxSamples)
    private val shiftU = IntArray(maxSamples)
    private val shiftV = IntArray(maxSamples)
    private val coefsU = ShortArray(32)
    private val coefsV = ShortArray(32)

    fun decodeFrame(packet: ByteArray, offset: Int, length: Int, out: ByteBuffer): Int {
        if (length <= 0) return 0
        val bits = AlacBitReader(packet, offset, length)
        val channels = config.numChannels
        var decodedSamples = 0
        var channelIndex = 0

        loop@ while (bits.bitsRemaining >= 3) {
            val tag = bits.readBits(3)
            when (tag) {
                ID_SCE, ID_LFE -> {
                    if (channelIndex >= channels) throw AlacDecodeException("Channel overflow in SCE")
                    val n = decodeSce(bits, out, channels, channelIndex)
                    if (decodedSamples == 0) decodedSamples = n
                    channelIndex += 1
                }
                ID_CPE -> {
                    if (channelIndex + 2 > channels) throw AlacDecodeException("Channel overflow in CPE")
                    val n = decodeCpe(bits, out)
                    if (decodedSamples == 0) decodedSamples = n
                    channelIndex += 2
                }
                ID_DSE -> {
                    bits.advance(4) // element_instance_tag
                    val alignFlag = bits.readBit()
                    var count = bits.readBits(8)
                    if (count == 255) count += bits.readBits(8)
                    if (alignFlag != 0) bits.byteAlign()
                    bits.advance(count * 8)
                }
                ID_FIL -> {
                    var count = bits.readBits(4)
                    if (count == 15) count += bits.readBits(8) - 1
                    bits.advance(count * 8)
                }
                ID_END -> break@loop
                else -> throw AlacDecodeException("Unsupported ALAC element tag: $tag")
            }
        }
        return decodedSamples
    }

    private fun decodeSce(bits: AlacBitReader, out: ByteBuffer, totalChannels: Int, chIndex: Int): Int {
        bits.advance(4) // element_instance_tag
        val unused = bits.readBits(12)
        if (unused != 0) throw AlacDecodeException("Invalid SCE header")
        val hasSize = bits.readBit()
        val bytesShifted = bits.readBits(2)
        val escapeFlag = bits.readBit()
        val numSamples = if (hasSize != 0) bits.readBits(32) else maxSamples
        if (numSamples !in 1..maxSamples) throw AlacDecodeException("Invalid SCE sample count: $numSamples")

        val shiftBits = bytesShifted * 8
        val bitDepth = config.bitDepth

        if (escapeFlag == 0) {
            val chanBits = (bitDepth - shiftBits).coerceIn(1, 32)
            bits.advance(16) // mixBits + mixRes (unused for mono)
            val modeU = bits.readBits(4)
            val denShiftU = bits.readBits(4)
            val pbFactorU = bits.readBits(3)
            val numU = bits.readBits(5)
            for (i in 0 until numU) coefsU[i] = bits.readBits(16).toShort()

            if (bytesShifted != 0) {
                for (i in 0 until numSamples) shiftU[i] = bits.readBits(shiftBits)
            }

            dynDecomp(bits, (pbFactorU * config.pb) shr 2, predU, numSamples, chanBits)
            if (modeU == 0) {
                unpcBlock(predU, mixU, numSamples, coefsU, numU, chanBits, denShiftU)
            } else {
                unpcBlock(predU, predU, numSamples, coefsU, 31, chanBits, 0)
                unpcBlock(predU, mixU, numSamples, coefsU, numU, chanBits, denShiftU)
            }

            val stride = totalChannels * config.bytesPerSample
            val chOff = chIndex * config.bytesPerSample
            val base = out.position()
            for (i in 0 until numSamples) {
                val sample = if (bytesShifted != 0) (mixU[i] shl shiftBits) or shiftU[i] else mixU[i]
                writeSampleAt(out, base + i * stride + chOff, sample, bitDepth)
            }
            if (chIndex == totalChannels - 1) out.position(base + numSamples * stride)
        } else {
            val stride = totalChannels * config.bytesPerSample
            val chOff = chIndex * config.bytesPerSample
            val base = out.position()
            for (i in 0 until numSamples) {
                val sample = readSignedSample(bits, bitDepth)
                writeSampleAt(out, base + i * stride + chOff, sample, bitDepth)
            }
            if (chIndex == totalChannels - 1) out.position(base + numSamples * stride)
        }
        return numSamples
    }

    private fun decodeCpe(bits: AlacBitReader, out: ByteBuffer): Int {
        bits.advance(4) // element_instance_tag
        val unused = bits.readBits(12)
        if (unused != 0) throw AlacDecodeException("Invalid CPE header")
        val hasSize = bits.readBit()
        val bytesShifted = bits.readBits(2)
        val escapeFlag = bits.readBit()
        val numSamples = if (hasSize != 0) bits.readBits(32) else maxSamples
        if (numSamples !in 1..maxSamples) throw AlacDecodeException("Invalid CPE sample count: $numSamples")

        val shiftBits = bytesShifted * 8
        val bitDepth = config.bitDepth

        if (escapeFlag == 0) {
            val chanBits = (bitDepth - shiftBits + 1).coerceIn(1, 32)
            val mixBits = bits.readBits(8)
            val mixRes = bits.readBits(8).toByte().toInt()

            val modeU = bits.readBits(4)
            val denShiftU = bits.readBits(4)
            val pbFactorU = bits.readBits(3)
            val numU = bits.readBits(5)
            for (i in 0 until numU) coefsU[i] = bits.readBits(16).toShort()

            val modeV = bits.readBits(4)
            val denShiftV = bits.readBits(4)
            val pbFactorV = bits.readBits(3)
            val numV = bits.readBits(5)
            for (i in 0 until numV) coefsV[i] = bits.readBits(16).toShort()

            if (bytesShifted != 0) {
                for (i in 0 until numSamples) {
                    shiftU[i] = bits.readBits(shiftBits)
                    shiftV[i] = bits.readBits(shiftBits)
                }
            }

            dynDecomp(bits, (pbFactorU * config.pb) shr 2, predU, numSamples, chanBits)
            if (modeU == 0) {
                unpcBlock(predU, mixU, numSamples, coefsU, numU, chanBits, denShiftU)
            } else {
                unpcBlock(predU, predU, numSamples, coefsU, 31, chanBits, 0)
                unpcBlock(predU, mixU, numSamples, coefsU, numU, chanBits, denShiftU)
            }

            dynDecomp(bits, (pbFactorV * config.pb) shr 2, predV, numSamples, chanBits)
            if (modeV == 0) {
                unpcBlock(predV, mixV, numSamples, coefsV, numV, chanBits, denShiftV)
            } else {
                unpcBlock(predV, predV, numSamples, coefsV, 31, chanBits, 0)
                unpcBlock(predV, mixV, numSamples, coefsV, numV, chanBits, denShiftV)
            }

            if (mixRes != 0) {
                for (i in 0 until numSamples) {
                    val u = mixU[i]
                    val v = mixV[i]
                    var r = u - ((v * mixRes) shr mixBits)
                    var l = r + v
                    if (bytesShifted != 0) {
                        l = (l shl shiftBits) or shiftU[i]
                        r = (r shl shiftBits) or shiftV[i]
                    }
                    writeSample(out, l, bitDepth)
                    writeSample(out, r, bitDepth)
                }
            } else {
                for (i in 0 until numSamples) {
                    var l = mixU[i]
                    var r = mixV[i]
                    if (bytesShifted != 0) {
                        l = (l shl shiftBits) or shiftU[i]
                        r = (r shl shiftBits) or shiftV[i]
                    }
                    writeSample(out, l, bitDepth)
                    writeSample(out, r, bitDepth)
                }
            }
        } else {
            for (i in 0 until numSamples) {
                writeSample(out, readSignedSample(bits, bitDepth), bitDepth)
                writeSample(out, readSignedSample(bits, bitDepth), bitDepth)
            }
        }
        return numSamples
    }

    private fun dynDecomp(
        bits: AlacBitReader,
        pbLocal: Int,
        out: IntArray,
        numSamples: Int,
        maxSize: Int
    ) {
        var mb = config.mb
        val kb = config.kb
        var zmode = 0
        var c = 0

        while (c < numSamples) {
            var m = mb ushr QBSHIFT
            var k = lg3a(m)
            if (k > kb) k = kb
            m = (1 shl k) - 1

            var n = dynGet(bits, m, k, maxSize) + zmode
            zmode = 0

            val del = if ((n and 1) != 0) -((n ushr 1) + 1) else (n ushr 1)
            out[c++] = del

            mb = if (n > N_MAX_MEAN_CLAMP || n < 0) {
                N_MEAN_CLAMP_VAL
            } else {
                pbLocal * n + mb - ((pbLocal * mb) ushr QBSHIFT)
            }

            if ((mb shl MMULSHIFT) < QB && c < numSamples) {
                zmode = 1
                var kz = Integer.numberOfLeadingZeros(mb) - BITOFF + ((mb + MOFF) ushr MDNSHIFT)
                if (kz < 1) kz = 1
                if (kz > 16) kz = 16
                val mz = (1 shl kz) - 1
                val run = dynGet(bits, mz, kz, 16)
                if (run > 0) {
                    val count = minOf(run, numSamples - c)
                    out.fill(0, c, c + count)
                    c += count
                }
                if (run >= 65535) zmode = 0
                mb = 0
            }
        }
    }

    private fun dynGet(bits: AlacBitReader, m: Int, k: Int, maxSize: Int): Int {
        var prefix = 0
        while (prefix < MAX_PREFIX && bits.readBit() == 1) {
            prefix++
        }
        if (prefix >= MAX_PREFIX) {
            return bits.readBits(maxSize)
        }
        if (k == 1) return prefix
        val extra = bits.peekBits(k)
        return if (extra > 1) {
            bits.advance(k)
            prefix * m + extra - 1
        } else {
            bits.advance(k - 1)
            prefix * m
        }
    }

    private fun unpcBlock(
        pc1: IntArray,
        out: IntArray,
        num: Int,
        coefs: ShortArray,
        numActive: Int,
        chanBits: Int,
        denShift: Int
    ) {
        if (numActive == 0) {
            if (pc1 !== out) pc1.copyInto(out, 0, 0, num)
            return
        }
        out[0] = pc1[0]
        if (numActive == 31) {
            var prev = out[0]
            for (i in 1 until num) {
                prev = signExtend(prev + pc1[i], chanBits)
                out[i] = prev
            }
            return
        }
        val warmup = minOf(numActive + 1, num)
        for (i in 1 until warmup) {
            out[i] = signExtend(out[i - 1] + pc1[i], chanBits)
        }
        val denHalf = if (denShift > 0) 1 shl (denShift - 1) else 0
        for (i in (numActive + 1) until num) {
            val top = out[i - numActive - 1]
            var sum1 = denHalf
            for (j in 0 until numActive) {
                sum1 -= coefs[j].toInt() * (top - out[i - 1 - j])
            }
            val del0 = pc1[i]
            out[i] = signExtend(top + del0 + (sum1 shr denShift), chanBits)

            var del = del0
            if (del > 0) {
                var j = numActive - 1
                while (j >= 0 && del > 0) {
                    val dd = top - out[i - 1 - j]
                    val sgn = signOfInt(dd)
                    coefs[j] = (coefs[j].toInt() - sgn).toShort()
                    del -= (numActive - j) * ((sgn * dd) shr denShift)
                    j--
                }
            } else if (del < 0) {
                var j = numActive - 1
                while (j >= 0 && del < 0) {
                    val dd = top - out[i - 1 - j]
                    val sgn = -signOfInt(dd)
                    coefs[j] = (coefs[j].toInt() - sgn).toShort()
                    del -= (numActive - j) * ((sgn * dd) shr denShift)
                    j--
                }
            }
        }
    }

    private fun readSignedSample(bits: AlacBitReader, bitDepth: Int): Int {
        val raw = if (bitDepth <= 16) bits.readBits(bitDepth)
        else (bits.readBits(16) shl (bitDepth - 16)) or bits.readBits(bitDepth - 16)
        return signExtend(raw, bitDepth)
    }

    private fun writeSample(out: ByteBuffer, sample: Int, bitDepth: Int) {
        when (bitDepth) {
            16 -> out.putShort(sample.toShort())
            24 -> {
                out.put((sample and 0xFF).toByte())
                out.put(((sample ushr 8) and 0xFF).toByte())
                out.put(((sample ushr 16) and 0xFF).toByte())
            }
            32 -> out.putInt(sample)
        }
    }

    private fun writeSampleAt(out: ByteBuffer, index: Int, sample: Int, bitDepth: Int) {
        when (bitDepth) {
            16 -> out.putShort(index, sample.toShort())
            24 -> {
                out.put(index, (sample and 0xFF).toByte())
                out.put(index + 1, ((sample ushr 8) and 0xFF).toByte())
                out.put(index + 2, ((sample ushr 16) and 0xFF).toByte())
            }
            32 -> out.putInt(index, sample)
        }
    }

    companion object {
        private const val ID_SCE = 0
        private const val ID_CPE = 1
        private const val ID_LFE = 3
        private const val ID_DSE = 4
        private const val ID_FIL = 6
        private const val ID_END = 7

        private const val QBSHIFT = 9
        private const val QB = 1 shl QBSHIFT
        private const val MMULSHIFT = 2
        private const val MDNSHIFT = QBSHIFT - MMULSHIFT - 1
        private const val MOFF = 1 shl (MDNSHIFT - 2)
        private const val BITOFF = 24
        private const val MAX_PREFIX = 9
        private const val N_MAX_MEAN_CLAMP = 0xFFFF
        private const val N_MEAN_CLAMP_VAL = 0xFFFF

        private fun lg3a(x: Int) = 31 - Integer.numberOfLeadingZeros(x + 3)

        private fun signExtend(v: Int, bits: Int): Int {
            val shift = 32 - bits
            return (v shl shift) shr shift
        }

        private fun signOfInt(v: Int) = when {
            v > 0 -> 1
            v < 0 -> -1
            else -> 0
        }
    }
}

@UnstableApi
internal class AlacSimpleDecoder(val config: AlacConfig) :
    SimpleDecoder<DecoderInputBuffer, SimpleDecoderOutputBuffer, AlacDecodeException>(
        Array(2) { DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_NORMAL) },
        Array(2) { SimpleDecoderOutputBuffer { /* replaced by createOutputBuffer */ } }
    ) {
    private val core = AlacCore(config)
    private var scratch = ByteArray(maxOf(4096, config.maxFrameBytes.coerceAtMost(262144)))

    init {
        setInitialInputBufferSize(maxOf(4096, config.maxFrameBytes.coerceAtMost(262144)))
    }

    override fun getName() = "LingxiAlacDecoder"

    override fun createInputBuffer() = DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_NORMAL)

    override fun createOutputBuffer() = SimpleDecoderOutputBuffer(::releaseOutputBuffer)

    override fun createUnexpectedDecodeException(error: Throwable) =
        AlacDecodeException("ALAC decode error", error)

    override fun decode(
        inputBuffer: DecoderInputBuffer,
        outputBuffer: SimpleDecoderOutputBuffer,
        reset: Boolean
    ): AlacDecodeException? {
        val data = inputBuffer.data
        if (data == null || !data.hasRemaining()) {
            outputBuffer.init(inputBuffer.timeUs, 0)
            return null
        }
        val len = data.remaining()
        val packet: ByteArray
        val offset: Int
        if (data.hasArray()) {
            packet = data.array()
            offset = data.arrayOffset() + data.position()
        } else {
            if (scratch.size < len) scratch = ByteArray(len)
            data.duplicate().get(scratch, 0, len)
            packet = scratch
            offset = 0
        }
        val maxBytes = config.frameLength * config.numChannels * config.bytesPerSample
        val out = outputBuffer.init(inputBuffer.timeUs, maxBytes).order(ByteOrder.LITTLE_ENDIAN)
        out.clear()
        val samples = try {
            core.decodeFrame(packet, offset, len, out)
        } catch (e: AlacDecodeException) {
            return e
        } catch (e: Throwable) {
            return AlacDecodeException("ALAC frame failure", e)
        }
        out.limit(samples * config.numChannels * config.bytesPerSample)
        out.position(0)
        return null
    }
}

@UnstableApi
internal class AlacAudioRenderer(
    eventHandler: Handler?,
    eventListener: AudioRendererEventListener?,
    audioSink: AudioSink
) : DecoderAudioRenderer<AlacSimpleDecoder>(eventHandler, eventListener, audioSink) {
    override fun getName() = "AlacAudioRenderer"

    override fun supportsFormatInternal(format: Format): Int {
        if (format.sampleMimeType != MimeTypes.AUDIO_ALAC) return C.FORMAT_UNSUPPORTED_TYPE
        if (format.cryptoType != C.CRYPTO_TYPE_NONE) return C.FORMAT_UNSUPPORTED_DRM
        val cfg = AlacConfig.fromFormat(format) ?: return C.FORMAT_UNSUPPORTED_SUBTYPE
        val pcm = Util.getPcmFormat(cfg.pcmEncoding, cfg.numChannels, cfg.sampleRate)
        return if (sinkSupportsFormat(pcm)) C.FORMAT_HANDLED else C.FORMAT_UNSUPPORTED_SUBTYPE
    }

    override fun createDecoder(format: Format, cryptoConfig: CryptoConfig?): AlacSimpleDecoder {
        val cfg = AlacConfig.fromFormat(format)
            ?: throw AlacDecodeException("Missing or unsupported ALAC specific config")
        return AlacSimpleDecoder(cfg)
    }

    override fun getOutputFormat(decoder: AlacSimpleDecoder): Format =
        Util.getPcmFormat(
            decoder.config.pcmEncoding,
            decoder.config.numChannels,
            decoder.config.sampleRate
        )
}
