package sondy.fasite.bluebridge.coreengine

import de.sciss.jump3r.Main
import java.io.File
import java.io.IOException

/**
 * Pure-Java LAME MP3 encoder backed by `de.sciss:jump3r:1.0.5` (LGPL-2.1).
 *
 * - Zero JNI / native ABI dependencies (works identically on arm64-v8a, armeabi-v7a, x86_64, JVM).
 * - Does not require `javax.sound.sampled` on Android.
 * - Produces standard 44.1 kHz mono 128 kbps MPEG-1 Layer III `.mp3` in a single pass from
 *   the loudness-normalized intermediate WAV, then removes the temp WAV immediately.
 */
class Jump3rMp3Encoder : StreamingMp3Encoder {

    override fun encodePcmFileToMp3(
        rawPcm16LeFile: File,
        sampleCount: Long,
        gainLinear: Float,
        outputMp3File: File,
        sampleRate: Int,
        bitrateKbps: Int,
    ) {
        val parent = outputMp3File.parentFile ?: rawPcm16LeFile.parentFile
        parent?.mkdirs()
        val tmpWav = File(parent, ".jump3r-${System.nanoTime()}.wav")
        try {
            AudioAssembler.writeNormalizedWav(
                rawPcm16LeFile = rawPcm16LeFile,
                sampleCount = sampleCount,
                gainLinear = gainLinear,
                outputWavFile = tmpWav,
            )
            val args = arrayOf(
                "--silent",
                "-b", bitrateKbps.toString(),
                "-m", "m",
                tmpWav.absolutePath,
                outputMp3File.absolutePath,
            )
            val exitCode = Main().run(args)
            if (exitCode != 0 || !outputMp3File.isFile || outputMp3File.length() < 64L) {
                throw IOException("MP3 encoding failed (exit=$exitCode, bytes=${outputMp3File.length()})")
            }
        } finally {
            tmpWav.delete()
        }
    }
}
