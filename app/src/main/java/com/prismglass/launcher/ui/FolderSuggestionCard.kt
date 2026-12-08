package com.prismglass.launcher.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.prismglass.launcher.R
import com.prismglass.launcher.ai.FolderSuggestion
import com.prismglass.launcher.apps.AppsRepository
import com.prismglass.launcher.apps.LauncherApp
import com.prismglass.launcher.settings.GlassTarget
import com.prismglass.launcher.workspace.LayoutState

/** One-tap proposal for a newly installed app whose folder match was not confident enough. */
@Composable
fun FolderSuggestionCard(
    suggestions: List<FolderSuggestion>, layout: LayoutState, apps: Map<String, LauncherApp>,
    repository: AppsRepository, revision: Long,
    onAccept: (FolderSuggestion, String) -> Unit, onDismiss: (FolderSuggestion) -> Unit,
    onAcceptAll: () -> Unit = {},
    onAcceptSelected: (List<FolderSuggestion>) -> Unit = {},
) {
    var reviewing by remember { mutableStateOf(false) }
    val current = suggestions.firstOrNull() ?: return
    var choosing by remember(current.appKey) { mutableStateOf(false) }
    GlassSurface(GlassTarget.DOCK, Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("folderSuggestion")) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(apps[current.appKey], current.label, repository, revision, 36.dp)
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(stringResource(R.string.ai_suggestion_title, current.label), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.ai_suggestion_body, current.folderTitle), style = MaterialTheme.typography.bodySmall)
                }
                if (suggestions.size > 1) Text("+${suggestions.size - 1}", style = MaterialTheme.typography.labelMedium)
            }
            if (suggestions.size > 1) Row {
                TextButton(onClick = { reviewing = true }, modifier = Modifier.testTag("suggestionReview")) {
                    Text(stringResource(R.string.ai_suggestion_review, suggestions.size))
                }
                TextButton(onClick = onAcceptAll, modifier = Modifier.testTag("suggestionAcceptAll")) {
                    Text(stringResource(R.string.ai_suggestion_accept_all, suggestions.size))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { onDismiss(current) }, modifier = Modifier.testTag("suggestionSkip")) { Text(stringResource(R.string.ai_suggestion_skip)) }
                TextButton(onClick = { choosing = true }, modifier = Modifier.testTag("suggestionOther")) { Text(stringResource(R.string.ai_suggestion_other)) }
                Button(onClick = { onAccept(current, current.folderId) }, modifier = Modifier.testTag("suggestionAccept")) { Text(stringResource(R.string.ai_suggestion_accept)) }
            }
        }
    }
    if (reviewing) {
        // Review list: every proposal pre-checked; uncheck the wrong ones and add the rest at once.
        val unchecked = remember { mutableStateListOf<String>() }
        GlassAlertDialog(onDismissRequest = { reviewing = false }, title = { Text(stringResource(R.string.ai_suggestion_review, suggestions.size)) }, text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                suggestions.forEach { s ->
                    Row(Modifier.fillMaxWidth().clickable { if (s.appKey in unchecked) unchecked.remove(s.appKey) else unchecked.add(s.appKey) }
                        .padding(vertical = 4.dp).testTag("review:${s.appKey}"), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(s.appKey !in unchecked, onCheckedChange = null)
                        AppIcon(apps[s.appKey], s.label, repository, revision, 28.dp)
                        Column(Modifier.weight(1f).padding(start = 8.dp)) {
                            Text(s.label, style = MaterialTheme.typography.bodyMedium)
                            Text("→ ${s.folderTitle}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }, confirmButton = {
            Button(onClick = { reviewing = false; onAcceptSelected(suggestions.filter { it.appKey !in unchecked }) },
                modifier = Modifier.testTag("reviewAccept")) { Text(stringResource(R.string.ai_review_accept)) }
        }, dismissButton = { TextButton(onClick = { reviewing = false }) { Text(stringResource(R.string.cancel)) } })
    }
    if (choosing) {
        val folders = layout.items.filter { it.isFolder && !it.container.startsWith("folder:") }.sortedBy { it.title.lowercase() }
        GlassAlertDialog(onDismissRequest = { choosing = false }, title = { Text(stringResource(R.string.ai_choose_folder)) }, text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                folders.forEach { folder ->
                    TextButton(onClick = { choosing = false; onAccept(current, folder.id) }, modifier = Modifier.fillMaxWidth().testTag("suggestionFolder:${folder.id}")) {
                        Text(folder.title, Modifier.fillMaxWidth())
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = { choosing = false }) { Text(stringResource(R.string.cancel)) } })
    }
}
