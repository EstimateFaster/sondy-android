package sondy.fasite.bluebridge.coreengine

import kotlinx.serialization.Serializable

/**
 * Per-book persistent character registry with deterministic voice locking,
 * protagonist distinctness, explicit `alias_of` merge with redirect history,
 * manual voice override (highest priority), and 1200-char candidate prompt block.
 *
 * Faithfully ported from Sondy Engine Lab `registry.py`.
 */
@Serializable
data class CharacterRecord(
    val stableId: String,
    val canonicalName: String,
    val gender: String = "unknown", // male | female | unknown
    val importance: String = "minor", // protagonist | supporting | minor
    val note: String = "",
    val voiceCategory: String,
    val providerVoiceId: String,
    val speed: Float? = null,
    val locked: Boolean = true,
    val manualOverride: Boolean = false,
    val firstSeenChapter: Int? = null,
    val lastSeenChapter: Int? = null,
    val version: Int = 1,
    val mergedInto: String? = null,
    val allocationReason: String = "",
    val aliases: List<String> = emptyList(),
)

@Serializable
data class CharacterMergeRecord(
    val fromId: String,
    val intoId: String,
    val reason: String,
    val createdAtMs: Long,
)

@Serializable
data class RegistrySnapshot(
    val nextCharNumber: Int = 1,
    val characters: List<CharacterRecord> = emptyList(),
    val merges: List<CharacterMergeRecord> = emptyList(),
)

class CharacterRegistry(initialSnapshot: RegistrySnapshot = RegistrySnapshot()) {

    private val lock = Any()
    private var nextCharNumber: Int = initialSnapshot.nextCharNumber.coerceAtLeast(1)
    private val characters = LinkedHashMap<String, CharacterRecord>()
    private val aliasOwners = LinkedHashMap<String, String>() // alias -> stableId
    private val tmpMap = LinkedHashMap<String, String>() // tmpId -> stableId
    private val merges = mutableListOf<CharacterMergeRecord>()

    init {
        for (c in initialSnapshot.characters) {
            characters[c.stableId] = c
            val num = parseStableNum(c.stableId)
            if (num >= nextCharNumber) nextCharNumber = num + 1
            if (c.mergedInto == null) {
                for (a in c.aliases) {
                    aliasOwners.putIfAbsent(a, c.stableId)
                }
            }
        }
        merges.addAll(initialSnapshot.merges)
    }

    fun exportSnapshot(): RegistrySnapshot = synchronized(lock) {
        RegistrySnapshot(
            nextCharNumber = nextCharNumber,
            characters = characters.values.toList(),
            merges = merges.toList(),
        )
    }

    fun knownIds(): Set<String> = synchronized(lock) {
        characters.values.filter { it.mergedInto == null }.map { it.stableId }.toSet()
    }

    fun knownNames(): Set<String> = synchronized(lock) {
        val out = LinkedHashSet<String>()
        for (c in characters.values) {
            if (c.mergedInto == null) {
                out += c.stableId
                out += c.canonicalName
                out.addAll(c.aliases)
            }
        }
        out
    }

    fun listCharacters(): List<CharacterRecord> = synchronized(lock) {
        characters.values
            .filter { it.mergedInto == null }
            .sortedBy { parseStableNum(it.stableId) }
    }

    fun get(token: String?): CharacterRecord? = synchronized(lock) {
        val resolved = resolveLocked(token) ?: return null
        characters[resolved]
    }

    fun resolve(token: String?): String? = synchronized(lock) {
        resolveLocked(token)
    }

    fun clearChunkTmpIds() = synchronized(lock) {
        tmpMap.clear()
    }

    fun registerNew(
        tmpId: String?,
        name: String,
        gender: String?,
        importance: String?,
        voiceCategory: String?,
        aliases: List<String> = emptyList(),
        aliasOf: String? = null,
        chapterIndex: Int? = null,
        note: String? = null,
    ): String = synchronized(lock) {
        val canonical = sanitizeName(name)
        require(canonical.isNotEmpty()) { "Character name cannot be blank" }
        val cleanAliases = aliases.map { sanitizeName(it) }.filter { it.isNotEmpty() && it != canonical }.distinct()
        val normGender = normGender(gender)
        val normImp = normImportance(importance)
        val normTmp = tmpId?.let { ProtocolV1.canonicalTmpId(it) ?: it.trim().takeIf(String::isNotEmpty) }
        val normAliasOf = aliasOf?.trim()?.takeIf { it.isNotEmpty() && it != "-" }

        val existing = lookupByCanonicalNameLocked(canonical)
        val into = normAliasOf?.let { resolveLocked(it) }

        if (existing != null) {
            val target = if (into != null && into != existing) {
                mergeLocked(existing, into, reason = "alias_of:$normAliasOf")
                attachAliasesLocked(into, listOf(canonical) + cleanAliases, chapterIndex)
                into
            } else {
                updateExistingLocked(existing, normGender, normImp, note, chapterIndex, cleanAliases)
                existing
            }
            if (normTmp != null) tmpMap[normTmp] = target
            return target
        }

        if (into != null) {
            attachAliasesLocked(into, listOf(canonical) + cleanAliases, chapterIndex)
            if (normTmp != null) tmpMap[normTmp] = into
            return into
        }

        // Brand-new character (ambiguous alias without explicit alias_of is NEVER auto-merged)
        val (category, voiceId, speed, reason) = chooseVoiceLocked(normGender, normImp, voiceCategory)
        val stableId = "c%03d".format(nextCharNumber++)
        val rec = CharacterRecord(
            stableId = stableId,
            canonicalName = canonical,
            gender = normGender,
            importance = normImp,
            note = note?.trim().orEmpty(),
            voiceCategory = category,
            providerVoiceId = voiceId,
            speed = speed,
            locked = true,
            manualOverride = false,
            firstSeenChapter = chapterIndex,
            lastSeenChapter = chapterIndex,
            version = 1,
            mergedInto = null,
            allocationReason = reason,
            aliases = emptyList(),
        )
        characters[stableId] = rec
        addNonConflictingAliasesLocked(stableId, cleanAliases)
        if (normTmp != null) tmpMap[normTmp] = stableId
        stableId
    }

    fun addAliases(token: String, aliases: List<String>) = synchronized(lock) {
        val target = resolveLocked(token) ?: throw NoSuchElementException("Unknown character: $token")
        val clean = aliases.map { sanitizeName(it) }.filter { it.isNotEmpty() }.distinct()
        if (clean.isEmpty()) return
        val before = characters[target]?.aliases.orEmpty()
        addNonConflictingAliasesLocked(target, clean)
        val after = characters[target]?.aliases.orEmpty()
        if (after != before) {
            val cur = characters[target]!!
            characters[target] = cur.copy(version = cur.version + 1)
        }
    }

    /**
     * Manual user voice override (highest priority). Also supports arbitrary custom TTS voice IDs
     * when [customVoiceId] is specified.
     */
    fun bindVoice(
        token: String,
        category: String,
        customVoiceId: String? = null,
        customSpeed: Float? = null,
    ): CharacterRecord = synchronized(lock) {
        val target = resolveLocked(token) ?: throw NoSuchElementException("Unknown character: $token")
        val cur = characters[target]!!
        val (resolvedCat, resolvedVoiceId, resolvedSpeed) = if (customVoiceId != null) {
            Triple(category.ifBlank { "custom" }, customVoiceId, customSpeed)
        } else {
            val trimmed = category.trim()
            val canonical = VoicePool.canonicalCategory(trimmed)
                ?: throw IllegalArgumentException("Unknown voice category: $trimmed")
            require(canonical != VoicePool.NARRATOR_CATEGORY) { "Narrator category cannot be bound to a character" }
            Triple(canonical, VoicePool.voiceIdFor(canonical), VoicePool.speedFor(canonical))
        }
        val updated = cur.copy(
            voiceCategory = resolvedCat,
            providerVoiceId = resolvedVoiceId,
            speed = resolvedSpeed,
            locked = true,
            manualOverride = true,
            allocationReason = "manual_override:$resolvedCat (previous:${cur.voiceCategory})",
            version = cur.version + 1,
        )
        characters[target] = updated
        updated
    }

    fun merge(fromToken: String, intoToken: String, reason: String = "manual_merge"): String = synchronized(lock) {
        val source = resolveLocked(fromToken) ?: throw NoSuchElementException("Unknown source: $fromToken")
        val target = resolveLocked(intoToken) ?: throw NoSuchElementException("Unknown target: $intoToken")
        if (source == target) return target
        mergeLocked(source, target, reason)
    }

    fun touch(token: String, chapterIndex: Int): String? = synchronized(lock) {
        val target = resolveLocked(token) ?: return null
        val cur = characters[target] ?: return null
        val nextLast = if (cur.lastSeenChapter == null) chapterIndex else maxOf(cur.lastSeenChapter, chapterIndex)
        val nextFirst = if (cur.firstSeenChapter == null) chapterIndex else minOf(cur.firstSeenChapter, chapterIndex)
        if (nextLast != cur.lastSeenChapter || nextFirst != cur.firstSeenChapter) {
            characters[target] = cur.copy(
                firstSeenChapter = nextFirst,
                lastSeenChapter = nextLast,
                version = cur.version + 1,
            )
        }
        target
    }

    /**
     * Builds the deterministic candidate registry block for the sparse-annotation prompt,
     * never cutting mid-line and capping total code points to [budgetChars] (default 1200).
     *
     * Priority order:
     * (a) name/alias hits in current chunk text,
     * (b) protagonists,
     * (c) recently active characters,
     * (d) remaining characters by importance & stableId.
     */
    fun promptBlock(
        budgetChars: Int = 1200,
        recentIds: List<String> = emptyList(),
        chunkText: String = "",
    ): String = synchronized(lock) {
        if (budgetChars <= 0) return ""
        val active = characters.values.filter { it.mergedInto == null }
        if (active.isEmpty()) {
            val empty = "（角色表为空）"
            return if (empty.length <= budgetChars) empty else "…".take(budgetChars)
        }

        val byId = active.associateBy { it.stableId }
        val ordered = LinkedHashSet<String>()

        // (a) Name/alias hits present in chunkText
        if (chunkText.isNotEmpty()) {
            for (c in active.sortedBy { parseStableNum(it.stableId) }) {
                if (chunkText.contains(c.canonicalName) || c.aliases.any { it.length >= 2 && chunkText.contains(it) }) {
                    ordered += c.stableId
                }
            }
        }
        // (b) Protagonists
        active.filter { it.importance == "protagonist" }
            .sortedBy { parseStableNum(it.stableId) }
            .forEach { ordered += it.stableId }
        // (c) Recent IDs
        for (tok in recentIds) {
            val resolved = resolveLocked(tok)
            if (resolved != null && resolved in byId) ordered += resolved
        }
        // (d) Remaining by importance & stableId
        active.sortedWith(
            compareBy<CharacterRecord>({ importanceRank(it.importance) }, { parseStableNum(it.stableId) }),
        ).forEach { ordered += it.stableId }

        val lines = ordered.map { sid ->
            val r = byId[sid]!!
            val aliasStr = if (r.aliases.isEmpty()) "-" else r.aliases.joinToString(",")
            val noteStr = r.note.ifBlank { "-" }
            "${r.stableId} ${r.canonicalName} ${r.gender} ${r.importance} 别名:$aliasStr 音色:${r.voiceCategory} 备注:$noteStr"
        }

        val out = mutableListOf<String>()
        for ((idx, line) in lines.withIndex()) {
            val trial = if (idx + 1 < lines.size) out + line + "…" else out + line
            if (trial.joinToString("\n").length <= budgetChars) {
                out += line
            } else {
                break
            }
        }
        if (out.size < lines.size) {
            while (out.isNotEmpty() && (out + "…").joinToString("\n").length > budgetChars) {
                out.removeAt(out.lastIndex)
            }
            return if (out.isEmpty()) "…".take(budgetChars) else (out + "…").joinToString("\n")
        }
        return out.joinToString("\n")
    }

    // -- internals (all called under `synchronized(lock)`) --------------------

    private fun followLocked(id: String): String? {
        var cur: String? = id
        val visited = HashSet<String>()
        while (cur != null) {
            val rec = characters[cur] ?: return null
            if (rec.mergedInto == null) return cur
            if (!visited.add(cur)) return cur
            cur = rec.mergedInto
        }
        return null
    }

    private fun resolveLocked(token: String?): String? {
        val raw = token?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        ProtocolV1.canonicalStableId(raw)?.let { sid ->
            if (sid in characters) return followLocked(sid)
        }
        ProtocolV1.canonicalTmpId(raw)?.let { tid ->
            tmpMap[tid]?.let { return followLocked(it) }
        }
        tmpMap[raw]?.let { return followLocked(it) }
        lookupByCanonicalNameLocked(raw)?.let { return it }
        aliasOwners[raw]?.let { return followLocked(it) }
        return null
    }

    private fun lookupByCanonicalNameLocked(canonical: String): String? {
        val direct = characters.values.firstOrNull { it.canonicalName == canonical } ?: return null
        return followLocked(direct.stableId)
    }

    private fun updateExistingLocked(
        stableId: String,
        gender: String,
        importance: String,
        note: String?,
        chapterIndex: Int?,
        aliases: List<String>,
    ) {
        val cur = characters[stableId] ?: return
        val nextGender = if (cur.gender == "unknown" && gender != "unknown") gender else cur.gender
        val nextImp = if (importanceRank(importance) < importanceRank(cur.importance)) importance else cur.importance
        val nextNote = if (!note.isNullOrBlank() && note.trim() != cur.note) note.trim() else cur.note
        val nextFirst = when {
            chapterIndex == null -> cur.firstSeenChapter
            cur.firstSeenChapter == null -> chapterIndex
            else -> minOf(cur.firstSeenChapter, chapterIndex)
        }
        val nextLast = when {
            chapterIndex == null -> cur.lastSeenChapter
            cur.lastSeenChapter == null -> chapterIndex
            else -> maxOf(cur.lastSeenChapter, chapterIndex)
        }
        val reason = if (nextImp == "protagonist" && cur.importance != "protagonist") {
            "${cur.allocationReason};importance_upgrade_no_revoice"
        } else {
            cur.allocationReason
        }
        characters[stableId] = cur.copy(
            gender = nextGender,
            importance = nextImp,
            note = nextNote,
            firstSeenChapter = nextFirst,
            lastSeenChapter = nextLast,
            allocationReason = reason,
            version = cur.version + 1,
        )
        addNonConflictingAliasesLocked(stableId, aliases)
    }

    private fun attachAliasesLocked(stableId: String, names: List<String>, chapterIndex: Int?) {
        addNonConflictingAliasesLocked(stableId, names)
        val cur = characters[stableId] ?: return
        val nextLast = if (chapterIndex != null) {
            cur.lastSeenChapter?.let { maxOf(it, chapterIndex) } ?: chapterIndex
        } else {
            cur.lastSeenChapter
        }
        characters[stableId] = cur.copy(lastSeenChapter = nextLast, version = cur.version + 1)
    }

    private fun addNonConflictingAliasesLocked(stableId: String, aliases: List<String>) {
        val cur = characters[stableId] ?: return
        val updatedAliases = cur.aliases.toMutableList()
        for (alias in aliases) {
            if (alias.isEmpty() || alias == cur.canonicalName || alias in updatedAliases) continue
            val canonicalOwner = lookupByCanonicalNameLocked(alias)
            if (canonicalOwner != null && canonicalOwner != stableId) continue
            val existingOwner = aliasOwners[alias]?.let { followLocked(it) }
            if (existingOwner != null && existingOwner != stableId) continue
            aliasOwners[alias] = stableId
            updatedAliases += alias
        }
        if (updatedAliases.size != cur.aliases.size) {
            characters[stableId] = cur.copy(aliases = updatedAliases)
        }
    }

    private fun mergeLocked(fromId: String, intoId: String, reason: String): String {
        val source = followLocked(fromId) ?: return intoId
        val target = followLocked(intoId) ?: return source
        if (source == target) return target

        val srcRec = characters[source] ?: return target
        characters[source] = srcRec.copy(mergedInto = target, version = srcRec.version + 1)
        addNonConflictingAliasesLocked(target, listOf(srcRec.canonicalName) + srcRec.aliases)
        for ((a, owner) in aliasOwners.entries.toList()) {
            if (owner == source) aliasOwners[a] = target
        }
        for ((t, owner) in tmpMap.entries.toList()) {
            if (owner == source) tmpMap[t] = target
        }
        val tgtRec = characters[target]!!
        characters[target] = tgtRec.copy(version = tgtRec.version + 1)
        merges += CharacterMergeRecord(source, target, reason, System.currentTimeMillis())
        return target
    }

    private data class VoiceChoice(val category: String, val voiceId: String, val speed: Float?, val reason: String)

    private fun chooseVoiceLocked(gender: String, importance: String, requested: String?): VoiceChoice {
        val raw = requested?.trim().orEmpty()
        val canonical = if (raw.matches(Regex("[a-z0-9_]{1,64}"))) VoicePool.canonicalCategory(raw) else null
        val usable = canonical != null && canonical != VoicePool.NARRATOR_CATEGORY
        val base = if (usable) canonical!! else VoicePool.fallbackCategory(gender, importance)
        var reason = if (usable) "llm_category:$base" else "fallback_invalid_category:${raw.ifEmpty { "<empty>" }}"

        val active = characters.values.filter { it.mergedInto == null }
        val protagCats = active.filter { it.importance == "protagonist" && it.locked }.map { it.voiceCategory }.toSet()
        val protagVids = active.filter { it.importance == "protagonist" && it.locked }.map { it.providerVoiceId }.toSet()

        val baseVid = VoicePool.voiceIdFor(base)
        if (importance == "protagonist" && (base in protagCats || baseVid in protagVids)) {
            val distinct = pickDistinctProtagonistVoice(gender, importance, protagCats, protagVids)
            if (distinct != null) {
                return VoiceChoice(
                    category = distinct,
                    voiceId = VoicePool.voiceIdFor(distinct),
                    speed = VoicePool.speedFor(distinct),
                    reason = "protagonist_distinctness:$base->${distinct}",
                )
            }
            reason = "pool_exhausted_reuse:$base"
        }
        return VoiceChoice(base, baseVid, VoicePool.speedFor(base), reason)
    }

    private fun pickDistinctProtagonistVoice(
        gender: String,
        importance: String,
        protagCats: Set<String>,
        protagVids: Set<String>,
    ): String? {
        val candidates = LinkedHashSet<String>()
        candidates += VoicePool.fallbackCategory(gender, importance)
        if (gender == "male" || gender == "female") {
            VoicePool.CHARACTER_CATEGORIES.filter { it.gender == gender && it.tier == "protagonist" }
                .forEach { candidates += it.category }
            VoicePool.CHARACTER_CATEGORIES.filter { it.gender == gender }
                .forEach { candidates += it.category }
        } else {
            VoicePool.CHARACTER_CATEGORIES.forEach { candidates += it.category }
        }
        return candidates.firstOrNull { cat ->
            cat !in protagCats && VoicePool.voiceIdFor(cat) !in protagVids
        }
    }

    companion object {
        private fun sanitizeName(raw: String): String =
            raw.trim().replace(Regex("[\\r\\n\\t|]+"), " ").replace(Regex("\\s+"), " ").trim().take(60)

        private fun normGender(raw: String?): String = when (raw?.trim()?.lowercase()) {
            "male", "m", "男" -> "male"
            "female", "f", "女" -> "female"
            else -> "unknown"
        }

        private fun normImportance(raw: String?): String = when (raw?.trim()?.lowercase()) {
            "protagonist", "lead", "main", "主角" -> "protagonist"
            "supporting", "secondary", "配角" -> "supporting"
            else -> "minor"
        }

        private fun importanceRank(imp: String): Int = when (imp) {
            "protagonist" -> 0
            "supporting" -> 1
            else -> 2
        }

        private fun parseStableNum(stableId: String): Int =
            stableId.removePrefix("c").toIntOrNull() ?: Int.MAX_VALUE
    }
}
