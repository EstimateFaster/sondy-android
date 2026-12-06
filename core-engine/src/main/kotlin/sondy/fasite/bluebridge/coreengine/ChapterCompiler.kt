package sondy.fasite.bluebridge.coreengine

/**
 * Sparse-annotation chapter compiler (`PROTOCOL_V1` + `p2`).
 *
 * Inherited invariants from Sondy Engine Lab `compile.py`:
 * - Segments chapter text deterministically with 0 gaps / 0 overlaps.
 * - Splits into paragraph-aligned chunks (`core = 6000` cp, `context = 300` cp).
 * - For each chunk:
 *   - Attempt 1: send sparse-annotation prompt.
 *   - Attempt 2 (on validation error): send bounded repair prompt with exact validator errors.
 *   - Local half-split (max depth 2): if repair still fails and chunk has >= 2 core segments,
 *     split into two sub-chunks and compile recursively.
 *   - If still failing: throw [ChapterCompileException] — NEVER silently downgrade to all-narration.
 * - Commits new characters/aliases into [CharacterRegistry] sequentially so later chunks/chapters
 *   reuse locked stable IDs & voices.
 * - Validates resulting [ChapterIR] with [IrValidator] before returning.
 */
class ChapterCompileException(
    message: String,
    val chapterIndex: Int,
    val errors: List<String> = emptyList(),
) : RuntimeException(message)

data class ChapterCompileConfig(
    val coreChars: Int = Segmenter.DEFAULT_CORE_CHARS,
    val contextChars: Int = Segmenter.DEFAULT_CONTEXT_CHARS,
    val registryBudgetChars: Int = 1200,
    val maxTokens: Int = 8192,
    val maxSplitDepth: Int = 2,
    val modelName: String = "deepseek-flash",
)

data class ChunkCheckpoint(
    val chunkId: String,
    val rawOutput: String,
    val annotations: Map<String, Pair<String, String>>, // segId -> (speakerId, emotion)
    val noDialogueIds: Set<String>,
    val stat: ChunkCompileStat,
)

class ChapterCompiler(
    private val llmClient: LlmAnnotationClient,
    private val config: ChapterCompileConfig = ChapterCompileConfig(),
) {

    suspend fun compileChapter(
        bookId: String,
        bookTitle: String,
        chapterIndex: Int,
        chapterTitle: String,
        chapterText: String,
        registry: CharacterRegistry,
        existingCheckpoints: Map<String, ChunkCheckpoint> = emptyMap(),
        onChunkCompleted: (suspend (ChunkCheckpoint, Int, Int) -> Unit)? = null,
    ): ChapterIR {
        val segments = Segmenter.segmentChapter(chapterText)
        val chunks = Segmenter.makeChunks(
            segments = segments,
            coreChars = config.coreChars,
            contextChars = config.contextChars,
        )

        val resolvedAnnotations = LinkedHashMap<String, ResolvedSegAnnotation>()
        val chunkStats = mutableListOf<ChunkCompileStat>()
        val diagnostics = mutableListOf<String>()
        val recentSpeakerIds = ArrayDeque<String>()

        val systemPrompt = PromptTemplates.renderSystemPrompt()

        for ((chunkIdx, chunk) in chunks.withIndex()) {
            val cached = existingCheckpoints[chunk.id]
            if (cached != null) {
                for ((segId, pair) in cached.annotations) {
                    resolvedAnnotations[segId] = ResolvedSegAnnotation(
                        kind = "dialogue",
                        speakerId = pair.first,
                        emotion = pair.second,
                        origin = "llm",
                        flags = emptyList(),
                    )
                    pushRecent(recentSpeakerIds, pair.first)
                }
                for (noId in cached.noDialogueIds) {
                    resolvedAnnotations.putIfAbsent(
                        noId,
                        ResolvedSegAnnotation("narration", "narr", "neutral", "no_dialogue", emptyList()),
                    )
                }
                chunkStats += cached.stat
                onChunkCompleted?.invoke(cached, chunkIdx + 1, chunks.size)
                continue
            }

            // Skip LLM call entirely when a chunk contains only whitespace
            val hasNonBlank = chunk.coreSegments.any { it.renderText.isNotBlank() }
            if (!hasNonBlank) {
                val stat = ChunkCompileStat(chunk.id, attempts = 0, repaired = false, split = false, firstPassOk = true)
                chunkStats += stat
                onChunkCompleted?.invoke(
                    ChunkCheckpoint(chunk.id, "", emptyMap(), emptySet(), stat),
                    chunkIdx + 1,
                    chunks.size,
                )
                continue
            }

            val compiled = compileChunkRecursive(
                bookTitle = bookTitle,
                chapterIndex = chapterIndex,
                chapterTitle = chapterTitle,
                chunk = chunk,
                systemPrompt = systemPrompt,
                registry = registry,
                recentSpeakerIds = recentSpeakerIds,
                depth = 0,
            )

            val chunkAnnForCheckpoint = LinkedHashMap<String, Pair<String, String>>()
            val chunkNoForCheckpoint = LinkedHashSet<String>()
            for ((segId, ann) in compiled.annotations) {
                resolvedAnnotations[segId] = ann
                if (ann.kind == "dialogue") {
                    chunkAnnForCheckpoint[segId] = ann.speakerId to ann.emotion
                    pushRecent(recentSpeakerIds, ann.speakerId)
                } else if (ann.origin == "no_dialogue") {
                    chunkNoForCheckpoint += segId
                }
            }
            diagnostics.addAll(compiled.warnings)
            chunkStats += compiled.stat
            onChunkCompleted?.invoke(
                ChunkCheckpoint(chunk.id, compiled.rawOutput, chunkAnnForCheckpoint, chunkNoForCheckpoint, compiled.stat),
                chunkIdx + 1,
                chunks.size,
            )
        }

        val idToChunk = chunks.flatMap { c -> c.coreSegments.map { it.id to c.id } }.toMap()
        val irSegments = segments.map { seg ->
            val ann = resolvedAnnotations[seg.id]
            val flags = buildList {
                if (ann != null) addAll(ann.flags)
                if (seg.risk) add("risk_candidate")
            }
            if (ann != null) {
                SegmentIR(
                    id = seg.id,
                    kind = ann.kind,
                    speakerId = ann.speakerId,
                    emotion = ann.emotion,
                    cpStart = seg.cpStart,
                    cpEnd = seg.cpEnd,
                    sourceText = seg.sourceText,
                    renderText = seg.renderText,
                    renderOps = seg.renderOps,
                    chunkId = idToChunk[seg.id].orEmpty(),
                    origin = ann.origin,
                    flags = flags,
                )
            } else {
                SegmentIR(
                    id = seg.id,
                    kind = "narration",
                    speakerId = "narr",
                    emotion = Emotion.NEUTRAL.wireName,
                    cpStart = seg.cpStart,
                    cpEnd = seg.cpEnd,
                    sourceText = seg.sourceText,
                    renderText = seg.renderText,
                    renderOps = seg.renderOps,
                    chunkId = idToChunk[seg.id].orEmpty(),
                    origin = "default",
                    flags = flags,
                )
            }
        }

        val usedSpeakers = irSegments.map { it.speakerId }.filter { it.startsWith("c") }.toSet().sorted()
        val speakerNames = usedSpeakers.associateWith { sid ->
            registry.get(sid)?.canonicalName ?: sid
        }

        val draftIr = ChapterIR(
            bookId = bookId,
            chapterIndex = chapterIndex,
            chapterTitle = chapterTitle,
            chapterSha256 = SourceIngest.sha256Hex(chapterText.toByteArray(Charsets.UTF_8)),
            textCpLen = CharMap.cpLen(chapterText),
            segments = irSegments,
            coverage = IrCoverage(0, 0, 0, 0, false),
            chunkStats = chunkStats,
            diagnostics = diagnostics,
            model = config.modelName,
            speakerNames = speakerNames,
        )

        val validation = IrValidator.validate(chapterText, draftIr)
        if (!validation.ok) {
            throw ChapterCompileException(
                "IR validation failed for chapter $chapterIndex: ${validation.errors.take(5).joinToString("; ")}",
                chapterIndex = chapterIndex,
                errors = validation.errors,
            )
        }
        return draftIr.copy(coverage = validation.coverage)
    }

    private data class ResolvedSegAnnotation(
        val kind: String,
        val speakerId: String,
        val emotion: String,
        val origin: String,
        val flags: List<String>,
    )

    private data class CompiledChunkResult(
        val annotations: Map<String, ResolvedSegAnnotation>,
        val warnings: List<String>,
        val stat: ChunkCompileStat,
        val rawOutput: String,
    )

    private suspend fun compileChunkRecursive(
        bookTitle: String,
        chapterIndex: Int,
        chapterTitle: String,
        chunk: Chunk,
        systemPrompt: String,
        registry: CharacterRegistry,
        recentSpeakerIds: ArrayDeque<String>,
        depth: Int,
    ): CompiledChunkResult {
        val coreIds = chunk.coreSegments.map { it.id }
        val chunkSourceText = chunk.coreSegments.joinToString("") { it.sourceText }
        val registryBlock = registry.promptBlock(
            budgetChars = config.registryBudgetChars,
            recentIds = recentSpeakerIds.toList(),
            chunkText = chunkSourceText,
        )
        val contextBlock = formatSegmentsBlock(chunk.contextSegments, includeRiskMarker = false)
        val coreBlock = formatSegmentsBlock(chunk.coreSegments, includeRiskMarker = true)

        val annotatePrompt = PromptTemplates.renderAnnotatePrompt(
            bookTitle = bookTitle,
            chapterTitle = chapterTitle,
            chapterIndex = chapterIndex + 1,
            chunkId = chunk.id,
            registryBlock = registryBlock,
            contextBlock = contextBlock,
            coreBlock = coreBlock,
        )

        var totalIn = 0
        var totalCached = 0
        var totalOut = 0
        var totalLatency = 0L

        // Attempt 1: normal sparse annotation
        val resp1 = llmClient.chat(
            systemPrompt = systemPrompt,
            userPrompt = annotatePrompt,
            maxTokens = config.maxTokens,
            temperature = 0.0,
        )
        totalIn += resp1.usage.inputTokens
        totalCached += resp1.usage.cachedInputTokens
        totalOut += resp1.usage.outputTokens
        totalLatency += resp1.latencyMs

        val parsed1 = ProtocolV1.parseAndValidate(
            rawOutput = resp1.text,
            expectedChunkId = chunk.id,
            coreSegmentIds = coreIds,
            knownStableIds = registry.knownIds(),
            knownNames = registry.knownNames(),
            finishReason = resp1.finishReason,
        )

        if (parsed1.ok) {
            val committed = commitParsedChunk(parsed1, registry, chapterIndex)
            return CompiledChunkResult(
                annotations = committed,
                warnings = parsed1.warnings,
                stat = ChunkCompileStat(
                    chunkId = chunk.id,
                    attempts = 1,
                    repaired = false,
                    split = false,
                    firstPassOk = true,
                    inputTokens = totalIn,
                    cachedInputTokens = totalCached,
                    outputTokens = totalOut,
                    latencyMs = totalLatency,
                ),
                rawOutput = resp1.text,
            )
        }

        // Attempt 2: bounded repair prompt with exact validator errors
        val repairPrompt = PromptTemplates.renderRepairPrompt(
            chunkId = chunk.id,
            errorsBlock = ProtocolV1.formatErrorsForRepair(parsed1.errors),
        )
        val combinedRepairUser = "$annotatePrompt\n\n---\n\n$repairPrompt"
        val resp2 = llmClient.chat(
            systemPrompt = systemPrompt,
            userPrompt = combinedRepairUser,
            maxTokens = config.maxTokens,
            temperature = 0.0,
        )
        totalIn += resp2.usage.inputTokens
        totalCached += resp2.usage.cachedInputTokens
        totalOut += resp2.usage.outputTokens
        totalLatency += resp2.latencyMs

        val parsed2 = ProtocolV1.parseAndValidate(
            rawOutput = resp2.text,
            expectedChunkId = chunk.id,
            coreSegmentIds = coreIds,
            knownStableIds = registry.knownIds(),
            knownNames = registry.knownNames(),
            finishReason = resp2.finishReason,
        )

        if (parsed2.ok) {
            val committed = commitParsedChunk(parsed2, registry, chapterIndex)
            return CompiledChunkResult(
                annotations = committed,
                warnings = parsed2.warnings,
                stat = ChunkCompileStat(
                    chunkId = chunk.id,
                    attempts = 2,
                    repaired = true,
                    split = false,
                    firstPassOk = false,
                    inputTokens = totalIn,
                    cachedInputTokens = totalCached,
                    outputTokens = totalOut,
                    latencyMs = totalLatency,
                    errors = parsed1.errors.take(5),
                ),
                rawOutput = resp2.text,
            )
        }

        // Bounded local half-split (max depth 2)
        if (depth < config.maxSplitDepth && chunk.coreSegments.size >= 2) {
            val mid = chunk.coreSegments.size / 2
            val leftCore = chunk.coreSegments.subList(0, mid)
            val rightCore = chunk.coreSegments.subList(mid, chunk.coreSegments.size)
            val leftChunk = Chunk(
                id = "${chunk.id}a",
                index = chunk.index,
                contextSegments = chunk.contextSegments,
                coreSegments = leftCore,
                coreCpStart = leftCore.first().cpStart,
                coreCpEnd = leftCore.last().cpEnd,
            )
            val rightCtx = (chunk.contextSegments + leftCore).takeLast(12)
            val rightChunk = Chunk(
                id = "${chunk.id}b",
                index = chunk.index,
                contextSegments = rightCtx,
                coreSegments = rightCore,
                coreCpStart = rightCore.first().cpStart,
                coreCpEnd = rightCore.last().cpEnd,
            )
            val leftRes = compileChunkRecursive(
                bookTitle, chapterIndex, chapterTitle, leftChunk, systemPrompt, registry, recentSpeakerIds, depth + 1,
            )
            val rightRes = compileChunkRecursive(
                bookTitle, chapterIndex, chapterTitle, rightChunk, systemPrompt, registry, recentSpeakerIds, depth + 1,
            )
            val mergedAnn = LinkedHashMap<String, ResolvedSegAnnotation>()
            mergedAnn.putAll(leftRes.annotations)
            mergedAnn.putAll(rightRes.annotations)
            return CompiledChunkResult(
                annotations = mergedAnn,
                warnings = leftRes.warnings + rightRes.warnings,
                stat = ChunkCompileStat(
                    chunkId = chunk.id,
                    attempts = 2 + leftRes.stat.attempts + rightRes.stat.attempts,
                    repaired = true,
                    split = true,
                    firstPassOk = false,
                    inputTokens = totalIn + leftRes.stat.inputTokens + rightRes.stat.inputTokens,
                    cachedInputTokens = totalCached + leftRes.stat.cachedInputTokens + rightRes.stat.cachedInputTokens,
                    outputTokens = totalOut + leftRes.stat.outputTokens + rightRes.stat.outputTokens,
                    latencyMs = totalLatency + leftRes.stat.latencyMs + rightRes.stat.latencyMs,
                    errors = parsed2.errors.take(5),
                ),
                rawOutput = "${leftRes.rawOutput}\n---\n${rightRes.rawOutput}",
            )
        }

        // Strict failure: NEVER silently downgrade to all-narration
        throw ChapterCompileException(
            "Chunk ${chunk.id} failed protocol validation after repair and split: ${parsed2.errors.take(4).joinToString("; ")}",
            chapterIndex = chapterIndex,
            errors = parsed2.errors,
        )
    }

    private fun commitParsedChunk(
        parsed: ParsedProtocolV1,
        registry: CharacterRegistry,
        chapterIndex: Int,
    ): Map<String, ResolvedSegAnnotation> {
        registry.clearChunkTmpIds()
        val tmpToStable = LinkedHashMap<String, String>()
        for (decl in parsed.newCharacters) {
            val sid = registry.registerNew(
                tmpId = decl.tmpId,
                name = decl.name,
                gender = decl.gender,
                importance = decl.importance,
                voiceCategory = decl.voiceCategory,
                aliases = decl.aliases,
                aliasOf = decl.aliasOf,
                chapterIndex = chapterIndex,
            )
            tmpToStable[decl.tmpId] = sid
        }
        for (ext in parsed.aliasExtensions) {
            runCatching { registry.addAliases(ext.stableId, ext.aliases) }
        }

        val out = LinkedHashMap<String, ResolvedSegAnnotation>()
        for ((segId, ann) in parsed.dialogueAnnotations) {
            if (ann.speakerToken == "narr") {
                out[segId] = ResolvedSegAnnotation(
                    kind = "narration",
                    speakerId = "narr",
                    emotion = ann.emotion.wireName,
                    origin = "llm",
                    flags = emptyList(),
                )
                continue
            }
            val resolvedSpeaker = when {
                ann.speakerToken == "unknown" -> "unknown"
                ann.speakerToken.startsWith("t") -> tmpToStable[ann.speakerToken] ?: registry.resolve(ann.speakerToken) ?: "unknown"
                else -> registry.resolve(ann.speakerToken) ?: ann.speakerToken
            }
            if (resolvedSpeaker.startsWith("c")) {
                registry.touch(resolvedSpeaker, chapterIndex)
            }
            out[segId] = ResolvedSegAnnotation(
                kind = "dialogue",
                speakerId = resolvedSpeaker,
                emotion = ann.emotion.wireName,
                origin = "llm",
                flags = emptyList(),
            )
        }
        for (noId in parsed.noDialogueIds) {
            out.putIfAbsent(
                noId,
                ResolvedSegAnnotation("narration", "narr", Emotion.NEUTRAL.wireName, "no_dialogue", emptyList()),
            )
        }
        return out
    }

    private fun formatSegmentsBlock(segments: List<Segment>, includeRiskMarker: Boolean): String {
        val visible = segments.filter { it.sourceText.isNotBlank() }
        if (visible.isEmpty()) return "（无）"
        return visible.joinToString("\n") { seg ->
            val numericId = seg.id.removePrefix("s").toIntOrNull()?.toString() ?: seg.id
            val baseTag = if (seg.preKind == "dialogue") "D" else "N"
            val tag = if (includeRiskMarker && seg.risk) "[$baseTag?]" else "[$baseTag]"
            val compact = seg.sourceText.replace("\n", " ").trim()
            "$numericId $tag $compact"
        }
    }

    private fun pushRecent(queue: ArrayDeque<String>, speakerId: String) {
        if (!speakerId.startsWith("c")) return
        queue.remove(speakerId)
        queue.addFirst(speakerId)
        while (queue.size > 12) queue.removeLast()
    }
}
