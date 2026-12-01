package fr.arthurbrugiere.forgeline.ui

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

/** Why a picked picture can't be sent at all, before the forge is asked: unreadable, or over [MAX_ATTACHMENT_BYTES]. */
fun PickedPicture?.unsendable(): ForgeError? = when {
    this == null -> ForgeError.Unreadable
    bytes == null -> ForgeError.Http(413, null)
    else -> null
}

/** [written] with the markdown of an attached picture after it, on a paragraph of its own. */
fun withPicture(written: String, markdown: String): String = written.trimEnd().let { if (it.isEmpty()) "$markdown\n" else "$it\n\n$markdown\n" }

/** Opens the system's photo picker, and hands what was picked, read off the main thread, to [onPicked]. */
@Composable
fun rememberPicturePicker(onPicked: (PickedPicture?) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picked = rememberUpdatedState(onPicked)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { picked.value(withContext(Dispatchers.IO) { readPicture(context.contentResolver, uri) }) }
    }
    return { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
}

@Composable
fun pictureErrorText(error: ForgeError): String = stringResource(
    when {
        error is ForgeError.Http && error.status == 413 -> R.string.issue_attach_too_large
        error is ForgeError.Http && (error.status == 403 || error.status == 404) -> R.string.issue_attach_refused
        error == ForgeError.Unreadable -> R.string.issue_attach_unreadable
        else -> R.string.issue_attach_failed
    },
)
