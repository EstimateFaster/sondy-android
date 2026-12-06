package sondy.fasite.bluebridge.coreengine

/**
 * Deterministic Unicode code-point <-> UTF-16 code-unit coordinate conversions.
 *
 * All script IR spans are half-open [start, end) Unicode code-point offsets on
 * LF-normalized, leading-BOM-stripped text. Kotlin String indices are UTF-16
 * code units; always convert through CharMap before slicing or validating spans.
 */
object CharMap {

    /** Total Unicode code points in [text]. */
    fun cpLen(text: String): Int = text.codePointCount(0, text.length)

    /** UTF-16 length (matches Kotlin String.length). */
    fun utf16Len(text: String): Int = text.length

    /**
     * Converts a half-open code-point index [cpIndex] in `0..cpLen(text)` to a
     * UTF-16 index in `0..text.length`.
     */
    fun utf16Offset(text: String, cpIndex: Int): Int {
        val total = cpLen(text)
        require(cpIndex in 0..total) {
            "cpIndex $cpIndex out of range 0..$total"
        }
        return text.offsetByCodePoints(0, cpIndex)
    }

    /**
     * Converts a UTF-16 index [utf16Index] in `0..text.length` to a code-point
     * index in `0..cpLen(text)`.
     *
     * Throws [IllegalArgumentException] if [utf16Index] points at the low
     * surrogate of a surrogate pair (never cuts inside an astral code point).
     */
    fun cpOffset(text: String, utf16Index: Int): Int {
        require(utf16Index in 0..text.length) {
            "utf16Index $utf16Index out of range 0..${text.length}"
        }
        if (utf16Index > 0 && utf16Index < text.length &&
            Character.isLowSurrogate(text[utf16Index]) &&
            Character.isHighSurrogate(text[utf16Index - 1])
        ) {
            throw IllegalArgumentException(
                "utf16Index $utf16Index splits a surrogate pair",
            )
        }
        return text.codePointCount(0, utf16Index)
    }

    /**
     * Returns the Unicode scalar value at [cpIndex] in `0 until cpLen(text)`.
     */
    fun codePointAtCp(text: String, cpIndex: Int): Int {
        val utf16 = utf16Offset(text, cpIndex)
        require(utf16 < text.length) { "cpIndex $cpIndex is at end of string" }
        return text.codePointAt(utf16)
    }

    /**
     * Slices [text] by half-open code-point span `[cpStart, cpEnd)`.
     */
    fun cpSubstring(text: String, cpStart: Int, cpEnd: Int): String {
        require(cpStart <= cpEnd) { "Invalid cp span [$cpStart, $cpEnd)" }
        val uStart = utf16Offset(text, cpStart)
        val uEnd = utf16Offset(text, cpEnd)
        return text.substring(uStart, uEnd)
    }

    /**
     * Precomputed O(1) lookup table for a single text buffer (fast for large chapters).
     */
    class Table(val text: String) {
        private val cpToUtf16: IntArray

        init {
            val count = text.codePointCount(0, text.length)
            val arr = IntArray(count + 1)
            var u = 0
            var cp = 0
            while (u < text.length) {
                arr[cp++] = u
                u += Character.charCount(text.codePointAt(u))
            }
            arr[cp] = text.length
            cpToUtf16 = arr
        }

        val cpLength: Int get() = cpToUtf16.size - 1

        fun toUtf16(cpIndex: Int): Int {
            require(cpIndex in 0..cpLength) { "cpIndex $cpIndex out of range 0..$cpLength" }
            return cpToUtf16[cpIndex]
        }

        fun toCp(utf16Index: Int): Int {
            require(utf16Index in 0..text.length) { "utf16Index $utf16Index out of range 0..${text.length}" }
            val idx = cpToUtf16.binarySearch(utf16Index)
            if (idx < 0) {
                throw IllegalArgumentException("utf16Index $utf16Index splits a surrogate pair")
            }
            return idx
        }

        fun slice(cpStart: Int, cpEnd: Int): String {
            require(cpStart in 0..cpEnd && cpEnd <= cpLength) {
                "Invalid cp span [$cpStart, $cpEnd) for cpLength $cpLength"
            }
            return text.substring(cpToUtf16[cpStart], cpToUtf16[cpEnd])
        }
    }
}
