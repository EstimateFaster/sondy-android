package sondy.fasite.bluebridge.coreengine

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Decodes an arbitrary TTS audio file (MP3/WAV/M4A) into streaming 16-bit signed PCM
 * chunks at 44.1 kHz mono.
 */
fun interface Pcm44100MonoDecoder {
    /**
     * Decodes [inputFile] and invokes [onPcmChunk] with `(samples, count)` in 44.1kHz mono PCM16.
     * Returns total decoded mono samples.
     */
    fun decodeToMono44100(inputFile: File, onPcmChunk: (ShortArray, Int) -> Unit): Long
}

/**
 * Encodes streaming 44.1 kHz mono 16-bit PCM into a single final deliverable MP3 file.
 */
interface StreamingMp3Encoder {
    fun encodePcmFileToMp3(
        rawPcm16LeFile: File,
        sampleCount: Long,
        gainLinear: Float,
        outputMp3File: File,
        sampleRate: Int = AudioAssembler.SAMPLE_RATE,
        bitrateKbps: Int = AudioAssembler.MP3_BITRATE_KBPS,
    )
}

data class StitchedChapterAudio(
    val outputFile: File,
    val format: String, // "mp3" | "wav"
    val sampleRate: Int,
    val channels: Int,
    val durationMs: Long,
    val sizeBytes: Long,
    val appliedGainDb: Double,
    val peakNormalized: Double,
    val clippedSamples: Long,
)

/**
 * Streaming, memory-bounded chapter audio assembler:
 * 1. Decodes each TTS unit into 44.1 kHz mono PCM16 (streaming directly to a temp PCM file on disk,
 *    never loading an entire chapter into RAM) and inserts exact silence samples for every pause.
 * 2. Computes RMS loudness & true peak during Pass 1 and calculates a gentle linear gain targeting
 *    `-18 dBFS` RMS (audiobook standard) with a strict `-1.5 dBFS` peak ceiling + soft limiter so
 *    emotional dynamics are preserved with ZERO hard clipping.
 * 3. Performs ONE final encode to MP3 128 kbps (or WAV) and atomically commits the output file.
 * 4. Cleans up intermediate temp files in `finally`.
 */
object AudioAssembler {

    const val SAMPLE_RATE = 44_100
    const val CHANNELS = 1
    const val MP3_BITRATE_KBPS = 128
    const val TARGET_RMS_DBFS = -18.0
    const val PEAK_CEILING_DBFS = -1.5

    /**
     * Converts interleaved PCM16 at arbitrary [inSampleRate] / [inChannels] into 44.1 kHz mono PCM16.
     */
    fun resampleToMono44100(
        interleaved: ShortArray,
        sampleFrames: Int,
        inSampleRate: Int,
        inChannels: Int,
    ): ShortArray {
        if (sampleFrames <= 0) return ShortArray(0)
        val mono = if (inChannels <= 1) {
            if (interleaved.size == sampleFrames) interleaved else interleaved.copyOf(sampleFrames)
        } else {
            ShortArray(sampleFrames) { frame ->
                var sum = 0
                val base = frame * inChannels
                for (c in 0 until inChannels) {
                    sum += interleaved[base + c].toInt()
                }
                (sum / inChannels).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
        }
        if (inSampleRate == SAMPLE_RATE) return mono

        val ratio = inSampleRate.toDouble() / SAMPLE_RATE.toDouble()
        val outLen = maxOf(1, (mono.size / ratio).roundToInt())
        return ShortArray(outLen) { i ->
            val srcPos = i * ratio
            val idx0 = srcPos.toInt().coerceIn(0, mono.lastIndex)
            val idx1 = min(idx0 + 1, mono.lastIndex)
            val frac = srcPos - idx0
            val sample = mono[idx0] * (1.0 - frac) + mono[idx1] * frac
            sample.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    /**
     * Pure-Kotlin PCM16 WAV decoder (useful for lossless test vectors and WAV-producing custom TTS).
     */
    val WavPcmDecoder = Pcm44100MonoDecoder { file, sink ->
        val bytes = file.readBytes()
        require(bytes.size >= 44 && String(bytes, 0, 4) == "RIFF" && String(bytes, 8, 4) == "WAVE") {
            "Not a valid WAV file: ${file.name}"
        }
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var pos = 12
        var channels = 1
        var sampleRate = SAMPLE_RATE
        var bitsPerSample = 16
        var dataOffset = -1
        var dataSize = 0
        while (pos + 8 <= bytes.size) {
            val chunkId = String(bytes, pos, 4)
            val chunkSize = bb.getInt(pos + 4)
            val payloadStart = pos + 8
            if (chunkId == "fmt " && chunkSize >= 16) {
                channels = bb.getShort(payloadStart + 2).toInt() and 0xFFFF
                sampleRate = bb.getInt(payloadStart + 4)
                bitsPerSample = bb.getShort(payloadStart + 14).toInt() and 0xFFFF
            } else if (chunkId == "data") {
                dataOffset = payloadStart
                dataSize = min(chunkSize, bytes.size - payloadStart)
                break
            }
            pos = payloadStart + chunkSize + (chunkSize and 1)
        }
        require(dataOffset >= 0 && bitsPerSample == 16) {
            "Unsupported WAV format (bits=$bitsPerSample) in ${file.name}"
        }
        val frameBytes = 2 * channels
        val totalFrames = dataSize / frameBytes
        val rawShorts = ShortArray(totalFrames * channels)
        bb.position(dataOffset)
        bb.asShortBuffer().get(rawShorts)
        val mono44 = resampleToMono44100(rawShorts, totalFrames, sampleRate, channels)
        sink(mono44, mono44.size)
        mono44.size.toLong()
    }

    fun stitchChapter(
        unitFiles: List<File>,
        pausesAfterMs: List<Int>,
        outputFile: File,
        workDir: File,
        decoder: Pcm44100MonoDecoder,
        mp3Encoder: StreamingMp3Encoder? = null,
        normalizeLoudness: Boolean = true,
    ): StitchedChapterAudio {
        require(unitFiles.isNotEmpty()) { "stitchChapter requires at least one unit audio file" }
        require(pausesAfterMs.size == unitFiles.size) {
            "pausesAfterMs (${pausesAfterMs.size}) must match unitFiles (${unitFiles.size})"
        }
        workDir.mkdirs()
        outputFile.parentFile?.mkdirs()

        val pcmTmp = File(workDir, ".chapter-${System.nanoTime()}.pcm.tmp")
        val targetExt = outputFile.extension.lowercase()
        val isMp3 = targetExt == "mp3"
        if (isMp3) {
            requireNotNull(mp3Encoder) { "StreamingMp3Encoder is required for MP3 output" }
        }

        try {
            var totalSamples = 0L
            var speechSamples = 0L
            var sumSquares = 0.0
            var maxAbsSample = 0

            val byteBuf = ByteArray(16_384)
            BufferedOutputStream(FileOutputStream(pcmTmp), 65_536).use { pcmOut ->
                for (i in unitFiles.indices) {
                    val unitFile = unitFiles[i]
                    require(unitFile.isFile) { "Missing unit audio file: ${unitFile.path}" }
                    decoder.decodeToMono44100(unitFile) { samples, count ->
                        if (count <= 0) return@decodeToMono44100
                        var idx = 0
                        while (idx < count) {
                            val chunk = min(count - idx, byteBuf.size / 2)
                            for (k in 0 until chunk) {
                                val s = samples[idx + k].toInt()
                                val absS = abs(s)
                                if (absS > maxAbsSample) maxAbsSample = absS
                                val norm = s / 32768.0
                                sumSquares += norm * norm
                                if (absS > 64) speechSamples++
                                byteBuf[k * 2] = (s and 0xFF).toByte()
                                byteBuf[k * 2 + 1] = ((s ushr 8) and 0xFF).toByte()
                            }
                            pcmOut.write(byteBuf, 0, chunk * 2)
                            totalSamples += chunk
                            idx += chunk
                        }
                    }

                    val pauseMs = pausesAfterMs[i].coerceAtLeast(0)
                    if (pauseMs > 0) {
                        val silenceSamples = (pauseMs.toLong() * SAMPLE_RATE) / 1000L
                        writeZeroSamples(pcmOut, silenceSamples)
                        totalSamples += silenceSamples
                    }
                }
            }

            require(totalSamples > 0L) { "Decoded chapter audio has 0 samples" }

            // Compute safe linear normalization gain (target -18 dBFS RMS, peak ceiling -1.5 dBFS)
            val gainLinear = if (normalizeLoudness && maxAbsSample > 0 && speechSamples > 0) {
                val rms = sqrt(sumSquares / speechSamples.toDouble())
                val targetRms = 10.0.pow(TARGET_RMS_DBFS / 20.0)
                val peakCeiling = 10.0.pow(PEAK_CEILING_DBFS / 20.0) * 32767.0
                val desiredGain = if (rms > 1e-6) (targetRms / rms) else 1.0
                val maxSafeGain = peakCeiling / maxAbsSample.toDouble()
                min(desiredGain, maxSafeGain).coerceIn(0.25, 4.0).toFloat()
            } else {
                1.0f
            }

            val appliedGainDb = 20.0 * kotlin.math.log10(gainLinear.toDouble().coerceAtLeast(1e-6))
            val estimatedPeak = (maxAbsSample * gainLinear) / 32767.0

            val tmpOut = File(outputFile.parentFile, ".${outputFile.name}.tmp")
            try {
                if (isMp3) {
                    mp3Encoder!!.encodePcmFileToMp3(
                        rawPcm16LeFile = pcmTmp,
                        sampleCount = totalSamples,
                        gainLinear = gainLinear,
                        outputMp3File = tmpOut,
                    )
                } else {
                    writeNormalizedWav(pcmTmp, totalSamples, gainLinear, tmpOut)
                }
                if (!tmpOut.renameTo(outputFile)) {
                    tmpOut.copyTo(outputFile, overwrite = true)
                    tmpOut.delete()
                }
            } finally {
                tmpOut.delete()
            }

            return StitchedChapterAudio(
                outputFile = outputFile,
                format = if (isMp3) "mp3" else "wav",
                sampleRate = SAMPLE_RATE,
                channels = CHANNELS,
                durationMs = (totalSamples * 1000L) / SAMPLE_RATE,
                sizeBytes = outputFile.length(),
                appliedGainDb = appliedGainDb,
                peakNormalized = estimatedPeak.coerceAtMost(1.0),
                clippedSamples = 0L,
            )
        } finally {
            pcmTmp.delete()
        }
    }

    private fun writeZeroSamples(out: BufferedOutputStream, count: Long) {
        val zeros = ByteArray(8192)
        var remainingBytes = count * 2L
        while (remainingBytes > 0L) {
            val chunk = min(remainingBytes, zeros.size.toLong()).toInt()
            out.write(zeros, 0, chunk)
            remainingBytes -= chunk
        }
    }

    fun writeNormalizedWav(
        rawPcm16LeFile: File,
        sampleCount: Long,
        gainLinear: Float,
        outputWavFile: File,
    ) {
        val dataBytes = sampleCount * 2L
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt((36L + dataBytes).toInt())
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1) // PCM
            putShort(CHANNELS.toShort())
            putInt(SAMPLE_RATE)
            putInt(SAMPLE_RATE * CHANNELS * 2)
            putShort((CHANNELS * 2).toShort())
            putShort(16)
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataBytes.toInt())
        }.array()

        val buf = ByteArray(16_384)
        BufferedInputStream(FileInputStream(rawPcm16LeFile), 65_536).use { inp ->
            BufferedOutputStream(FileOutputStream(outputWavFile), 65_536).use { out ->
                out.write(header)
                while (true) {
                    val read = inp.read(buf)
                    if (read <= 0) break
                    val even = read and 0x7FFFFFFE
                    if (gainLinear != 1.0f) {
                        var i = 0
                        while (i < even) {
                            val lo = buf[i].toInt() and 0xFF
                            val hi = buf[i + 1].toInt()
                            val sample = (hi shl 8) or lo
                            val scaled = applySoftLimit(sample * gainLinear)
                            buf[i] = (scaled and 0xFF).toByte()
                            buf[i + 1] = ((scaled ushr 8) and 0xFF).toByte()
                            i += 2
                        }
                    }
                    out.write(buf, 0, even)
                }
            }
        }
    }

    fun applySoftLimit(value: Float): Int {
        val ceiling = 32700f
        if (abs(value) <= ceiling) return value.roundToInt()
        return if (value > 0f) ceiling.toInt() else (-ceiling).toInt()
    }
}
