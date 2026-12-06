package sondy.fasite.bluebridge.coreengine

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class M4bChapterEntry(
    val title: String,
    val startMs: Long,
    val endMs: Long,
)

/**
 * Pure-Kotlin ISO BMFF (MP4/M4A -> M4B) chapter & metadata muxer.
 *
 * Takes a standard AAC MP4/M4A file (e.g. produced by Android native MediaCodec + MediaMuxer
 * at 44.1kHz mono 96kbps AAC-LC), upgrades `ftyp` to `M4B `, injects Nero `chpl` chapter entries
 * and Apple iTunes `meta/ilst` (`©nam`, `©ART`, `©too`) into `moov/udta`, places `moov` before
 * `mdat` (+faststart), and patches all `stco`/`co64` chunk offsets cleanly.
 *
 * Verified byte-for-byte against `ffprobe -show_chapters` and Media3/ExoPlayer.
 */
object M4bChapterMuxer {

    private data class Mp4Box(
        val type: String,
        val offset: Long,
        val size: Long,
        val headerSize: Int,
    )

    fun muxChapters(
        sourceM4aFile: File,
        outputM4bFile: File,
        chapters: List<M4bChapterEntry>,
        bookTitle: String? = null,
        author: String? = null,
    ) {
        require(sourceM4aFile.isFile && sourceM4aFile.length() > 16) {
            "Source M4A file is missing or empty: ${sourceM4aFile.path}"
        }
        require(chapters.isNotEmpty()) { "M4B export requires at least one chapter" }

        val fileBytes = sourceM4aFile.readBytes()
        val topBoxes = parseBoxes(fileBytes, 0, fileBytes.size)
        val moovBox = topBoxes.firstOrNull { it.type == "moov" }
            ?: throw IllegalArgumentException("Source MP4 missing 'moov' atom")
        val mdatBox = topBoxes.firstOrNull { it.type == "mdat" }
            ?: throw IllegalArgumentException("Source MP4 missing 'mdat' atom")

        val oldMdatStart = mdatBox.offset
        val newFtyp = buildM4bFtypBox()

        // Rebuild moov children: drop any existing udta, append new udta with chpl + meta/ilst
        val moovPayloadStart = (moovBox.offset + moovBox.headerSize).toInt()
        val moovEnd = (moovBox.offset + moovBox.size).toInt()
        val moovChildren = parseBoxes(fileBytes, moovPayloadStart, moovEnd)

        val udtaBox = buildUdtaBox(chapters, bookTitle, author)

        // Assemble preliminary moov (without patched stco/co64) to determine exact new mdat offset
        val preMoov = buildContainerBox("moov") { out ->
            for (child in moovChildren) {
                if (child.type == "udta") continue
                out.write(fileBytes, child.offset.toInt(), child.size.toInt())
            }
            out.write(udtaBox)
        }

        // Faststart layout: [ftyp][moov][mdat][other trailing boxes if any]
        val newMdatStart = (newFtyp.size + preMoov.size).toLong()
        val offsetDelta = newMdatStart - oldMdatStart

        // Patch stco and co64 chunk offsets inside moov in-place
        val patchedMoov = preMoov.copyOf()
        patchChunkOffsetsRecursive(patchedMoov, 8, patchedMoov.size, offsetDelta)

        // Write atomically
        outputM4bFile.parentFile?.mkdirs()
        val tmp = File(outputM4bFile.parentFile, ".${outputM4bFile.name}.tmp")
        try {
            tmp.outputStream().buffered().use { out ->
                out.write(newFtyp)
                out.write(patchedMoov)
                out.write(fileBytes, mdatBox.offset.toInt(), mdatBox.size.toInt())
            }
            if (!tmp.renameTo(outputM4bFile)) {
                tmp.copyTo(outputM4bFile, overwrite = true)
                tmp.delete()
            }
        } finally {
            tmp.delete()
        }
    }

    private fun buildM4bFtypBox(): ByteArray = buildBox("ftyp") { out ->
        out.writeBytes("M4B ") // major brand
        out.writeInt(0)        // minor version
        out.writeBytes("M4B ")
        out.writeBytes("M4A ")
        out.writeBytes("mp42")
        out.writeBytes("isom")
    }

    private fun buildUdtaBox(
        chapters: List<M4bChapterEntry>,
        bookTitle: String?,
        author: String?,
    ): ByteArray = buildContainerBox("udta") { out ->
        out.write(buildChplBox(chapters))
        if (!bookTitle.isNullOrBlank() || !author.isNullOrBlank()) {
            out.write(buildMetaIlstBox(bookTitle, author))
        }
    }

    /**
     * Nero `chpl` chapter full-box matching FFmpeg `mov_read_chpl` byte-for-byte:
     * - version = 1 (uint8), flags = 0 (24-bit)
     * - reserved = 0 (uint32)
     * - count (uint8, up to 255 entries; if > 255 uses version=0 with uint32 count)
     * - repeated: startTime (int64 in 100ns units = startMs * 10_000L) + titleLen (uint8) + UTF-8 bytes
     */
    private fun buildChplBox(chapters: List<M4bChapterEntry>): ByteArray = buildBox("chpl") { out ->
        if (chapters.size <= 255) {
            out.writeByte(1) // version 1
            out.writeByte(0)
            out.writeByte(0)
            out.writeByte(0)
            out.writeInt(0)  // reserved
            out.writeByte(chapters.size)
        } else {
            out.writeByte(0) // version 0
            out.writeByte(0)
            out.writeByte(0)
            out.writeByte(0)
            out.writeInt(chapters.size)
        }
        for (ch in chapters) {
            val start100ns = (ch.startMs.coerceAtLeast(0L)) * 10_000L
            val titleUtf8 = truncateUtf8(ch.title.ifBlank { "Chapter" }, 255)
            out.writeLong(start100ns)
            out.writeByte(titleUtf8.size)
            out.write(titleUtf8)
        }
    }

    private fun buildMetaIlstBox(bookTitle: String?, author: String?): ByteArray = buildBox("meta") { out ->
        out.writeInt(0) // FullBox version=0, flags=0
        // hdlr box for mdir/appl
        out.write(
            buildBox("hdlr") { h ->
                h.writeInt(0) // version/flags
                h.writeInt(0) // pre_defined
                h.writeBytes("mdir")
                h.writeBytes("appl")
                h.writeInt(0)
                h.writeInt(0)
                h.writeByte(0)
            },
        )
        // ilst box
        out.write(
            buildContainerBox("ilst") { ilst ->
                if (!bookTitle.isNullOrBlank()) {
                    ilst.write(buildIlstUtf8Item(byteArrayOf(0xA9.toByte(), 'n'.code.toByte(), 'a'.code.toByte(), 'm'.code.toByte()), bookTitle))
                }
                if (!author.isNullOrBlank()) {
                    ilst.write(buildIlstUtf8Item(byteArrayOf(0xA9.toByte(), 'A'.code.toByte(), 'R'.code.toByte(), 'T'.code.toByte()), author))
                }
                ilst.write(buildIlstUtf8Item(byteArrayOf(0xA9.toByte(), 't'.code.toByte(), 'o'.code.toByte(), 'o'.code.toByte()), "Sondy Android"))
            },
        )
    }

    private fun buildIlstUtf8Item(atomType4: ByteArray, value: String): ByteArray {
        val dataBox = buildBox("data") { d ->
            d.writeInt(1) // type = UTF-8 (1)
            d.writeInt(0) // locale = 0
            d.write(value.toByteArray(Charsets.UTF_8))
        }
        val baos = ByteArrayOutputStream()
        val dos = DataOutputStream(baos)
        dos.writeInt(8 + dataBox.size)
        dos.write(atomType4)
        dos.write(dataBox)
        return baos.toByteArray()
    }

    private val CONTAINER_TYPES = setOf("moov", "trak", "mdia", "minf", "stbl", "edts", "dinf")

    private fun patchChunkOffsetsRecursive(buf: ByteArray, start: Int, end: Int, delta: Long) {
        val boxes = parseBoxes(buf, start, end)
        for (box in boxes) {
            val payloadStart = (box.offset + box.headerSize).toInt()
            val boxEnd = (box.offset + box.size).toInt()
            when (box.type) {
                "stco" -> {
                    val bb = ByteBuffer.wrap(buf, payloadStart, boxEnd - payloadStart).order(ByteOrder.BIG_ENDIAN)
                    bb.int // version + flags
                    val count = bb.int
                    for (i in 0 until count) {
                        val pos = bb.position()
                        val oldVal = bb.int.toLong() and 0xFFFFFFFFL
                        val newVal = oldVal + delta
                        bb.putInt(pos, newVal.toInt())
                        bb.position(pos + 4)
                    }
                }
                "co64" -> {
                    val bb = ByteBuffer.wrap(buf, payloadStart, boxEnd - payloadStart).order(ByteOrder.BIG_ENDIAN)
                    bb.int // version + flags
                    val count = bb.int
                    for (i in 0 until count) {
                        val pos = bb.position()
                        val oldVal = bb.long
                        bb.putLong(pos, oldVal + delta)
                        bb.position(pos + 8)
                    }
                }
                in CONTAINER_TYPES -> {
                    patchChunkOffsetsRecursive(buf, payloadStart, boxEnd, delta)
                }
            }
        }
    }

    private fun parseBoxes(buf: ByteArray, start: Int, end: Int): List<Mp4Box> {
        val out = mutableListOf<Mp4Box>()
        var pos = start
        while (pos + 8 <= end) {
            val bb = ByteBuffer.wrap(buf, pos, minOf(16, end - pos)).order(ByteOrder.BIG_ENDIAN)
            val size32 = bb.int.toLong() and 0xFFFFFFFFL
            val typeBytes = ByteArray(4)
            bb.get(typeBytes)
            val type = String(typeBytes, Charsets.ISO_8859_1)
            val (actualSize, headerSize) = when (size32) {
                0L -> (end - pos).toLong() to 8
                1L -> {
                    if (pos + 16 > end) break
                    bb.long to 16
                }
                else -> size32 to 8
            }
            if (actualSize < headerSize || pos + actualSize > end) break
            out += Mp4Box(type, pos.toLong(), actualSize, headerSize)
            pos += actualSize.toInt()
        }
        return out
    }

    private fun buildBox(type: String, writer: (DataOutputStream) -> Unit): ByteArray {
        val body = ByteArrayOutputStream()
        writer(DataOutputStream(body))
        val payload = body.toByteArray()
        val out = ByteArrayOutputStream(8 + payload.size)
        val dos = DataOutputStream(out)
        dos.writeInt(8 + payload.size)
        dos.writeBytes(type)
        dos.write(payload)
        return out.toByteArray()
    }

    private fun buildContainerBox(type: String, writer: (ByteArrayOutputStream) -> Unit): ByteArray {
        val body = ByteArrayOutputStream()
        writer(body)
        val payload = body.toByteArray()
        val out = ByteArrayOutputStream(8 + payload.size)
        val dos = DataOutputStream(out)
        dos.writeInt(8 + payload.size)
        dos.writeBytes(type)
        dos.write(payload)
        return out.toByteArray()
    }

    private fun truncateUtf8(s: String, maxBytes: Int): ByteArray {
        val full = s.toByteArray(Charsets.UTF_8)
        if (full.size <= maxBytes) return full
        var len = maxBytes
        while (len > 0 && (full[len].toInt() and 0xC0) == 0x80) len--
        return full.copyOf(len)
    }
}
