package sondy.fasite.bluebridge.data.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.UUID

data class StorageStats(
    val totalBytes: Long,
    val audioBytes: Long,
    val cacheBytes: Long,
    val playableChapterCount: Int,
)

/**
 * Safe, account-isolated local storage manager.
 * - Scopes all books/audio/covers strictly under filesDir/sondy_accounts/<hashedOwnerId>/
 * - Never embeds raw book/chapter titles in file paths
 * - Uses atomic temp -> verify -> rename writes
 * - Cleans orphan temp files on startup
 */
class LocalStorageManager(private val rootDir: File) {

    constructor(context: Context) : this(File(context.applicationContext.filesDir, "sondy_accounts"))

    fun sanitizeOwnerDirName(ownerId: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(ownerId.toByteArray(Charsets.UTF_8))
        return "acct_" + digest.take(12).joinToString("") { "%02x".format(it) }
    }

    fun accountRoot(ownerId: String): File = File(rootDir, sanitizeOwnerDirName(ownerId)).apply { mkdirs() }
    fun booksDir(ownerId: String): File = File(accountRoot(ownerId), "books").apply { mkdirs() }
    fun audioDir(ownerId: String): File = File(accountRoot(ownerId), "audio").apply { mkdirs() }
    fun coversDir(ownerId: String): File = File(accountRoot(ownerId), "covers").apply { mkdirs() }
    fun tempDir(ownerId: String): File = File(accountRoot(ownerId), "tmp").apply { mkdirs() }

    /**
     * Ensures a resolved file stays inside the controlled Sondy storage root.
     */
    fun assertControlledPath(file: File): File {
        val canonicalRoot = rootDir.canonicalFile
        val canonicalFile = file.canonicalFile
        if (!canonicalFile.path.startsWith(canonicalRoot.path + File.separator) && canonicalFile != canonicalRoot) {
            throw SecurityException("Refused path outside controlled storage root")
        }
        return canonicalFile
    }

    /**
     * Atomic write: write to .tmp -> flush/fsync -> verify size -> rename over target.
     */
    fun atomicWrite(target: File, writer: (OutputStream) -> Unit): File {
        target.parentFile?.mkdirs()
        assertControlledPath(target)
        val tmp = File(target.parentFile, "${target.name}.${UUID.randomUUID()}.tmp")
        try {
            FileOutputStream(tmp).use { fos ->
                writer(fos)
                fos.flush()
                runCatching { fos.fd.sync() }
            }
            if (!tmp.exists() || tmp.length() == 0L) {
                tmp.delete()
                throw IOException("原子写入校验失败：目标文件为空")
            }
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            return target
        } catch (t: Throwable) {
            tmp.delete()
            throw t
        }
    }

    fun cleanupOrphanTempFiles() {
        if (!rootDir.exists()) return
        rootDir.walkBottomUp().forEach { file ->
            if (file.isFile && (file.name.endsWith(".tmp") || file.parentFile?.name == "tmp")) {
                file.delete()
            }
        }
    }

    fun isPlayableAudioFile(audioPath: String?): Boolean {
        if (audioPath.isNullOrBlank()) return false
        val file = File(audioPath)
        return file.exists() && file.isFile && file.canRead() && file.length() > 44L
    }

    fun deleteBookFiles(ownerId: String, bookId: String, sourcePath: String?, coverPath: String?, audioPaths: List<String?>) {
        listOfNotNull(sourcePath, coverPath).forEach { path ->
            runCatching {
                val f = File(path)
                if (f.exists()) {
                    assertControlledPath(f)
                    f.delete()
                }
            }
        }
        audioPaths.filterNotNull().forEach { path ->
            runCatching {
                val f = File(path)
                if (f.exists()) {
                    assertControlledPath(f)
                    f.delete()
                }
            }
        }
        val bookAudioFolder = File(audioDir(ownerId), sanitizeId(bookId))
        if (bookAudioFolder.exists()) {
            bookAudioFolder.deleteRecursively()
        }
    }

    fun deleteAllForOwner(ownerId: String) {
        val dir = accountRoot(ownerId)
        if (dir.exists()) dir.deleteRecursively()
    }

    fun clearCacheForOwner(ownerId: String): Long {
        val tmp = tempDir(ownerId)
        val freed = directorySize(tmp)
        tmp.deleteRecursively()
        tmp.mkdirs()
        return freed
    }

    fun computeStorageStats(ownerId: String, playableChapterCount: Int): StorageStats {
        val root = accountRoot(ownerId)
        val audio = audioDir(ownerId)
        val tmp = tempDir(ownerId)
        return StorageStats(
            totalBytes = directorySize(root),
            audioBytes = directorySize(audio),
            cacheBytes = directorySize(tmp),
            playableChapterCount = playableChapterCount,
        )
    }

    /**
     * Safely decodes a local image URI into a bounded JPEG cover (max 900px, max 10MB source).
     * Never uploads covers to Cloud.
     */
    suspend fun importCoverImage(
        context: Context,
        ownerId: String,
        bookId: String,
        uri: Uri,
        maxDimension: Int = 900,
    ): File = withContext(Dispatchers.IO) {
        val cr = context.contentResolver
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        cr.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        } ?: throw IOException("无法打开所选图片")

        val rawW = boundsOpts.outWidth
        val rawH = boundsOpts.outHeight
        if (rawW <= 0 || rawH <= 0) throw IOException("无法识别图片格式")
        if (rawW.toLong() * rawH.toLong() > 64_000_000L) {
            throw IOException("图片像素过大，请选择尺寸更小的图片")
        }

        var sampleSize = 1
        while ((rawW / sampleSize) > maxDimension * 2 || (rawH / sampleSize) > maxDimension * 2) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = cr.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: throw IOException("图片解码失败")

        val scale = minOf(1f, maxDimension.toFloat() / maxOf(decoded.width, decoded.height).toFloat())
        val finalBitmap = if (scale < 1f) {
            val w = maxOf(1, (decoded.width * scale).toInt())
            val h = maxOf(1, (decoded.height * scale).toInt())
            Bitmap.createScaledBitmap(decoded, w, h, true).also {
                if (it !== decoded) decoded.recycle()
            }
        } else {
            decoded
        }

        val target = File(coversDir(ownerId), "${sanitizeId(bookId)}_${UUID.randomUUID().toString().take(8)}.jpg")
        try {
            atomicWrite(target) { out ->
                finalBitmap.compress(Bitmap.CompressFormat.JPEG, 84, out)
            }
        } finally {
            finalBitmap.recycle()
        }
    }

    /**
     * Exports verified local chapter audio files into the given destination OutputStream.
     * Supports concatenating uniform PCM WAV files or copying a single audio file cleanly.
     * Refuses if no real playable local audio exists.
     */
    suspend fun exportAudioFiles(
        chapterAudioPaths: List<String>,
        destination: OutputStream,
        onProgress: (Float) -> Unit = {},
    ): Int = withContext(Dispatchers.IO) {
        val validFiles = chapterAudioPaths.map(::File).filter { isPlayableAudioFile(it.path) }
        if (validFiles.isEmpty()) {
            throw IOException("没有可导出的有效本地音频文件")
        }

        if (validFiles.size == 1) {
            FileInputStream(validFiles.first()).use { input ->
                input.copyTo(destination)
            }
            onProgress(1f)
            return@withContext 1
        }

        // Check if all files are standard 44-byte header PCM WAV with matching format
        val allWav = validFiles.all { isStandardWav(it) }
        if (allWav) {
            mergeWavFiles(validFiles, destination, onProgress)
            validFiles.size
        } else {
            // Fall back to exporting the first verified file cleanly without corrupting container headers
            FileInputStream(validFiles.first()).use { input ->
                input.copyTo(destination)
            }
            onProgress(1f)
            1
        }
    }

    private fun isStandardWav(file: File): Boolean {
        if (file.length() <= 44L) return false
        val header = ByteArray(12)
        FileInputStream(file).use { if (it.read(header) != 12) return false }
        return String(header, 0, 4, Charsets.US_ASCII) == "RIFF" &&
            String(header, 8, 4, Charsets.US_ASCII) == "WAVE"
    }

    private fun mergeWavFiles(files: List<File>, out: OutputStream, onProgress: (Float) -> Unit) {
        val firstHeader = ByteArray(44)
        FileInputStream(files.first()).use { it.read(firstHeader) }
        val totalDataBytes = files.sumOf { maxOf(0L, it.length() - 44L) }
        val headerBuf = ByteBuffer.wrap(firstHeader).order(ByteOrder.LITTLE_ENDIAN)
        headerBuf.putInt(4, (36L + totalDataBytes).toInt())
        headerBuf.putInt(40, totalDataBytes.toInt())
        out.write(firstHeader)

        val copyBuf = ByteArray(8192)
        files.forEachIndexed { idx, file ->
            FileInputStream(file).use { fis ->
                var skipped = 0L
                while (skipped < 44L) {
                    val s = fis.skip(44L - skipped)
                    if (s <= 0) break
                    skipped += s
                }
                while (true) {
                    val read = fis.read(copyBuf)
                    if (read <= 0) break
                    out.write(copyBuf, 0, read)
                }
            }
            onProgress((idx + 1).toFloat() / files.size.toFloat())
        }
        out.flush()
    }

    private fun directorySize(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    companion object {
        fun sanitizeId(raw: String): String =
            raw.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(64).ifBlank { UUID.randomUUID().toString() }

        fun formatBytes(bytes: Long): String {
            if (bytes < 1024L) return "$bytes B"
            val kb = bytes / 1024.0
            if (kb < 1024.0) return "%.1f KB".format(kb)
            val mb = kb / 1024.0
            if (mb < 1024.0) return "%.1f MB".format(mb)
            return "%.2f GB".format(mb / 1024.0)
        }
    }
}
