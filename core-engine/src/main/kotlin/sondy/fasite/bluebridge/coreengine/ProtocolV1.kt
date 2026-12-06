package sondy.fasite.bluebridge.coreengine

/**
 * Strict parser and validator for sparse-annotation `PROTOCOL_V1`.
 *
 * Inherited verbatim from Sondy Engine Lab `protocol.py` + `docs/PROTOCOL_V1.md`:
 * - Header: `@V1`
 * - New character: `@NEW tmp|name|gender|importance|voice_category|aliases[|alias_of]`
 * - Alias extension: `@ALIAS cNNN|a1,a2`
 * - Dialogue annotation: `id_list|speaker|emotion` (e.g. `s0003,s0005-s0007|c001|angry`)
 * - Non-dialogue marker: `@NO id_list`
 * - Footer: `@END chunk_id`
 *
 * Key validated semantics:
 * - Dialogue annotation + `@NO` on the same segment id -> dialogue wins + warning (NOT fatal error).
 * - Duplicate dialogue annotation on same segment id -> fatal error.
 * - `finish_reason == "length"` -> fatal truncated error.
 * - Unknown segment id, unknown speaker token, unknown emotion, missing `@V1`/`@END` -> fatal errors.
 */
data class NewCharacterDecl(
    val tmpId: String,
    val name: String,
    val gender: String,
    val importance: String,
    val voiceCategory: String,
    val aliases: List<String>,
    val aliasOf: String? = null,
)

data class AliasExtensionDecl(
    val stableId: String,
    val aliases: List<String>,
)

data class DialogueAnnotation(
    val segmentId: String,
    val speakerToken: String, // cNNN | tNNN | unknown
    val emotion: Emotion,
)

data class ParsedProtocolV1(
    val hasHeader: Boolean,
    val endChunkId: String?,
    val newCharacters: List<NewCharacterDecl>,
    val aliasExtensions: List<AliasExtensionDecl>,
    val dialogueAnnotations: Map<String, DialogueAnnotation>,
    val noDialogueIds: Set<String>,
    val errors: List<String>,
    val warnings: List<String>,
) {
    val ok: Boolean get() = errors.isEmpty()
}

object ProtocolV1 {

    private val SEG_ID_RE = Regex("^s?(\\d+)$")
    private val TMP_ID_RE = Regex("^t(\\d+)$", RegexOption.IGNORE_CASE)
    private val STABLE_ID_RE = Regex("^c(\\d+)$", RegexOption.IGNORE_CASE)
    private val VALID_GENDERS = setOf("male", "female", "unknown")
    private val VALID_IMPORTANCES = setOf("protagonist", "supporting", "minor")

    fun canonicalTmpId(raw: String): String? {
        val m = TMP_ID_RE.matchEntire(raw.trim()) ?: return null
        return "t%03d".format(m.groupValues[1].toInt())
    }

    fun canonicalStableId(raw: String): String? {
        val m = STABLE_ID_RE.matchEntire(raw.trim()) ?: return null
        return "c%03d".format(m.groupValues[1].toInt())
    }

    fun parseAndValidate(
        rawOutput: String,
        expectedChunkId: String,
        coreSegmentIds: List<String>,
        knownStableIds: Set<String>,
        knownNames: Set<String> = emptySet(),
        finishReason: String = "stop",
    ): ParsedProtocolV1 {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        val newChars = mutableListOf<NewCharacterDecl>()
        val aliasExts = mutableListOf<AliasExtensionDecl>()
        val dialogueMap = LinkedHashMap<String, DialogueAnnotation>()
        val noIds = LinkedHashSet<String>()

        if (finishReason.equals("length", ignoreCase = true)) {
            errors += "response truncated (finish_reason=length)"
        }

        val coreOrder = coreSegmentIds.withIndex().associate { it.value to it.index }
        val coreSet = coreOrder.keys
        val declaredTmpIds = LinkedHashSet<String>()

        // Strip optional markdown fences that models occasionally wrap around output
        val cleanedLines = rawOutput
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("```") && !it.startsWith("#") }

        var hasHeader = false
        var endChunkId: String? = null

        for ((lineIdx, line) in cleanedLines.withIndex()) {
            val lineNo = lineIdx + 1
            when {
                line == "@V1" -> {
                    hasHeader = true
                }
                line.startsWith("@END") -> {
                    val rest = line.removePrefix("@END").trim()
                    endChunkId = rest
                    if (rest != expectedChunkId) {
                        errors += "line $lineNo: @END chunk id '$rest' != expected '$expectedChunkId'"
                    }
                }
                line.startsWith("@NEW ") || line.startsWith("@NEW\t") -> {
                    val payload = line.substring(4).trim()
                    val parts = payload.split("|").map { it.trim() }
                    if (parts.size < 6 || parts.size > 7) {
                        errors += "line $lineNo: @NEW expects 6 or 7 pipe-separated fields, got ${parts.size}"
                        continue
                    }
                    val tmp = canonicalTmpId(parts[0])
                    if (tmp == null) {
                        errors += "line $lineNo: invalid @NEW tmp id '${parts[0]}'"
                        continue
                    }
                    val name = parts[1]
                    if (name.isEmpty()) {
                        errors += "line $lineNo: @NEW name cannot be empty"
                        continue
                    }
                    val gender = parts[2].lowercase().let { if (it in VALID_GENDERS) it else "unknown" }
                    val importance = parts[3].lowercase().let { if (it in VALID_IMPORTANCES) it else "minor" }
                    val voiceCategory = parts[4]
                    val aliases = parseAliasList(parts[5])
                    val aliasOf = parts.getOrNull(6)?.takeIf { it.isNotEmpty() && it != "-" }
                    if (aliasOf != null) {
                        val resolvedStable = canonicalStableId(aliasOf)
                        val validTarget = (resolvedStable != null && resolvedStable in knownStableIds) ||
                            aliasOf in knownNames
                        if (!validTarget && knownStableIds.isNotEmpty()) {
                            warnings += "line $lineNo: @NEW alias_of target '$aliasOf' not in known registry"
                        }
                    }
                    declaredTmpIds += tmp
                    newChars += NewCharacterDecl(
                        tmpId = tmp,
                        name = name,
                        gender = gender,
                        importance = importance,
                        voiceCategory = voiceCategory,
                        aliases = aliases,
                        aliasOf = aliasOf,
                    )
                }
                line.startsWith("@ALIAS ") || line.startsWith("@ALIAS\t") -> {
                    val payload = line.substring(6).trim()
                    val parts = payload.split("|").map { it.trim() }
                    if (parts.size != 2) {
                        errors += "line $lineNo: @ALIAS expects 2 fields (cNNN|a1,a2)"
                        continue
                    }
                    val sid = canonicalStableId(parts[0])
                    if (sid == null || sid !in knownStableIds) {
                        errors += "line $lineNo: @ALIAS unknown character '${parts[0]}'"
                        continue
                    }
                    val aliases = parseAliasList(parts[1])
                    if (aliases.isNotEmpty()) {
                        aliasExts += AliasExtensionDecl(sid, aliases)
                    }
                }
                line.startsWith("@NO ") || line.startsWith("@NO\t") -> {
                    val payload = line.substring(3).trim()
                    val ids = expandIdList(payload, coreSegmentIds, coreOrder, errors, lineNo)
                    for (id in ids) {
                        if (id in dialogueMap) {
                            warnings += "line $lineNo: segment $id marked both dialogue and @NO; dialogue wins"
                        } else {
                            noIds += id
                        }
                    }
                }
                line.contains("|") -> {
                    val parts = line.split("|").map { it.trim() }
                    if (parts.size != 3) {
                        errors += "line $lineNo: annotation expects 3 fields (id_list|speaker|emotion), got ${parts.size}"
                        continue
                    }
                    val ids = expandIdList(parts[0], coreSegmentIds, coreOrder, errors, lineNo)
                    val speakerRaw = parts[1]
                    val speakerNorm = normalizeSpeaker(speakerRaw)
                    if (speakerNorm == null) {
                        errors += "line $lineNo: invalid speaker token '$speakerRaw'"
                        continue
                    }
                    when {
                        speakerNorm == "narr" || speakerNorm == "unknown" -> Unit
                        speakerNorm.startsWith("c") -> {
                            if (speakerNorm !in knownStableIds) {
                                errors += "line $lineNo: unknown registry speaker '$speakerNorm'"
                                continue
                            }
                        }
                        speakerNorm.startsWith("t") -> {
                            if (speakerNorm !in declaredTmpIds) {
                                errors += "line $lineNo: undeclared temporary speaker '$speakerNorm'"
                                continue
                            }
                        }
                        else -> {
                            errors += "line $lineNo: unsupported speaker '$speakerRaw'"
                            continue
                        }
                    }
                    val emo = Emotion.normalizeOrNull(parts[2])
                    if (emo == null) {
                        errors += "line $lineNo: unknown emotion '${parts[2]}'"
                        continue
                    }
                    for (id in ids) {
                        if (id !in coreSet) {
                            errors += "line $lineNo: segment '$id' not in chunk core"
                            continue
                        }
                        if (id in dialogueMap) {
                            errors += "line $lineNo: duplicate dialogue annotation for segment '$id'"
                            continue
                        }
                        if (id in noIds) {
                            noIds.remove(id)
                            warnings += "line $lineNo: segment $id marked both @NO and dialogue; dialogue wins"
                        }
                        dialogueMap[id] = DialogueAnnotation(id, speakerNorm, emo)
                    }
                }
                else -> {
                    errors += "line $lineNo: unrecognized protocol line '$line'"
                }
            }
        }

        if (!hasHeader) {
            errors += "missing @V1 header"
        }
        if (endChunkId == null) {
            errors += "missing @END $expectedChunkId footer"
        }

        return ParsedProtocolV1(
            hasHeader = hasHeader,
            endChunkId = endChunkId,
            newCharacters = newChars,
            aliasExtensions = aliasExts,
            dialogueAnnotations = dialogueMap,
            noDialogueIds = noIds,
            errors = errors,
            warnings = warnings,
        )
    }

    private fun normalizeSpeaker(raw: String): String? {
        val t = raw.trim()
        if (t.equals("n", ignoreCase = true) || t.equals("narr", ignoreCase = true) || t.equals("narrator", ignoreCase = true)) {
            return "narr"
        }
        if (t.equals("unknown", ignoreCase = true)) return "unknown"
        canonicalStableId(t)?.let { return it }
        canonicalTmpId(t)?.let { return it }
        return null
    }

    private fun parseAliasList(raw: String): List<String> {
        val t = raw.trim()
        if (t.isEmpty() || t == "-" || t == "无") return emptyList()
        return t.split(",", "，", "、", "/")
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "-" }
            .distinct()
    }

    private fun expandIdList(
        raw: String,
        coreSegmentIds: List<String>,
        coreOrder: Map<String, Int>,
        errors: MutableList<String>,
        lineNo: Int,
    ): List<String> {
        val out = mutableListOf<String>()
        val tokens = raw.split(",", "，", " ").map { it.trim() }.filter { it.isNotEmpty() }
        if (tokens.isEmpty()) {
            errors += "line $lineNo: empty segment id list"
            return emptyList()
        }
        for (tok in tokens) {
            if ("-" in tok) {
                val bounds = tok.split("-").map { it.trim() }
                if (bounds.size != 2) {
                    errors += "line $lineNo: malformed id range '$tok'"
                    continue
                }
                val startId = normalizeSegId(bounds[0])
                val endId = normalizeSegId(bounds[1])
                val sIdx = startId?.let { coreOrder[it] }
                val eIdx = endId?.let { coreOrder[it] }
                if (sIdx == null || eIdx == null || sIdx > eIdx) {
                    errors += "line $lineNo: invalid id range '$tok' for chunk core"
                    continue
                }
                for (k in sIdx..eIdx) {
                    out += coreSegmentIds[k]
                }
            } else {
                val id = normalizeSegId(tok)
                if (id == null || id !in coreOrder) {
                    errors += "line $lineNo: unknown segment id '$tok'"
                } else {
                    out += id
                }
            }
        }
        return out
    }

    private fun normalizeSegId(raw: String): String? {
        val m = SEG_ID_RE.matchEntire(raw.trim().lowercase()) ?: return null
        return "s%04d".format(m.groupValues[1].toInt())
    }

    fun formatErrorsForRepair(errors: List<String>, limit: Int = 12): String =
        errors.take(limit).mapIndexed { idx, err -> "${idx + 1}. $err" }.joinToString("\n")
}
