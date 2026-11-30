package fr.arthurbrugiere.forgeline.core.forge

import fr.arthurbrugiere.forgeline.core.model.LogPart

suspend fun logPartOf(status: Int, contentRange: String?, body: suspend () -> ByteArray): ForgeResult<LogPart>? = when (status) {
    206 -> ContentRange.parse(contentRange)?.let { range ->
        range.sent?.let { ForgeResult.Success(LogPart(body(), it.first, range.total)) }
    } ?: ForgeResult.Failure(ForgeError.Unreadable)
    416 -> ContentRange.parse(contentRange)?.let { ForgeResult.Success(LogPart(ByteArray(0), it.total, it.total)) }
        ?: ForgeResult.Failure(ForgeError.Unreadable)
    200 -> ForgeResult.Failure(ForgeError.Unsupported)
    else -> null
}

data class ContentRange(val sent: LongRange?, val total: Long) {
    companion object {
        private val pattern = Regex("""^bytes (?:(\d+)-(\d+)|\*)/(\d+)$""")

        fun parse(header: String?): ContentRange? {
            val match = pattern.matchEntire(header?.trim() ?: return null) ?: return null
            val (first, last, total) = match.destructured
            val sent = if (first.isEmpty()) null else first.toLong()..last.toLong()
            return ContentRange(sent, total.toLong())
        }
    }
}
