package sondy.fasite.bluebridge.engine

import sondy.fasite.bluebridge.coreengine.CharacterRecord

enum class GenerationRunMode(val wireName: String, val displayLabel: String) {
    FULL("FULL", "解析+生成"),
    PARSE_ONLY("PARSE_ONLY", "仅解析剧本"),
    RENDER_ONLY("RENDER_ONLY", "仅合成音频"),
}

data class ChapterLiveProgress(
    val chapterId: String,
    val stageLabel: String,
    val doneUnits: Int = 0,
    val totalUnits: Int = 0,
    val percent: Int = 0,
    val isCompiling: Boolean = false,
    val isSynthesizing: Boolean = false,
    val isMerging: Boolean = false,
)

data class WorkbenchSegmentItem(
    val segmentId: String,
    val seqIndex: Int,
    val kind: String, // "narration" | "dialogue"
    val speakerId: String, // "narr" or "c001"...
    val speakerName: String,
    val voiceId: String,
    val voiceLabel: String,
    val emotion: String,
    val text: String,
    val cachedAudioPath: String? = null,
    val isAuditioning: Boolean = false,
    val isGenerating: Boolean = false,
    val errorMessage: String? = null,
) {
    val hasAudio: Boolean get() = !cachedAudioPath.isNullOrBlank()
}

data class ChapterWorkbenchData(
    val bookId: String,
    val bookTitle: String,
    val chapterId: String,
    val chapterIndex: Int,
    val chapterTitle: String,
    val rawText: String,
    val parseStatus: String, // PENDING, COMPILING, DONE, FAILED
    val audioStatus: String, // PENDING, SYNTHESIZING, DONE, FAILED
    val chapterState: String,
    val chapterAudioPath: String?,
    val chapterDurationMs: Long,
    val chapterError: String?,
    val segments: List<WorkbenchSegmentItem>,
    val characters: List<CharacterRecord>,
    val narratorVoiceId: String,
    val narratorVoiceLabel: String,
    val hasStaleAudio: Boolean,
) {
    val totalSegments: Int get() = segments.size
    val synthesizedSegments: Int get() = segments.count { it.hasAudio }
}
