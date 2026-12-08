package sondy.fasite.bluebridge.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sondy.fasite.bluebridge.data.cover.CoverSpec
import sondy.fasite.bluebridge.data.db.BookEntity
import sondy.fasite.bluebridge.data.db.ChapterEntity
import sondy.fasite.bluebridge.data.db.PlaybackStateEntity
import sondy.fasite.bluebridge.data.db.SondyDatabase
import sondy.fasite.bluebridge.data.storage.LocalStorageManager
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.Inflater

data class PlayerUiState(
    val bookId: String? = null,
    val bookTitle: String = "",
    val cover: CoverSpec? = null,
    val chapterId: String? = null,
    val chapterIndex: Int = 0,
    val chapterTitle: String = "",
    val queue: List<ChapterEntity> = emptyList(),
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val speed: Float = 1.0f,
    val sleepTimerRemainingSec: Int? = null,
    val errorMessage: String? = null,
) {
    val hasActiveTrack: Boolean get() = bookId != null && chapterId != null
    val progress: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
}

/**
 * Manages real Media3 audiobook playback + optional voice preview audition.
 * Only plays verified, existing local audio files.
 */
class SondyAudioPlayer(
    private val context: Context,
    private val database: SondyDatabase,
    private val storage: LocalStorageManager,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var currentOwnerId: String? = null

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    // Separate lightweight player for voice catalog previewUrl audition
    private var previewPlayer: ExoPlayer? = null
    private val _auditionVoiceId = MutableStateFlow<String?>(null)
    val auditionVoiceId: StateFlow<String?> = _auditionVoiceId.asStateFlow()

    private var tickerJob: Job? = null
    private var sleepJob: Job? = null

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(isPlaying = isPlaying) }
            persistPositionAsync()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val c = controller ?: return
            if (playbackState == Player.STATE_READY) {
                val dur = c.duration.coerceAtLeast(0L)
                if (dur > 0L) _state.update { it.copy(durationMs = dur) }
            } else if (playbackState == Player.STATE_ENDED) {
                if (!nextChapter()) {
                    _state.update { it.copy(isPlaying = false) }
                }
            }
        }
    }

    fun connect() {
        if (controllerFuture != null) return
        val token = SessionToken(context, ComponentName(context, SondyPlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                runCatching {
                    val mc = future.get()
                    controller = mc
                    mc.addListener(playerListener)
                    startTicker()
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    fun playChapter(
        ownerId: String,
        book: BookEntity,
        chapters: List<ChapterEntity>,
        targetChapterId: String,
        startPositionMs: Long = 0L,
    ): Boolean {
        val playableQueue = chapters
            .filter { it.state == "DONE" && storage.isPlayableAudioFile(it.audioPath) }
            .sortedBy { it.orderIndex }

        val target = playableQueue.firstOrNull { it.chapterId == targetChapterId }
            ?: return false
        val file = File(target.audioPath!!)
        if (!file.exists() || !file.canRead()) return false

        currentOwnerId = ownerId
        val cover = CoverSpec(book.coverPalette, book.coverLayout, book.coverSalt, book.coverImagePath)
        _state.update {
            it.copy(
                bookId = book.bookId,
                bookTitle = book.title,
                cover = cover,
                chapterId = target.chapterId,
                chapterIndex = target.orderIndex,
                chapterTitle = target.title,
                queue = playableQueue,
                positionMs = startPositionMs.coerceAtLeast(0L),
                durationMs = target.durationMs.coerceAtLeast(1000L),
                errorMessage = null,
            )
        }

        stopVoicePreview()
        val mediaItem = MediaItem.Builder()
            .setMediaId(target.chapterId)
            .setUri(Uri.fromFile(file))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle("第 ${target.orderIndex} 章 · ${target.title}")
                    .setAlbumTitle(book.title)
                    .setArtist(book.author.ifBlank { "Sondy" })
                    .build(),
            )
            .build()

        val mc = controller
        if (mc != null) {
            mc.setMediaItem(mediaItem, startPositionMs.coerceAtLeast(0L))
            mc.setPlaybackSpeed(_state.value.speed)
            mc.prepare()
            mc.play()
        } else {
            connect()
            scope.launch {
                repeat(15) {
                    delay(100)
                    controller?.let { ready ->
                        ready.setMediaItem(mediaItem, startPositionMs.coerceAtLeast(0L))
                        ready.setPlaybackSpeed(_state.value.speed)
                        ready.prepare()
                        ready.play()
                        return@launch
                    }
                }
            }
        }
        persistPositionAsync()
        return true
    }

    fun togglePlayPause() {
        val mc = controller ?: return
        if (mc.isPlaying) {
            mc.pause()
        } else {
            if (mc.playbackState == Player.STATE_IDLE && _state.value.hasActiveTrack) {
                val cur = _state.value
                val ch = cur.queue.firstOrNull { it.chapterId == cur.chapterId } ?: return
                if (!storage.isPlayableAudioFile(ch.audioPath)) return
                mc.setMediaItem(MediaItem.fromUri(Uri.fromFile(File(ch.audioPath!!))), cur.positionMs)
                mc.prepare()
            }
            mc.play()
        }
    }

    fun seekTo(positionMs: Long) {
        val dur = _state.value.durationMs.coerceAtLeast(0L)
        val clamped = positionMs.coerceIn(0L, dur)
        controller?.seekTo(clamped)
        _state.update { it.copy(positionMs = clamped) }
        persistPositionAsync()
    }

    fun seekBy(deltaMs: Long) {
        seekTo(_state.value.positionMs + deltaMs)
    }

    fun setSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.5f)
        controller?.setPlaybackSpeed(clamped)
        _state.update { it.copy(speed = clamped) }
        persistPositionAsync()
    }

    fun setSleepTimerMinutes(minutes: Int?) {
        sleepJob?.cancel()
        if (minutes == null || minutes <= 0) {
            _state.update { it.copy(sleepTimerRemainingSec = null) }
            return
        }
        _state.update { it.copy(sleepTimerRemainingSec = minutes * 60) }
        sleepJob = scope.launch {
            while (isActive) {
                delay(1000L)
                val left = (_state.value.sleepTimerRemainingSec ?: break) - 1
                if (left <= 0) {
                    controller?.pause()
                    _state.update { it.copy(sleepTimerRemainingSec = null, isPlaying = false) }
                    break
                } else {
                    _state.update { it.copy(sleepTimerRemainingSec = left) }
                }
            }
        }
    }

    fun previousChapter(): Boolean {
        val cur = _state.value
        if (cur.positionMs > 5000L) {
            seekTo(0L)
            return true
        }
        val idx = cur.queue.indexOfFirst { it.chapterId == cur.chapterId }
        if (idx <= 0) {
            seekTo(0L)
            return false
        }
        return switchToQueueChapter(cur.queue[idx - 1])
    }

    fun nextChapter(): Boolean {
        val cur = _state.value
        val idx = cur.queue.indexOfFirst { it.chapterId == cur.chapterId }
        if (idx < 0 || idx >= cur.queue.lastIndex) return false
        return switchToQueueChapter(cur.queue[idx + 1])
    }

    fun selectQueueChapter(chapterId: String): Boolean {
        val target = _state.value.queue.firstOrNull { it.chapterId == chapterId } ?: return false
        return switchToQueueChapter(target)
    }

    fun stopAndClear() {
        controller?.stop()
        controller?.clearMediaItems()
        sleepJob?.cancel()
        _state.value = PlayerUiState()
    }

    private var previewFetchJob: Job? = null

    fun toggleVoicePreview(voiceId: String, previewUrl: String?): Boolean {
        if (_auditionVoiceId.value == voiceId) {
            stopVoicePreview()
            return false
        }
        if (previewUrl.isNullOrBlank() || !previewUrl.startsWith("https://")) {
            return false
        }
        stopVoicePreview()
        controller?.pause()

        val hashIdx = previewUrl.indexOf("#offset=")
        if (hashIdx > 0) {
            val baseZipUrl = previewUrl.substring(0, hashIdx)
            val params = previewUrl.substring(hashIdx + 1)
                .split('&')
                .mapNotNull { kv ->
                    val eq = kv.indexOf('=')
                    if (eq > 0) kv.substring(0, eq) to kv.substring(eq + 1) else null
                }
                .toMap()
            val offset = params["offset"]?.toLongOrNull() ?: return false
            val csize = params["csize"]?.toIntOrNull() ?: return false
            val method = params["method"]?.toIntOrNull() ?: 8
            val fileName = (params["name"] ?: "$voiceId.wav").replace(Regex("[^a-zA-Z0-9._-]"), "_")
            _auditionVoiceId.value = voiceId
            previewFetchJob = scope.launch {
                val wavFile = withContext(Dispatchers.IO) {
                    runCatching {
                        fetchZipRangePreview(baseZipUrl, offset, csize, method, fileName)
                    }.getOrNull()
                }
                if (_auditionVoiceId.value != voiceId) return@launch
                if (wavFile == null || !wavFile.isFile || wavFile.length() < 64) {
                    stopVoicePreview()
                    return@launch
                }
                startPreviewPlayer(voiceId, MediaItem.fromUri(Uri.fromFile(wavFile)))
            }
            return true
        }

        startPreviewPlayer(voiceId, MediaItem.fromUri(previewUrl))
        return true
    }

    private fun startPreviewPlayer(voiceId: String, mediaItem: MediaItem) {
        previewPlayer?.release()
        val p = ExoPlayer.Builder(context).build().apply {
            addListener(
                object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_ENDED) {
                            stopVoicePreview()
                        }
                    }
                },
            )
            setMediaItem(mediaItem)
            prepare()
            play()
        }
        previewPlayer = p
        _auditionVoiceId.value = voiceId
    }

    private fun fetchZipRangePreview(
        zipUrl: String,
        localOffset: Long,
        compSize: Int,
        method: Int,
        fileName: String,
    ): File {
        val dir = File(context.cacheDir, "voice_previews").apply { mkdirs() }
        val target = File(dir, fileName)
        if (target.isFile && target.length() >= 128) return target

        val endByte = localOffset + 30L + 256L + compSize - 1L
        val conn = (URL(zipUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("Range", "bytes=$localOffset-$endByte")
            connectTimeout = 10_000
            readTimeout = 15_000
        }
        val chunk = try {
            val code = conn.responseCode
            if (code != 200 && code != 206) error("HTTP $code")
            conn.inputStream.use { it.readBytes() }
        } finally {
            conn.disconnect()
        }
        if (chunk.size < 30 ||
            chunk[0] != 0x50.toByte() ||
            chunk[1] != 0x4B.toByte() ||
            chunk[2] != 0x03.toByte() ||
            chunk[3] != 0x04.toByte()
        ) {
            error("Invalid ZIP local header")
        }
        val nameLen = (chunk[26].toInt() and 0xFF) or ((chunk[27].toInt() and 0xFF) shl 8)
        val extraLen = (chunk[28].toInt() and 0xFF) or ((chunk[29].toInt() and 0xFF) shl 8)
        val dataStart = 30 + nameLen + extraLen
        val dataEnd = (dataStart + compSize).coerceAtMost(chunk.size)
        val compBytes = chunk.copyOfRange(dataStart, dataEnd)
        val rawBytes = when (method) {
            0 -> compBytes
            8 -> {
                val inflater = Inflater(true)
                try {
                    inflater.setInput(compBytes)
                    val out = ByteArrayOutputStream(compSize * 2)
                    val buf = ByteArray(8192)
                    while (!inflater.finished()) {
                        val n = inflater.inflate(buf)
                        if (n <= 0) {
                            if (inflater.needsInput() || inflater.needsDictionary()) break
                        } else {
                            out.write(buf, 0, n)
                        }
                    }
                    out.toByteArray()
                } finally {
                    inflater.end()
                }
            }
            else -> error("Unsupported ZIP method $method")
        }
        val tmp = File(dir, "$fileName.tmp")
        tmp.writeBytes(rawBytes)
        if (!tmp.renameTo(target)) {
            target.writeBytes(rawBytes)
            tmp.delete()
        }
        return target
    }

    fun playLocalSnippet(key: String, file: File): Boolean {
        if (_auditionVoiceId.value == key) {
            stopVoicePreview()
            return false
        }
        if (!file.isFile || file.length() < 64) return false
        stopVoicePreview()
        controller?.pause()
        val p = ExoPlayer.Builder(context).build().apply {
            addListener(
                object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_ENDED) {
                            stopVoicePreview()
                        }
                    }
                },
            )
            setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
            prepare()
            play()
        }
        previewPlayer = p
        _auditionVoiceId.value = key
        return true
    }

    fun playLocalSnippetQueue(items: List<Pair<String, File>>, startIndex: Int = 0): Boolean {
        val valid = items.filter { (_, f) -> f.isFile && f.length() >= 64 }
        if (valid.isEmpty()) return false
        val idx = startIndex.coerceIn(0, valid.lastIndex)
        stopVoicePreview()
        controller?.pause()
        val p = ExoPlayer.Builder(context).build().apply {
            addListener(
                object : Player.Listener {
                    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                        val nextId = mediaItem?.mediaId
                        if (nextId != null) _auditionVoiceId.value = nextId
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_ENDED) {
                            stopVoicePreview()
                        }
                    }
                },
            )
            setMediaItems(
                valid.map { (k, f) ->
                    MediaItem.Builder().setMediaId(k).setUri(Uri.fromFile(f)).build()
                },
                idx,
                0L,
            )
            prepare()
            play()
        }
        previewPlayer = p
        _auditionVoiceId.value = valid[idx].first
        return true
    }

    fun stopVoicePreview() {
        previewFetchJob?.cancel()
        previewFetchJob = null
        previewPlayer?.release()
        previewPlayer = null
        _auditionVoiceId.value = null
    }

    private fun switchToQueueChapter(target: ChapterEntity): Boolean {
        if (!storage.isPlayableAudioFile(target.audioPath)) return false
        val file = File(target.audioPath!!)
        _state.update {
            it.copy(
                chapterId = target.chapterId,
                chapterIndex = target.orderIndex,
                chapterTitle = target.title,
                positionMs = 0L,
                durationMs = target.durationMs.coerceAtLeast(1000L),
            )
        }
        controller?.let { mc ->
            val mediaItem = MediaItem.Builder()
                .setMediaId(target.chapterId)
                .setUri(Uri.fromFile(file))
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle("第 ${target.orderIndex} 章 · ${target.title}")
                        .setAlbumTitle(_state.value.bookTitle)
                        .build(),
                )
                .build()
            mc.setMediaItem(mediaItem, 0L)
            mc.setPlaybackSpeed(_state.value.speed)
            mc.prepare()
            mc.play()
        }
        persistPositionAsync()
        return true
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive) {
                delay(500L)
                val mc = controller ?: continue
                if (mc.isPlaying) {
                    val pos = mc.currentPosition.coerceAtLeast(0L)
                    val dur = mc.duration.coerceAtLeast(_state.value.durationMs)
                    _state.update { it.copy(positionMs = pos, durationMs = dur, isPlaying = true) }
                }
            }
        }
    }

    private fun persistPositionAsync() {
        val ownerId = currentOwnerId ?: return
        val s = _state.value
        val bookId = s.bookId ?: return
        val chapterId = s.chapterId ?: return
        scope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            database.bookDao().updateLastListened(bookId, ownerId, chapterId, s.positionMs, now)
            database.playbackStateDao().savePlaybackState(
                PlaybackStateEntity(
                    ownerId = ownerId,
                    bookId = bookId,
                    chapterId = chapterId,
                    positionMs = s.positionMs,
                    speed = s.speed,
                    updatedAt = now,
                ),
            )
        }
    }
}
