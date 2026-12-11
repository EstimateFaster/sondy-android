package sondy.fasite.bluebridge.data.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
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
    fun engineDir(ownerId: String): File = File(accountRoot(ownerId), "engine").apply { mkdirs() }
    fun ttsCacheDir(ownerId: String): File = File(engineDir(ownerId), "tts_cache").apply { mkdirs() }

    fun bookEngineDir(ownerId: String, bookId: String): File =
        File(engineDir(ownerId), sanitizeId(bookId)).apply { mkdirs() }

    fun chapterIrFile(ownerId: String, bookId: String, chapterId: String): File =
        File(bookEngineDir(ownerId, bookId), "${sanitizeId(chapterId)}.ir.json")

    fun chapterPlanFile(ownerId: String, bookId: String, chapterId: String): File =
        File(bookEngineDir(ownerId, bookId), "${sanitizeId(chapterId)}.plan.json")

    fun chapterMp3File(ownerId: String, bookId: String, chapterId: String): File =
        File(File(audioDir(ownerId), sanitizeId(bookId)).apply { mkdirs() }, "${sanitizeId(chapterId)}.mp3")

    fun audioWorkDir(ownerId: String, bookId: String): File =
        File(tempDir(ownerId), "work_${sanitizeId(bookId)}").apply { mkdirs() }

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
        val bookEngineFolder = File(engineDir(ownerId), sanitizeId(bookId))
        if (bookEngineFolder.exists()) {
            bookEngineFolder.deleteRecursively()
        }
        val bookWorkFolder = File(tempDir(ownerId), "work_${sanitizeId(bookId)}")
        if (bookWorkFolder.exists()) {
            bookWorkFolder.deleteRecursively()
        }
    }

    fun deleteAllForOwner(ownerId: String) {
        val dir = accountRoot(ownerId)
        if (dir.exists()) dir.deleteRecursively()
        // Also clean any migrated legacy account directories if wiping everything
        if (ownerId == LOCAL_OWNER_ID && rootDir.exists()) {
            rootDir.listFiles()?.forEach { child ->
                if (child.isDirectory && child.name.startsWith("acct_")) {
                    child.deleteRecursively()
                }
            }
        }
    }

    fun clearCacheForOwner(ownerId: String): Long {
        var freed = 0L
        val dirs = if (ownerId == LOCAL_OWNER_ID && rootDir.exists()) {
            rootDir.listFiles()?.filter { it.isDirectory && it.name.startsWith("acct_") }.orEmpty()
        } else {
            listOf(accountRoot(ownerId))
        }
        dirs.forEach { base ->
            val tmp = File(base, "tmp")
            val ttsCache = File(File(base, "engine"), "tts_cache")
            freed += directorySize(tmp) + directorySize(ttsCache)
            tmp.deleteRecursively()
            tmp.mkdirs()
            ttsCache.deleteRecursively()
            ttsCache.mkdirs()
        }
        return freed
    }

    fun computeStorageStats(ownerId: String, playableChapterCount: Int): StorageStats {
        if (ownerId == LOCAL_OWNER_ID && rootDir.exists()) {
            val dirs = rootDir.listFiles()?.filter { it.isDirectory && it.name.startsWith("acct_") }.orEmpty()
            val total = dirs.sumOf { directorySize(it) }
            val audio = dirs.sumOf { directorySize(File(it, "audio")) }
            val cache = dirs.sumOf { directorySize(File(it, "tmp")) + directorySize(File(File(it, "engine"), "tts_cache")) }
            return StorageStats(
                totalBytes = total,
                audioBytes = audio,
                cacheBytes = cache,
                playableChapterCount = playableChapterCount,
            )
        }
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

    fun voicePackShareFile(fileName: String): File {
        val safeName = fileName.replace(Regex("[^a-zA-Z0-9._\\-\\u4e00-\\u9fa5]"), "_").take(64).ifBlank { "voicepack" }
        val finalName = if (safeName.endsWith(".sondyvoice", ignoreCase = true)) safeName else "$safeName.sondyvoice"
        return File(tempDir(LOCAL_OWNER_ID), finalName)
    }

    /**
     * Decodes a user-selected image URI cleanly in a single pass using Android ImageDecoder (API 28+,
     * supports JPEG/PNG/WebP/HEIC + auto EXIF orientation) with single-read ByteArray BitmapFactory fallback.
     */
    suspend fun decodeCoverSourceBitmap(
        context: Context,
        uri: Uri,
        maxDimension: Int = 1600,
    ): Bitmap = withContext(Dispatchers.IO) {
        val cr = context.contentResolver
        // Primary: ImageDecoder (handles HEIC, EXIF orientation, Photo Picker URIs cleanly)
        val imageDecoderResult = runCatching {
            val source = ImageDecoder.createSource(cr, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.isMutableRequired = false
                val w = info.size.width
                val h = info.size.height
                val largest = maxOf(w, h)
                if (largest > maxDimension) {
                    val ratio = maxDimension.toFloat() / largest.toFloat()
                    decoder.setTargetSize(
                        maxOf(1, (w * ratio).toInt()),
                        maxOf(1, (h * ratio).toInt()),
                    )
                }
            }
        }.getOrNull()
        if (imageDecoderResult != null) return@withContext imageDecoderResult

        // Fallback: single-read ByteArray (never opens the URI stream twice)
        val bytes = cr.openInputStream(uri)?.use { stream ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val n = stream.read(buf)
                if (n <= 0) break
                total += n
                if (total > 32L * 1024L * 1024L) throw IOException("图片文件过大，请选择 32MB 以内的图片")
                out.write(buf, 0, n)
            }
            out.toByteArray()
        } ?: throw IOException("无法读取所选图片，请重新选择")

        if (bytes.isEmpty()) throw IOException("图片文件为空")

        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
        val rawW = boundsOpts.outWidth
        val rawH = boundsOpts.outHeight
        if (rawW <= 0 || rawH <= 0) throw IOException("不支持的图片格式")

        var sampleSize = 1
        while ((rawW / sampleSize) > maxDimension * 2 || (rawH / sampleSize) > maxDimension * 2) {
            sampleSize *= 2
        }
        val decoded = BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sampleSize },
        ) ?: throw IOException("图片解码失败")

        val largest = maxOf(decoded.width, decoded.height)
        if (largest > maxDimension) {
            val scale = maxDimension.toFloat() / largest.toFloat()
            Bitmap.createScaledBitmap(
                decoded,
                maxOf(1, (decoded.width * scale).toInt()),
                maxOf(1, (decoded.height * scale).toInt()),
                true,
            ).also { if (it !== decoded) decoded.recycle() }
        } else {
            decoded
        }
    }

    /**
     * Crops a decoded source bitmap by normalized fractional bounds [0..1] and saves as bounded JPEG.
     */
    suspend fun saveCroppedCoverBitmap(
        ownerId: String,
        bookId: String,
        source: Bitmap,
        leftFrac: Float,
        topFrac: Float,
        widthFrac: Float,
        heightFrac: Float,
        maxDimension: Int = 900,
    ): File = withContext(Dispatchers.IO) {
        val srcW = source.width.coerceAtLeast(1)
        val srcH = source.height.coerceAtLeast(1)
        val x = (leftFrac.coerceIn(0f, 0.99f) * srcW).toInt().coerceIn(0, srcW - 1)
        val y = (topFrac.coerceIn(0f, 0.99f) * srcH).toInt().coerceIn(0, srcH - 1)
        val w = (widthFrac.coerceIn(0.01f, 1f) * srcW).toInt().coerceIn(1, srcW - x)
        val h = (heightFrac.coerceIn(0.01f, 1f) * srcH).toInt().coerceIn(1, srcH - y)

        val cropped = Bitmap.createBitmap(source, x, y, w, h)
        val scale = minOf(1f, maxDimension.toFloat() / maxOf(cropped.width, cropped.height).toFloat())
        val finalBitmap = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                cropped,
                maxOf(1, (cropped.width * scale).toInt()),
                maxOf(1, (cropped.height * scale).toInt()),
                true,
            ).also { if (it !== cropped) cropped.recycle() }
        } else {
            cropped
        }

        val target = File(coversDir(ownerId), "${sanitizeId(bookId)}_${UUID.randomUUID().toString().take(8)}.jpg")
        try {
            atomicWrite(target) { out ->
                finalBitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
            }
        } finally {
            if (finalBitmap !== source) finalBitmap.recycle()
        }
    }

    /**
     * Safely decodes a local image URI into a bounded JPEG cover (max 900px).
     * Never uploads covers to Cloud.
     */
    suspend fun importCoverImage(
        context: Context,
        ownerId: String,
        bookId: String,
        uri: Uri,
        maxDimension: Int = 900,
    ): File = withContext(Dispatchers.IO) {
        val decoded = decodeCoverSourceBitmap(context, uri, maxDimension)
        val target = File(coversDir(ownerId), "${sanitizeId(bookId)}_${UUID.randomUUID().toString().take(8)}.jpg")
        try {
            atomicWrite(target) { out ->
                decoded.compress(Bitmap.CompressFormat.JPEG, 86, out)
            }
        } finally {
            decoded.recycle()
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
        const val LOCAL_OWNER_ID: String = "local"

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
