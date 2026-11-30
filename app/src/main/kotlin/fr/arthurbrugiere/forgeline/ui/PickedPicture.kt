package fr.arthurbrugiere.forgeline.ui

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap

class PickedPicture(val name: String, val mimeType: String, val bytes: ByteArray?)

const val MAX_ATTACHMENT_BYTES = 10 * 1024 * 1024

fun readPicture(resolver: ContentResolver, uri: Uri, maxBytes: Int = MAX_ATTACHMENT_BYTES): PickedPicture? = runCatching {
    val mimeType = resolver.getType(uri)
        ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(uri.lastPathSegment.orEmpty().substringAfterLast('.', "").lowercase())
        ?: "application/octet-stream"
    val named = runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')
    val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
    val name = (named?.takeIf { it.isNotBlank() } ?: "image").let { if ('.' in it || extension == null) it else "$it.$extension" }
    val input = resolver.openInputStream(uri) ?: return@runCatching null
    val read = input.use { stream ->
        val kept = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (kept.size() <= maxBytes) {
            val count = stream.read(buffer, 0, minOf(buffer.size, maxBytes + 1 - kept.size()))
            if (count < 0) break
            kept.write(buffer, 0, count)
        }
        kept.toByteArray()
    }
    PickedPicture(name, mimeType, read.takeIf { it.size <= maxBytes })
}.getOrNull()
