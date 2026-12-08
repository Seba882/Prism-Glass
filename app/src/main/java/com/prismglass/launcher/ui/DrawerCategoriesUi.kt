package com.prismglass.launcher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.LayoutDirection
import com.prismglass.launcher.R
import com.prismglass.launcher.apps.AppSearch
import com.prismglass.launcher.apps.LauncherApp
import com.prismglass.launcher.settings.MAX_CATEGORY_APPS
import com.prismglass.launcher.settings.MAX_CATEGORY_NAME
import com.prismglass.launcher.settings.MAX_DRAWER_CATEGORIES
import com.prismglass.launcher.settings.GlassTarget

@Composable
internal fun drawerTextShadow(): Shadow? {
    val settings = LocalLauncherPreferences.current.glass
    if (!settings.enabled || GlassTarget.DRAWER in settings.disabledTargets || settings.transparency == 0) return null
    val radius = with(androidx.compose.ui.platform.LocalDensity.current) { 1.4.dp.toPx() }
    return Shadow(MaterialTheme.colorScheme.surface.copy(alpha = settings.transparency / 100f), blurRadius = radius)
}
@Composable
internal fun DrawerSearchField(query: String, onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier, enabled: Boolean = true) {
    GlassSurface(GlassTarget.SEARCH, Modifier.fillMaxWidth().padding(vertical = 8.dp), backdrop = null) {
        val ink = LocalContentColor.current
        TextField(query, onQueryChange, modifier.fillMaxWidth(), enabled = enabled, singleLine = true,
            placeholder = { Text(stringResource(R.string.search_apps), fontWeight = FontWeight.Medium, maxLines = 1) },
            colors = TextFieldDefaults.colors(
                focusedTextColor = ink, unfocusedTextColor = ink,
                focusedPlaceholderColor = ink, unfocusedPlaceholderColor = ink, disabledPlaceholderColor = ink,
                focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                disabledContainerColor = Color.Transparent, cursorColor = ink,
                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
            ))
    }
}

@Composable
internal fun DrawerHeader(
    onBack: () -> Unit,
    onNewFolder: () -> Unit,
    onManageCategories: () -> Unit,
    onLayout: () -> Unit,
    canCreateFolder: Boolean,
    reverseApps: Boolean,
) {
    var expanded by remember { mutableStateOf(false) }
    val tint = LocalContentColor.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val title = stringResource(R.string.all_apps)
    val back = stringResource(R.string.home)
    val more = stringResource(R.string.drawer_more_actions)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, modifier = Modifier.testTag("homeButton").semantics { contentDescription = back }) {
            Canvas(Modifier.size(24.dp)) {
                val center = size.height / 2
                val tip = size.width * if (rtl) .74f else .26f
                val elbow = size.width / 2
                val end = size.width - tip
                val stroke = 2.dp.toPx()
                drawLine(tint, Offset(tip, center), Offset(elbow, center - size.height * .24f), stroke, StrokeCap.Round)
                drawLine(tint, Offset(tip, center), Offset(elbow, center + size.height * .24f), stroke, StrokeCap.Round)
                drawLine(tint, Offset(tip, center), Offset(end, center), stroke, StrokeCap.Round)
            }
        }
        Text(title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(14.sp, 22.sp, .5.sp),
            style = MaterialTheme.typography.titleLarge.copy(shadow = drawerTextShadow()))
        Box {
            IconButton(onClick = { expanded = true },
                modifier = Modifier.testTag("drawerMore").semantics { contentDescription = more }) {
                Canvas(Modifier.size(24.dp)) {
                    for (index in -1..1) {
                        drawCircle(tint, 2.dp.toPx(), Offset(size.width / 2, size.height / 2 + index * 6.dp.toPx()))
                    }
                }
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.drawer_new_folder)) },
                    onClick = { expanded = false; onNewFolder() }, enabled = canCreateFolder,
                    modifier = Modifier.testTag("newDrawerFolder"))
                DropdownMenuItem(text = { Text(stringResource(R.string.drawer_categories)) },
                    onClick = { expanded = false; onManageCategories() }, modifier = Modifier.testTag("drawerCategoriesManage"))
                DropdownMenuItem(text = { Text(stringResource(R.string.drawer_layout_and_sort)) },
                    trailingIcon = { Text(drawerOrderLabel(reverseApps), style = MaterialTheme.typography.labelMedium) },
                    onClick = { expanded = false; onLayout() }, modifier = Modifier.testTag("drawerLayoutSettings"))
            }
        }
    }
}

@Composable
internal fun drawerOrderLabel(reversed: Boolean) =
    stringResource(if (reversed) R.string.drawer_sort_descending else R.string.drawer_sort_ascending)

@Composable
internal fun DrawerCategoryBar(categories: Map<String, Set<String>>, selected: String?, onSelect: (String?) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val chipColors = FilterChipDefaults.filterChipColors(containerColor = colors.surfaceContainer,
        labelColor = colors.onSurface, selectedContainerColor = colors.primary, selectedLabelColor = colors.onPrimary)
    LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            FilterChip(selected == null, { onSelect(null) }, { Text(stringResource(R.string.drawer_category_all)) },
                modifier = Modifier.testTag("drawerCategoryAll"), colors = chipColors)
        }
        items(categories.keys.toList(), key = { it }) { name ->
            FilterChip(selected == name, { onSelect(name) }, { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.widthIn(max = 180.dp).testTag("drawerCategory:$name"), colors = chipColors)
        }
    }
}

@Composable
internal fun DrawerCategoryDialog(categories: Map<String, Set<String>>, apps: List<LauncherApp>, selected: String?,
    onSave: (oldName: String?, name: String, apps: Set<String>) -> Unit, onDelete: (String) -> Unit,
    onDismiss: () -> Unit) {
    var editing by rememberSaveable { mutableStateOf(selected != null) }
    var original by rememberSaveable { mutableStateOf(selected) }
    if(!editing) {
        GlassAlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(R.string.drawer_categories)) },
            text = {
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(categories.keys.toList(), key = { it }) { name ->
                        TextButton(onClick = { original = name; editing = true }) { Text(name) }
                    }
                }
            }, confirmButton = {
                TextButton(onClick = { original = null; editing = true }, enabled = categories.size < MAX_DRAWER_CATEGORIES,
                    modifier = Modifier.testTag("drawerCategoryNew")) { Text(stringResource(R.string.drawer_category_new)) }
            }, dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } })
    } else {
        val oldName = original
        var name by rememberSaveable(oldName) { mutableStateOf(oldName.orEmpty()) }
        var query by rememberSaveable(oldName) { mutableStateOf("") }
        var appKeys by rememberSaveable(oldName) { mutableStateOf(ArrayList(categories[oldName].orEmpty())) }
        val visible = remember(apps, query) { apps.filter { AppSearch.matches(it.label, it.component.packageName, query) } }
        val chosen = remember(appKeys) { appKeys.toSet() }
        val trimmed = name.trim()
        val duplicate = categories.keys.any { it != oldName && it.equals(trimmed, ignoreCase = true) }
        GlassAlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(R.string.drawer_category_edit)) },
            text = {
                Column(Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(name, { if(it.length <= MAX_CATEGORY_NAME && it.none(Char::isISOControl)) name = it },
                        label = { Text(stringResource(R.string.drawer_category_name)) }, isError = duplicate,
                        singleLine = true, modifier = Modifier.fillMaxWidth().testTag("drawerCategoryName"))
                    OutlinedTextField(query, { query = it }, label = { Text(stringResource(R.string.search_apps)) },
                        singleLine = true, modifier = Modifier.fillMaxWidth().testTag("drawerCategorySearch"))
                    LazyColumn(Modifier.weight(1f, fill = false)) {
                        items(visible, key = { it.key }) { app ->
                            val checked = app.key in chosen
                            val available = checked || chosen.size < MAX_CATEGORY_APPS
                            Row(Modifier.fillMaxWidth().toggleable(value = checked, enabled = available, role = Role.Checkbox,
                                onValueChange = { appKeys = ArrayList(if(it) chosen + app.key else chosen - app.key) })
                                .testTag("drawerCategoryApp:${app.key}"), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked, onCheckedChange = null, enabled = available, modifier = Modifier.padding(12.dp))
                                Text(app.label, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }, confirmButton = {
                TextButton(onClick = { onSave(oldName, trimmed, chosen) }, enabled = trimmed.isNotEmpty() && !duplicate,
                    modifier = Modifier.testTag("drawerCategorySave")) { Text(stringResource(R.string.save)) }
            }, dismissButton = {
                if(oldName != null) TextButton(onClick = { onDelete(oldName) }, modifier = Modifier.testTag("drawerCategoryDelete")) {
                    Text(stringResource(R.string.drawer_category_delete))
                }
                TextButton(onClick = { editing = false }) { Text(stringResource(R.string.cancel)) }
            })
    }
}
