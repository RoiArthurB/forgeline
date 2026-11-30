package fr.arthurbrugiere.forgeline.core.forge

import java.io.InputStream

/**
 * Reads a tar's files as they go by, names of any length included (ustar's prefix, GNU's long names, POSIX's headers).
 * Stops quietly where it isn't a tar, or breaks off.
 */
internal object TarReader {
    private const val BLOCK = 512

    /** The longest name read; what a header says past it is passed over. */
    private const val MAX_NAME_BYTES = 64 * 1024

    /** Hands [onFile] each regular file's name, size and content; what it leaves unread is passed over. */
    fun read(input: InputStream, onFile: (name: String, size: Long, file: InputStream) -> Unit) {
        val header = ByteArray(BLOCK)
        var longName: String? = null
        while (input.readNBytes(header, 0, BLOCK) == BLOCK) {
            // An empty block ends it.
            if (header.all { it == 0.toByte() }) return
            val size = sizeOf(header) ?: return
            if (!checksumHolds(header)) return
            val content = Part(input, size)
            when (header[156].toInt().toChar()) {
                'L' -> longName = text(content.readNBytes(MAX_NAME_BYTES))
                'x' -> longName = posixPath(content.readNBytes(MAX_NAME_BYTES)) ?: longName
                '0', '\u0000' -> {
                    onFile(longName ?: nameOf(header), size, content)
                    longName = null
                }
                // A global header names nothing.
                'g' -> Unit
                else -> longName = null
            }
            val padding = (BLOCK - size % BLOCK) % BLOCK
            if (!content.passOver() || !Part(input, padding).passOver()) return
        }
    }

    private fun nameOf(header: ByteArray): String {
        val name = text(header.copyOfRange(0, 100))
        val prefix = if (String(header, 257, 6, Charsets.US_ASCII) == "ustar\u0000") text(header.copyOfRange(345, 500)) else ""
        return if (prefix.isEmpty()) name else "$prefix/$name"
    }

    private fun text(bytes: ByteArray) = String(bytes, Charsets.UTF_8).substringBefore('\u0000')

    private fun sizeOf(header: ByteArray): Long? = octal(header, 124, 12)

    private fun octal(header: ByteArray, start: Int, length: Int): Long? =
        String(header, start, length, Charsets.US_ASCII).trim('\u0000', ' ').toLongOrNull(8)?.takeIf { it >= 0 }

    /** Each header says what its bytes add up to, its own sum counted as spaces: anything else isn't a tar's. */
    private fun checksumHolds(header: ByteArray): Boolean =
        octal(header, 148, 8) == header.withIndex().sumOf { (i, byte) -> if (i in 148..155) 32L else (byte.toInt() and 0xFF).toLong() }

    /** A POSIX header's `path`: its records read "<length> key=value\n", the length in bytes counting itself. */
    private fun posixPath(bytes: ByteArray): String? {
        var at = 0
        while (at < bytes.size) {
            val space = (at until bytes.size).firstOrNull { bytes[it] == ' '.code.toByte() } ?: return null
            val length = String(bytes, at, space - at, Charsets.US_ASCII).toIntOrNull() ?: return null
            if (length <= space - at + 1 || at + length > bytes.size) return null
            val record = String(bytes, space + 1, at + length - space - 2, Charsets.UTF_8)
            if (record.startsWith("path=")) return record.removePrefix("path=")
            at += length
        }
        return null
    }

    /** The next [left] bytes of [input]. */
    private class Part(private val input: InputStream, private var left: Long) : InputStream() {
        override fun read(): Int {
            if (left <= 0) return -1
            return input.read().also { if (it >= 0) left-- }
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (length == 0) return 0
            if (left <= 0) return -1
            return input.read(buffer, offset, minOf(length.toLong(), left).toInt()).also { if (it > 0) left -= it }
        }

        /** Whether what was left of it was all there. */
        fun passOver(): Boolean {
            val buffer = ByteArray(8 * 1024)
            while (left > 0) if (read(buffer, 0, buffer.size) <= 0) return false
            return true
        }
    }
}
