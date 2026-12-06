package sondy.fasite.bluebridge.engine

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import sondy.fasite.bluebridge.coreengine.AudioAssembler
import sondy.fasite.bluebridge.coreengine.AudioFileVerifier
import sondy.fasite.bluebridge.coreengine.Jump3rMp3Encoder
import sondy.fasite.bluebridge.coreengine.M4bChapterEntry
import sondy.fasite.bluebridge.coreengine.M4bChapterMuxer
import sondy.fasite.bluebridge.coreengine.Pcm44100MonoDecoder
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteOrder

/**
 * Android 12+ native MediaExtractor + MediaCodec decoder converting any TTS audio
 * (Fish Audio MP3, WAV, M4A) into streaming 44.1 kHz mono 16-bit PCM.
 */
object AndroidMediaCodecDecoder : Pcm44100MonoDecoder, AudioFileVerifier {

    override fun isValidAudioFile(file: File): Boolean {
        if (!file.isFile || file.length() < 64L) return false
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.absolutePath)
            var foundAudio = false
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    val sampleRate = runCatching { fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) }.getOrDefault(0)
                    val durationUs = runCatching { fmt.getLong(MediaFormat.KEY_DURATION) }.getOrDefault(0L)
                    if (sampleRate > 0 && durationUs >= 0L) {
                        foundAudio = true
                        break
                    }
                }
            }
            foundAudio
        } catch (_: Throwable) {
            false
        } finally {
            runCatching { extractor.release() }
        }
    }

    override fun decodeToMono44100(inputFile: File, onPcmChunk: (ShortArray, Int) -> Unit): Long {
        if (inputFile.extension.equals("wav", ignoreCase = true)) {
            return AudioAssembler.WavPcmDecoder.decodeToMono44100(inputFile, onPcmChunk)
        }
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        var totalMonoSamples = 0L
        try {
            extractor.setDataSource(inputFile.absolutePath)
            var trackIndex = -1
            var trackFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    trackIndex = i
                    trackFormat = fmt
                    break
                }
            }
            if (trackIndex < 0 || trackFormat == null) {
                throw IOException("No audio track found in ${inputFile.name}")
            }
            extractor.selectTrack(trackIndex)
            val mime = trackFormat.getString(MediaFormat.KEY_MIME)!!
            var sampleRate = trackFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = trackFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(trackFormat, null, null, 0)
            codec.start()

            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false

            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)!!
                        val read = extractor.readSampleData(inBuf, 0)
                        if (read < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, read, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val newFmt = codec.outputFormat
                        if (newFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = newFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (newFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = newFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            val shortCount = bufferInfo.size / 2
                            val rawShorts = ShortArray(shortCount)
                            outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(rawShorts)
                            val frames = shortCount / channels.coerceAtLeast(1)
                            val mono44 = AudioAssembler.resampleToMono44100(rawShorts, frames, sampleRate, channels)
                            if (mono44.isNotEmpty()) {
                                onPcmChunk(mono44, mono44.size)
                                totalMonoSamples += mono44.size
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }
            return totalMonoSamples
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }
}

data class ExportChapterInput(
    val title: String,
    val audioFile: File,
)

enum class BookExportFormat(val extension: String, val mimeType: String, val displayLabel: String) {
    M4B("m4b", "audio/mp4", "M4B 有声书（含章节目录 · AAC 96k）"),
    MP3("mp3", "audio/mpeg", "MP3 音频（128k 兼容格式）"),
}

/**
 * Exports completed local chapters into either:
 * - **M4B** (44.1 kHz mono 96 kbps AAC-LC encoded natively via Android MediaCodec + MediaMuxer,
 *   then muxed with genuine Nero `chpl` chapter entries + Apple `ilst` book metadata via [M4bChapterMuxer]), or
 * - **MP3** (single-pass 44.1 kHz mono 128 kbps MPEG-1 Layer III via [AudioAssembler] + [Jump3rMp3Encoder]).
 */
object AndroidBookExporter {

    private const val AAC_BITRATE = 96_000

    suspend fun exportToStream(
        bookTitle: String,
        author: String,
        chapters: List<ExportChapterInput>,
        format: BookExportFormat,
        workDir: File,
        destination: OutputStream,
        onProgress: (Float) -> Unit = {},
    ): Int = withContext(Dispatchers.IO) {
        val valid = chapters.filter { it.audioFile.isFile && it.audioFile.length() > 64L }
        if (valid.isEmpty()) throw IOException("没有可导出的已完成章节音频")
        workDir.mkdirs()

        when (format) {
            BookExportFormat.MP3 -> exportMp3(valid, workDir, destination, onProgress)
            BookExportFormat.M4B -> exportM4b(bookTitle, author, valid, workDir, destination, onProgress)
        }
        valid.size
    }

    private fun exportMp3(
        chapters: List<ExportChapterInput>,
        workDir: File,
        destination: OutputStream,
        onProgress: (Float) -> Unit,
    ) {
        // Fast path: single already-encoded MP3 chapter copies cleanly without re-encoding
        if (chapters.size == 1 && chapters.first().audioFile.extension.equals("mp3", ignoreCase = true)) {
            FileInputStream(chapters.first().audioFile).use { it.copyTo(destination) }
            destination.flush()
            onProgress(1f)
            return
        }
        val outMp3 = File(workDir, ".export-${System.nanoTime()}.mp3")
        try {
            AudioAssembler.stitchChapter(
                unitFiles = chapters.map { it.audioFile },
                pausesAfterMs = chapters.mapIndexed { idx, _ -> if (idx + 1 < chapters.size) 700 else 300 },
                outputFile = outMp3,
                workDir = workDir,
                decoder = AndroidMediaCodecDecoder,
                mp3Encoder = Jump3rMp3Encoder(),
                normalizeLoudness = false,
            )
            onProgress(0.9f)
            FileInputStream(outMp3).use { it.copyTo(destination) }
            destination.flush()
            onProgress(1f)
        } finally {
            outMp3.delete()
        }
    }

    private fun exportM4b(
        bookTitle: String,
        author: String,
        chapters: List<ExportChapterInput>,
        workDir: File,
        destination: OutputStream,
        onProgress: (Float) -> Unit,
    ) {
        val rawM4a = File(workDir, ".export-aac-${System.nanoTime()}.m4a")
        val finalM4b = File(workDir, ".export-chapters-${System.nanoTime()}.m4b")
        var codecRef: MediaCodec? = null
        var muxerRef: MediaMuxer? = null
        var muxerStarted = false
        try {
            val format = MediaFormat.createAudioFormat(
                MediaFormat.MIMETYPE_AUDIO_AAC,
                AudioAssembler.SAMPLE_RATE,
                AudioAssembler.CHANNELS,
            ).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, AAC_BITRATE)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 32 * 1024)
            }
            val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            codecRef = enc
            enc.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            enc.start()

            val mux = MediaMuxer(rawM4a.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxerRef = mux
            var trackIndex = -1
            val bufferInfo = MediaCodec.BufferInfo()
            var totalSamplesEncoded = 0L
            val chapterEntries = mutableListOf<M4bChapterEntry>()

            fun drainEncoder(endOfStream: Boolean) {
                while (true) {
                    val outIdx = enc.dequeueOutputBuffer(bufferInfo, if (endOfStream) 10_000L else 0L)
                    when {
                        outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream) break
                        }
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (muxerStarted) throw IllegalStateException("AAC format changed twice")
                            trackIndex = mux.addTrack(enc.outputFormat)
                            mux.start()
                            muxerStarted = true
                        }
                        outIdx >= 0 -> {
                            val outBuf = enc.getOutputBuffer(outIdx)
                            if (outBuf != null && bufferInfo.size > 0 && (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                                if (muxerStarted && trackIndex >= 0) {
                                    outBuf.position(bufferInfo.offset)
                                    outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                    mux.writeSampleData(trackIndex, outBuf, bufferInfo)
                                }
                            }
                            enc.releaseOutputBuffer(outIdx, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                        }
                    }
                }
            }

            fun feedPcmShorts(samples: ShortArray, count: Int) {
                var offset = 0
                while (offset < count) {
                    val inIdx = enc.dequeueInputBuffer(10_000L)
                    if (inIdx < 0) {
                        drainEncoder(false)
                        continue
                    }
                    val inBuf = enc.getInputBuffer(inIdx)!!
                    inBuf.clear()
                    val maxShorts = inBuf.capacity() / 2
                    val toWrite = minOf(count - offset, maxShorts)
                    inBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(samples, offset, toWrite)
                    val ptsUs = (totalSamplesEncoded * 1_000_000L) / AudioAssembler.SAMPLE_RATE
                    enc.queueInputBuffer(inIdx, 0, toWrite * 2, ptsUs, 0)
                    totalSamplesEncoded += toWrite
                    offset += toWrite
                    drainEncoder(false)
                }
            }

            chapters.forEachIndexed { idx, ch ->
                val startMs = (totalSamplesEncoded * 1000L) / AudioAssembler.SAMPLE_RATE
                AndroidMediaCodecDecoder.decodeToMono44100(ch.audioFile) { pcm, count ->
                    feedPcmShorts(pcm, count)
                }
                val endMs = (totalSamplesEncoded * 1000L) / AudioAssembler.SAMPLE_RATE
                chapterEntries += M4bChapterEntry(
                    title = ch.title.ifBlank { "第 ${idx + 1} 章" },
                    startMs = startMs,
                    endMs = maxOf(endMs, startMs + 100L),
                )
                onProgress(((idx + 1).toFloat() / chapters.size.toFloat()) * 0.85f)
            }

            // Signal EOS to AAC encoder
            var eosSent = false
            while (!eosSent) {
                val inIdx = enc.dequeueInputBuffer(10_000L)
                if (inIdx >= 0) {
                    val ptsUs = (totalSamplesEncoded * 1_000_000L) / AudioAssembler.SAMPLE_RATE
                    enc.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    eosSent = true
                } else {
                    drainEncoder(false)
                }
            }
            drainEncoder(true)

            runCatching { enc.stop() }
            runCatching { enc.release() }
            codecRef = null
            if (muxerStarted) {
                runCatching { mux.stop() }
            }
            runCatching { mux.release() }
            muxerRef = null

            // Inject real Nero chpl chapters + Apple ilst metadata + faststart
            M4bChapterMuxer.muxChapters(
                sourceM4aFile = rawM4a,
                outputM4bFile = finalM4b,
                chapters = chapterEntries,
                bookTitle = bookTitle,
                author = author.ifBlank { "Sondy" },
            )
            onProgress(0.95f)
            FileInputStream(finalM4b).use { it.copyTo(destination) }
            destination.flush()
            onProgress(1f)
        } finally {
            runCatching { codecRef?.stop() }
            runCatching { codecRef?.release() }
            if (muxerStarted) runCatching { muxerRef?.stop() }
            runCatching { muxerRef?.release() }
            rawM4a.delete()
            finalM4b.delete()
        }
    }
}
