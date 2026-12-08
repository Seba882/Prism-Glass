package com.prismglass.launcher.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.prismglass.launcher.R
import com.prismglass.launcher.home.LauncherViewModel
import com.prismglass.launcher.settings.WorkModeSettings

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorkModeControls(model: LauncherViewModel) {
    val work = LocalLauncherPreferences.current.workMode
    val workspace by model.workspace.collectAsStateWithLifecycle()
    val folders = workspace.layout?.items.orEmpty().filter { it.isFolder && !it.container.startsWith("folder:") }.sortedBy { it.title.lowercase() }
    fun update(change: (WorkModeSettings) -> WorkModeSettings) = model.updatePreferences { it.copy(workMode = change(it.workMode)) }

    Text(stringResource(R.string.work_mode_intro), style = MaterialTheme.typography.bodyMedium)
    Toggle(stringResource(R.string.work_mode_enabled), work.enabled, "workModeEnabled") { value -> update { it.copy(enabled = value) } }
    Text(stringResource(R.string.work_mode_days), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
    val dayNames = listOf(R.string.day_mon, R.string.day_tue, R.string.day_wed, R.string.day_thu, R.string.day_fri, R.string.day_sat, R.string.day_sun)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        dayNames.forEachIndexed { index, name ->
            val day = index + 1
            FilterChip(day in work.days, onClick = { update { it.copy(days = if (day in it.days) it.days - day else it.days + day) } },
                label = { Text(stringResource(name)) }, modifier = Modifier.testTag("workDay:$day"))
        }
    }
    NumberRow(stringResource(R.string.work_mode_start), work.start / 60, 0..23, "workStart") { h -> update { it.copy(start = h * 60) } }
    NumberRow(stringResource(R.string.work_mode_end), work.end / 60, 0..23, "workEnd") { h -> update { it.copy(end = h * 60) } }
    Text(stringResource(R.string.work_mode_folders), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
    if (folders.isEmpty()) Text(stringResource(R.string.no_folders), style = MaterialTheme.typography.bodySmall)
    folders.forEach { folder ->
        Toggle(folder.title, folder.id in work.folders, "workFolder:${folder.id}") { value ->
            update { it.copy(folders = if (value) it.folders + folder.id else it.folders - folder.id) }
        }
    }
    Text(stringResource(R.string.work_mode_hint), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
}
