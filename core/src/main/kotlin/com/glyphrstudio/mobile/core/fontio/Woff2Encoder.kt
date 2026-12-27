package com.glyphrstudio.mobile.core.fontio

import java.io.ByteArrayOutputStream

/**
 * Pure-Kotlin WOFF2 v1.0 encoder per W3C WOFF2 Recommendation and RFC 7932 (Brotli).
 *
 * Encodes SFNT fonts (TrueType / CFF / variable) into spec-valid WOFF2 containers using
 * untransformed raw table payloads (`transformVersion = 3` for `glyf`/`loca`, `0` otherwise)
 * wrapped in uncompressed RFC 7932 Brotli meta-blocks.
 */
object Woff2Encoder {

    private const val WOFF2_SIGNATURE = 0x774F4632 // "wOF2"
    private const val WOFF2_HEADER_SIZE = 48
    private const val SFNT_HEADER_SIZE = 12
    private const val SFNT_RECORD_SIZE = 16
    private const val MAX_BROTLI_BLOCK_BYTES = 16_777_216 // 2^24
    private const val UNKNOWN_TAG_FLAG = 63

    /** Standard 63 known table tags defined in W3C WOFF2 §5 (indices 0..62). */
    private val KNOWN_TAGS: List<String> = listOf(
        "cmap", "head", "hhea", "hmtx", "maxp", "name", "OS/2", "post",
        "cvt ", "fpgm", "glyf", "loca", "prep", "CFF ", "VORG", "EBDT",
        "EBLC", "gasp", "hdmx", "kern", "LTSH", "PCLT", "VDMX", "vhea",
        "vmtx", "BASE", "GDEF", "GPOS", "GSUB", "EBSC", "JSTF", "MATH",
        "CBDT", "CBLC", "COLR", "CPAL", "SVG ", "sbix", "acnt", "avar",
        "bdat", "bloc", "bsln", "cvar", "fdsc", "feat", "fmtx", "fvar",
        "gvar", "hsty", "just", "lcar", "mort", "morx", "opbd", "prop",
        "trak", "Zapf", "Silf", "Glat", "Gloc", "Feat", "Sill"
    )

    private val KNOWN_TAG_INDEX: Map<String, Int> =
        KNOWN_TAGS.withIndex().associate { (index, tag) -> tag to index }

    private data class SfntTable(
        val tag: String,
        val tagBytes: ByteArray,
        val offset: Int,
        val length: Int
    )

    /**
     * Encodes an SFNT font byte array into a valid WOFF2 v1.0 byte array.
     *
     * @throws IllegalArgumentException if [sfntBytes] is truncated or has invalid table bounds.
     */
    fun encodeWoff2(sfntBytes: ByteArray): ByteArray {
        require(sfntBytes.size >= SFNT_HEADER_SIZE) {
            "SFNT input too short (${sfntBytes.size} bytes); expected at least $SFNT_HEADER_SIZE bytes."
        }

        val flavor = readU32BE(sfntBytes, 0)
        val numTables = readU16BE(sfntBytes, 4)
        val tableDirEnd = SFNT_HEADER_SIZE.toLong() + numTables.toLong() * SFNT_RECORD_SIZE.toLong()
        require(numTables > 0 && tableDirEnd <= sfntBytes.size.toLong()) {
            "SFNT table directory out of bounds (numTables=$numTables, size=${sfntBytes.size})."
        }

        val tables = ArrayList<SfntTable>(numTables)
        for (i in 0 until numTables) {
            val recOff = SFNT_HEADER_SIZE + i * SFNT_RECORD_SIZE
            val tagBytes = sfntBytes.copyOfRange(recOff, recOff + 4)
            val tag = String(tagBytes, Charsets.ISO_8859_1)
            val offset = readU32BE(sfntBytes, recOff + 8)
            val length = readU32BE(sfntBytes, recOff + 12)
            require(offset >= 0L && length >= 0L && offset + length <= sfntBytes.size.toLong()) {
                "SFNT table '$tag' out of bounds (offset=$offset, length=$length, size=${sfntBytes.size})."
            }
            tables.add(
                SfntTable(
                    tag = tag,
                    tagBytes = tagBytes,
                    offset = offset.toInt(),
                    length = length.toInt()
                )
            )
        }

        // Compute totalSfntSize including 4-byte padding for every table.
        var totalSfntSize = SFNT_HEADER_SIZE.toLong() + numTables.toLong() * SFNT_RECORD_SIZE.toLong()
        val directoryStream = ByteArrayOutputStream()
        val rawPayloadStream = ByteArrayOutputStream()

        for (table in tables) {
            val knownIdx = KNOWN_TAG_INDEX[table.tag]
            val isGlyfOrLoca = table.tag == "glyf" || table.tag == "loca"
            val transformVersion = if (isGlyfOrLoca) 3 else 0
            val flagByte = ((knownIdx ?: UNKNOWN_TAG_FLAG) and 0x3F) or (transformVersion shl 6)

            directoryStream.write(flagByte)
            if (knownIdx == null) {
                directoryStream.write(table.tagBytes)
            }
            writeUIntBase128(directoryStream, table.length.toLong() and 0xFFFFFFFFL)

            // Concatenated payload in WOFF2 stream has NO inter-table padding.
            if (table.length > 0) {
                rawPayloadStream.write(sfntBytes, table.offset, table.length)
            }
            totalSfntSize += (table.length.toLong() + 3L) and 3L.inv()
        }

        require(totalSfntSize <= 0xFFFFFFFFL) {
            "SFNT payload exceeds WOFF2 32-bit totalSfntSize limit ($totalSfntSize)."
        }

        val directoryBytes = directoryStream.toByteArray()
        val rawPayload = rawPayloadStream.toByteArray()
        val compressedPayload = encodeBrotliUncompressed(rawPayload)

        val unpaddedLength = WOFF2_HEADER_SIZE.toLong() +
            directoryBytes.size.toLong() +
            compressedPayload.size.toLong()
        val totalLength = (unpaddedLength + 3L) and 3L.inv()
        require(totalLength <= 0xFFFFFFFFL) {
            "WOFF2 output exceeds 32-bit length limit ($totalLength)."
        }
        val paddingBytes = (totalLength - unpaddedLength).toInt()

        val out = ByteArrayOutputStream(totalLength.toInt())
        // 48-byte WOFF2 header
        writeU32BE(out, WOFF2_SIGNATURE.toLong() and 0xFFFFFFFFL) // signature
        writeU32BE(out, flavor)                                   // flavor
        writeU32BE(out, totalLength)                              // length
        writeU16BE(out, numTables)                                // numTables
        writeU16BE(out, 0)                                        // reserved
        writeU32BE(out, totalSfntSize)                            // totalSfntSize
        writeU32BE(out, compressedPayload.size.toLong())          // totalCompressedSize
        writeU16BE(out, 1)                                        // majorVersion
        writeU16BE(out, 0)                                        // minorVersion
        writeU32BE(out, 0L)                                       // metaOffset
        writeU32BE(out, 0L)                                       // metaLength
        writeU32BE(out, 0L)                                       // metaOrigLength
        writeU32BE(out, 0L)                                       // privOffset
        writeU32BE(out, 0L)                                       // privLength

        // Table directory + Brotli stream + 4-byte trailing padding
        out.write(directoryBytes)
        out.write(compressedPayload)
        repeat(paddingBytes) { out.write(0) }

        return out.toByteArray()
    }

    /**
     * Encodes arbitrary bytes into a valid RFC 7932 Brotli stream using uncompressed meta-blocks.
     * Payloads larger than 16 MiB are split into sequential chunks <= 16,777,216 bytes,
     * terminated by an empty last meta-block (`ISLAST=1, ISLASTEMPTY=1`).
     */
    internal fun encodeBrotliUncompressed(data: ByteArray): ByteArray {
        val bw = BrotliBitWriter()
        // WBITS = 16 encoded as single 0 bit (RFC 7932 §9.1)
        bw.writeBits(1, 0L)

        var offset = 0
        while (offset < data.size) {
            val chunkLen = minOf(MAX_BROTLI_BLOCK_BYTES, data.size - offset)
            val mlenMinus1 = chunkLen - 1
            val (mnibblesCode, mlenBits) = when {
                mlenMinus1 <= 0xFFFF -> 0 to 16
                mlenMinus1 <= 0xFFFFF -> 1 to 20
                else -> 2 to 24
            }

            bw.writeBits(1, 0L)                        // ISLAST = 0
            bw.writeBits(2, mnibblesCode.toLong())     // MNIBBLES (4, 5, or 6)
            bw.writeBits(mlenBits, mlenMinus1.toLong())// MLEN - 1
            bw.writeBits(1, 1L)                        // ISUNCOMPRESSED = 1
            bw.writeBytesAligned(data, offset, chunkLen)
            offset += chunkLen
        }

        // Empty last meta-block (RFC 7932 §9.2): ISLAST = 1, ISLASTEMPTY = 1
        bw.writeBits(1, 1L)
        bw.writeBits(1, 1L)
        return bw.toByteArray()
    }

    /** Writes an unsigned 32-bit value using WOFF2 UIntBase128 variable-length encoding. */
    internal fun writeUIntBase128(out: ByteArrayOutputStream, value: Long) {
        require(value in 0L..0xFFFFFFFFL) { "UIntBase128 value out of range: $value" }
        if (value == 0L) {
            out.write(0)
            return
        }
        val buf = IntArray(5)
        var v = value
        var count = 0
        while (v > 0L) {
            buf[count++] = (v and 0x7FL).toInt()
            v = v ushr 7
        }
        for (i in count - 1 downTo 0) {
            val b = if (i > 0) buf[i] or 0x80 else buf[i]
            out.write(b)
        }
    }

    private fun readU16BE(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 8) or
            (data[offset + 1].toInt() and 0xFF)

    private fun readU32BE(data: ByteArray, offset: Int): Long =
        ((data[offset].toLong() and 0xFFL) shl 24) or
            ((data[offset + 1].toLong() and 0xFFL) shl 16) or
            ((data[offset + 2].toLong() and 0xFFL) shl 8) or
            (data[offset + 3].toLong() and 0xFFL)

    private fun writeU16BE(out: ByteArrayOutputStream, value: Int) {
        out.write((value ushr 8) and 0xFF)
        out.write(value and 0xFF)
    }

    private fun writeU32BE(out: ByteArrayOutputStream, value: Long) {
        out.write(((value ushr 24) and 0xFFL).toInt())
        out.write(((value ushr 16) and 0xFFL).toInt())
        out.write(((value ushr 8) and 0xFFL).toInt())
        out.write((value and 0xFFL).toInt())
    }

    /** LSB-first bit writer for RFC 7932 Brotli framing. */
    private class BrotliBitWriter {
        private val out = ByteArrayOutputStream()
        private var bitBuf = 0L
        private var bitCount = 0

        fun writeBits(numBits: Int, value: Long) {
            val mask = (1L shl numBits) - 1L
            bitBuf = bitBuf or ((value and mask) shl bitCount)
            bitCount += numBits
            while (bitCount >= 8) {
                out.write((bitBuf and 0xFFL).toInt())
                bitBuf = bitBuf ushr 8
                bitCount -= 8
            }
        }

        fun alignToByte() {
            if (bitCount > 0) {
                out.write((bitBuf and 0xFFL).toInt())
                bitBuf = 0L
                bitCount = 0
            }
        }

        fun writeBytesAligned(bytes: ByteArray, offset: Int, length: Int) {
            alignToByte()
            out.write(bytes, offset, length)
        }

        fun toByteArray(): ByteArray {
            alignToByte()
            return out.toByteArray()
        }
    }
}
