package sondy.fasite.bluebridge.engine

import sondy.fasite.bluebridge.data.storage.LocalStorageManager
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

/**
 * Debug-only original PCM WAV synthesizer.
 * Generates gentle, copyright-free harmonic chord test audio solely for verifying Media3 playback,
 * chapter skipping, sleep timer, speed control, and local WAV export in Debug builds.
 */
object DebugTestAudioGenerator {

    private const val SAMPLE_RATE = 22050
    private const val CHANNELS = 1
    private const val BITS_PER_SAMPLE = 16

    fun generateChapterTestWav(
        storage: LocalStorageManager,
        ownerId: String,
        bookId: String,
        chapterId: String,
        chapterIndex: Int,
        durationSeconds: Int = 8,
    ): Pair<File, Long> {
        val dir = File(storage.audioDir(ownerId), LocalStorageManager.sanitizeId(bookId)).apply { mkdirs() }
        val target = File(dir, "${LocalStorageManager.sanitizeId(chapterId)}_mock.wav")
        val totalSamples = SAMPLE_RATE * durationSeconds
        val dataSize = totalSamples * CHANNELS * (BITS_PER_SAMPLE / 8)

        // Warm pentatonic base frequencies rotating gently per chapter
        val roots = doubleArrayOf(261.63, 293.66, 329.63, 392.00, 440.00)
        val root = roots[(chapterIndex - 1).coerceAtLeast(0) % roots.size]
        val fifth = root * 1.5

        storage.atomicWrite(target) { out ->
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray(Charsets.US_ASCII))
                putInt(36 + dataSize)
                put("WAVE".toByteArray(Charsets.US_ASCII))
                put("fmt ".toByteArray(Charsets.US_ASCII))
                putInt(16)
                putShort(1) // PCM
                putShort(CHANNELS.toShort())
                putInt(SAMPLE_RATE)
                putInt(SAMPLE_RATE * CHANNELS * (BITS_PER_SAMPLE / 8))
                putShort((CHANNELS * (BITS_PER_SAMPLE / 8)).toShort())
                putShort(BITS_PER_SAMPLE.toShort())
                put("data".toByteArray(Charsets.US_ASCII))
                putInt(dataSize)
            }
            out.write(header.array())

            val pcm = ByteBuffer.allocate(4096).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until totalSamples) {
                val t = i.toDouble() / SAMPLE_RATE
                val fadeIn = (t / 0.25).coerceIn(0.0, 1.0)
                val fadeOut = ((durationSeconds - t) / 0.35).coerceIn(0.0, 1.0)
                val pulse = 0.65 + 0.35 * sin(2.0 * PI * 0.5 * t)
                val sample = (
                    0.55 * sin(2.0 * PI * root * t) +
                        0.28 * sin(2.0 * PI * fifth * t) +
                        0.12 * sin(2.0 * PI * root * 2.0 * t)
                    ) * 0.18 * fadeIn * fadeOut * pulse
                val shortVal = (sample * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                pcm.putShort(shortVal)
                if (!pcm.hasRemaining()) {
                    out.write(pcm.array())
                    pcm.clear()
                }
            }
            if (pcm.position() > 0) {
                out.write(pcm.array(), 0, pcm.position())
            }
        }
        return target to (durationSeconds * 1000L)
    }
}
