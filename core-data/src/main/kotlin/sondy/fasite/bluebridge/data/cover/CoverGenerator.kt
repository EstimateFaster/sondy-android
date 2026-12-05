package sondy.fasite.bluebridge.data.cover

/**
 * Exact 1:1 port of Prototype 0.10.0 procedural book cover engine (js/ui.js).
 * 12 Resonance editorial palettes × 8 typographic layouts with deterministic FNV-1a hash.
 */
data class CoverPalette(
    val id: String,
    val bgHex: Long,
    val inkHex: Long,
    val label: String,
)

enum class CoverLayout(val id: String) {
    CENTER("center"),
    TOP("top"),
    BOTTOM("bottom"),
    LEFT("left"),
    VERTICAL("vertical"),
    FRAME("frame"),
    BAND("band"),
    SEAL("seal"),
    ;

    companion object {
        fun fromId(id: String?): CoverLayout = entries.firstOrNull { it.id == id } ?: CENTER
    }
}

data class CoverSpec(
    val paletteId: String,
    val layoutId: String,
    val salt: Int = 0,
    val imagePath: String? = null,
) {
    val palette: CoverPalette get() = CoverGenerator.paletteById(paletteId)
    val layout: CoverLayout get() = CoverLayout.fromId(layoutId)
}

object CoverGenerator {

    val palettes: List<CoverPalette> = listOf(
        CoverPalette("pine", 0xFF2F463A, 0xFFEFE7D6, "松林"),
        CoverPalette("clay", 0xFFA9583D, 0xFFF7EDDF, "陶土"),
        CoverPalette("indigo", 0xFF303B55, 0xFFECE6D8, "靛夜"),
        CoverPalette("ochre", 0xFFC9A163, 0xFF2A2118, "麦黄"),
        CoverPalette("paper", 0xFFE6DCC8, 0xFF2C251C, "素纸"),
        CoverPalette("plum", 0xFF57303B, 0xFFF0E4DB, "梅影"),
        CoverPalette("slate", 0xFF3D4A49, 0xFFE8E2D4, "青岩"),
        CoverPalette("sand", 0xFFD5C09F, 0xFF33281D, "沙原"),
        CoverPalette("charcoal", 0xFF28241F, 0xFFEEE6D7, "墨炭"),
        CoverPalette("rose", 0xFFC48D81, 0xFF2C1F1C, "旧蔷薇"),
        CoverPalette("moss", 0xFF6F7A52, 0xFFF0EDE0, "苔痕"),
        CoverPalette("ink", 0xFF1F2B33, 0xFFE6E0D2, "深水"),
    )

    fun paletteById(id: String?): CoverPalette =
        palettes.firstOrNull { it.id == id } ?: palettes.first()

    fun fnv1aHash(str: String): Long {
        var h = 2166136261L.toInt()
        for (ch in str) {
            h = h xor ch.code
            h *= 16777619
        }
        return kotlin.math.abs(h.toLong())
    }

    fun pickCover(seed: String, salt: Int = 0): CoverSpec {
        val hv = fnv1aHash("$seed·$salt")
        val palette = palettes[(hv % palettes.size).toInt()]
        val layout = CoverLayout.entries[((hv / 7L) % CoverLayout.entries.size).toInt()]
        return CoverSpec(
            paletteId = palette.id,
            layoutId = layout.id,
            salt = salt,
            imagePath = null,
        )
    }

    fun randomize(seed: String, current: CoverSpec): CoverSpec {
        var nextSalt = current.salt + 1
        var next = pickCover(seed, nextSalt)
        if (next.paletteId == current.paletteId && next.layoutId == current.layoutId) {
            nextSalt += 1
            next = pickCover(seed, nextSalt)
        }
        return next
    }
}
