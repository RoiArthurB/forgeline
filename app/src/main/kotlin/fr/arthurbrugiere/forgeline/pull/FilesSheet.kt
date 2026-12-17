package fr.arthurbrugiere.forgeline.pull

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTag
import fr.arthurbrugiere.forgeline.core.ui.soft.rememberFullHeightSheetState

internal const val FILES_LIST_TAG = "changes-files"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FilesSheet(files: List<FileDiff>, viewed: Set<String>, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val colors = Soft.colors
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberFullHeightSheetState(), containerColor = colors.ground, contentColor = colors.ink) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 16.dp)) {
            val seen = files.count { it.file.path in viewed }
            Text(
                pluralStringResource(R.plurals.issue_pr_files, files.size, files.size),
                style = Soft.type.name,
                color = colors.ink,
                modifier = Modifier.padding(horizontal = 20.dp).semantics { heading() },
            )
            if (seen > 0) {
                Text(stringResource(R.string.changes_files_viewed, seen, files.size), style = Soft.type.meta, color = colors.inkMuted, modifier = Modifier.padding(horizontal = 20.dp))
            }
            LazyColumn(Modifier.padding(top = 8.dp).testTag(FILES_LIST_TAG)) {
                items(files, key = { it.file.path }) { diff ->
                    FileChoice(diff, diff.file.path in viewed, onClick = { onPick(diff.file.path) })
                }
            }
        }
    }
}

@Composable
private fun FileChoice(diff: FileDiff, viewed: Boolean, onClick: () -> Unit) {
    val colors = Soft.colors
    val file = diff.file
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(file.path.substringAfterLast('/'), style = Soft.type.code, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            file.path.substringBeforeLast('/', "").takeIf { it.isNotEmpty() }?.let { folder ->
                Text(folder, style = Soft.type.meta, color = colors.inkMuted, maxLines = 1, overflow = TextOverflow.StartEllipsis)
            }
        }
        Spacer(Modifier.width(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (file.additions > 0) SoftTag("+${file.additions}", background = colors.fields[2])
            if (file.deletions > 0) SoftTag("−${file.deletions}", background = colors.fields[0])
            if (viewed) Icon(Icons.Outlined.CheckCircle, contentDescription = stringResource(R.string.changes_file_viewed, file.path), tint = colors.inkMuted, modifier = Modifier.size(18.dp))
        }
    }
}
