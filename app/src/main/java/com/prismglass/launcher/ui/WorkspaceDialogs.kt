package com.prismglass.launcher.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.prismglass.launcher.R
import com.prismglass.launcher.settings.FolderAppearance
import com.prismglass.launcher.workspace.*

@Composable
fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit, maxLength: Int = 48) {
    var text by rememberSaveable { mutableStateOf(initial) }
    GlassAlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = {
        OutlinedTextField(text, { text = it.take(maxLength) }, singleLine = maxLength <= 48, modifier = Modifier.testTag("nameInput"))
    }, confirmButton = {
        TextButton(onClick = { onSave(text.trim()); onDismiss() }, enabled = text.isNotBlank(), modifier = Modifier.testTag("saveName")) { Text(stringResource(R.string.save)) }
    }, dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } })
}

@Composable
fun ItemMenu(payload: ItemPayload, isFolder: Boolean, onDismiss: () -> Unit,
    onAdd: (String) -> Unit, onMove: () -> Unit, onRename: () -> Unit, onRemove: () -> Unit,
    onIcon: () -> Unit = {},
    onUninstall: (() -> Unit)? = null,
    inShelf: Boolean? = null, onToggleShelf: () -> Unit = {},
    onAddToFolder: (() -> Unit)? = null,
    onResizeFolder: (() -> Unit)? = null,
    expandedFolder: Boolean = false,
    onFolderAppearance: (() -> Unit)? = null,
    movingBetweenFolders: Boolean = false,
) {
    val prefs = LocalLauncherPreferences.current
    val locked = prefs.locked
    GlassAlertDialog(onDismissRequest = onDismiss, title = { Text(payload.title) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if (onUninstall != null && !isFolder) TextButton(onClick = { onUninstall(); onDismiss() }, modifier = Modifier.testTag("uninstallApp")) { Text(stringResource(R.string.uninstall_app)) }
            if(!isFolder) TextButton(onClick = { onIcon(); onDismiss() }, enabled = !locked, modifier = Modifier.testTag("changeIcon")) { Text(stringResource(R.string.change_icon)) }
            if (payload.itemId == null) {
                TextButton(onClick = { onAdd("home"); onDismiss() }, enabled = !locked, modifier = Modifier.testTag("addHome")) { Text(stringResource(R.string.add_home)) }
                if (prefs.dockVisible) TextButton(onClick = { onAdd(DOCK); onDismiss() }, enabled = !locked, modifier = Modifier.testTag("addDock")) {
                    Text(stringResource(R.string.add_dock))
                }
            }
            if (onAddToFolder != null) TextButton(onClick = { onAddToFolder(); onDismiss() }, enabled = !locked, modifier = Modifier.testTag("addToFolder")) {
                Text(stringResource(if (movingBetweenFolders) R.string.move_to_folder else R.string.add_to_folder))
            }
            if (inShelf != null) TextButton(onClick = { onToggleShelf(); onDismiss() }, modifier = Modifier.testTag("toggleShelf")) {
                Text(stringResource(if (inShelf) R.string.shelf_remove else R.string.shelf_add))
            }
            TextButton(onClick = { onMove(); onDismiss() }, enabled = !locked, modifier = Modifier.testTag("moveItem")) { Text(stringResource(R.string.move_item)) }
            if (payload.itemId != null) {
                if (onFolderAppearance != null) TextButton(onClick = { onFolderAppearance(); onDismiss() }, modifier = Modifier.testTag("folderAppearance")) {
                    Text(stringResource(R.string.folder_appearance))
                }
                if (onResizeFolder != null) {
                    TextButton(onClick = { onResizeFolder(); onDismiss() }, enabled = !locked, modifier = Modifier.testTag("resizeFolder")) {
                        Text(stringResource(if (expandedFolder) R.string.folder_shrink else R.string.folder_expand))
                    }
                }
                TextButton(onClick = { onRename(); onDismiss() }, enabled = !locked, modifier = Modifier.testTag("renameItem")) { Text(stringResource(R.string.rename)) }
                TextButton(onClick = { onRemove(); onDismiss() }, enabled = !locked, modifier = Modifier.testTag("removeItem")) { Text(stringResource(if (isFolder) R.string.remove_folder else R.string.remove_shortcut)) }
            }
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } })
}

@Composable
internal fun FolderAppearanceDialog(folder: LayoutItem, initial: FolderAppearance, onDismiss: () -> Unit, onSave: (FolderAppearance) -> Unit) {
    var appearance by remember(folder.id) { mutableStateOf(initial) }
    val defaultTransparency = LocalLauncherPreferences.current.glass.transparency
    GlassAlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(R.string.folder_appearance)) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            GlassSurface(com.prismglass.launcher.settings.GlassTarget.FOLDERS, Modifier.fillMaxWidth(), folderAppearance = appearance) {
                Text(folder.title, Modifier.padding(12.dp))
            }
            AccentPicker(appearance.color, R.string.folder_color) { color -> appearance = appearance.copy(color = color) }
            SettingSlider(stringResource(R.string.folder_transparency), appearance.transparency ?: defaultTransparency, 0..100, "folderTransparency") {
                appearance = appearance.copy(transparency = it)
            }
            TextButton(onClick = { appearance = FolderAppearance() }, modifier = Modifier.testTag("resetFolderAppearance")) {
                Text(stringResource(R.string.folder_appearance_reset))
            }
        }
    }, confirmButton = {
        TextButton(onClick = { onSave(appearance); onDismiss() }, modifier = Modifier.testTag("saveFolderAppearance")) { Text(stringResource(R.string.save)) }
    }, dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } })
}

@Composable
fun LayoutDialog(config: LayoutConfig, onDismiss: () -> Unit, onSave: (Int, Int, Int) -> Unit,
    onNewFolder: () -> Unit, onRemovePage: () -> Unit, requestDefault: () -> Unit, homeSettings: () -> Unit, isDefault: Boolean,
    onWidgets: () -> Unit = {}, onPersonalization: () -> Unit = {},
) {
    val locked = LocalLauncherPreferences.current.locked
    var columns by rememberSaveable { mutableIntStateOf(config.columns) }
    var rows by rememberSaveable { mutableIntStateOf(config.rows) }
    var dock by rememberSaveable { mutableIntStateOf(config.dockSlots) }
    GlassAlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(R.string.layout_options)) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            NumberRow(stringResource(R.string.columns), columns, 3..8, "columns") { columns = it }
            NumberRow(stringResource(R.string.rows), rows, 3..8, "rows") { rows = it }
            NumberRow(stringResource(R.string.dock_slots), dock, 3..7, "dockSlots") { dock = it }
            Text(stringResource(R.string.grid_reflow), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { onDismiss(); onNewFolder() }, enabled = !locked, modifier = Modifier.testTag("newFolder")) { Text(stringResource(R.string.new_folder)) }
            if (config.pages > 1) TextButton(enabled = !locked, onClick = { onRemovePage(); onDismiss() }) { Text(stringResource(R.string.remove_last_page)) }
            TextButton(onClick = { onDismiss(); onWidgets() }, enabled = !locked, modifier = Modifier.testTag("addWidget")) { Text(stringResource(R.string.add_widget)) }
            TextButton(onClick = { onDismiss(); onPersonalization() }, modifier = Modifier.testTag("advancedSettings")) { Text(stringResource(R.string.personalization)) }
            if (locked) Text(stringResource(R.string.layout_locked))
            HorizontalDivider()
            if (!isDefault) TextButton(onClick = requestDefault, modifier = Modifier.testTag("defaultButton")) { Text(stringResource(R.string.default_launcher)) }
            TextButton(onClick = homeSettings) { Text(stringResource(R.string.home_settings)) }
        }
    }, confirmButton = {
        TextButton(onClick = { onSave(columns, rows, dock); onDismiss() }, enabled = !locked, modifier = Modifier.testTag("saveLayout")) { Text(stringResource(R.string.save)) }
    }, dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } })
}

@Composable
internal fun NumberRow(label: String, value: Int, range: IntRange, key: String, onChange: (Int) -> Unit) {
    val decrease = stringResource(R.string.decrease) + ": " + label
    val increase = stringResource(R.string.increase) + ": " + label
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        TextButton(onClick = { onChange(value - 1) }, enabled = value > range.first,
            modifier = Modifier.testTag("$key-minus").semantics { contentDescription = decrease }) { Text("−") }
        Text(value.toString(), modifier = Modifier.testTag("$key-value"))
        TextButton(onClick = { onChange(value + 1) }, enabled = value < range.last,
            modifier = Modifier.testTag("$key-plus").semantics { contentDescription = increase }) { Text("+") }
    }
}



/** Folder chooser for "Add to folder…": drawer folders first (alphabetically), then desktop folders. */
@Composable
fun FolderPickerDialog(folders: List<LayoutItem>, onDismiss: () -> Unit, movingBetweenFolders: Boolean = false, onSelect: (LayoutItem) -> Unit) {
    val sorted = folders.sortedWith(compareBy({ it.container != DRAWER }, { it.title.lowercase() }))
    GlassAlertDialog(onDismissRequest = onDismiss, title = {
        Text(stringResource(if (movingBetweenFolders) R.string.move_to_folder else R.string.add_to_folder))
    }, text = {
        if (sorted.isEmpty()) Text(stringResource(R.string.no_folders))
        else Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState())) {
            sorted.forEach { folder ->
                TextButton(onClick = { onSelect(folder) }, modifier = Modifier.fillMaxWidth().testTag("pickFolder:${folder.id}")) {
                    Text(folder.title, Modifier.weight(1f))
                    Text(stringResource(if (folder.container == DRAWER) R.string.folder_in_drawer else R.string.folder_on_desktop),
                        style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } })
}
