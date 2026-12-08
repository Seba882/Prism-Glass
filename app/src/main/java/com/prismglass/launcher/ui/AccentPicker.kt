package com.prismglass.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.prismglass.launcher.R
import com.prismglass.launcher.settings.AccentPalette

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccentPicker(selected: Int?, title: Int = R.string.accent_color, onSelect: (Int) -> Unit) {
    Text(stringResource(title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
    FlowRow(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AccentPalette.presets.forEachIndexed { index, color ->
            val active = selected?.let(AccentPalette::opaque) == color
            val name = stringResource(ACCENT_NAMES.getOrElse(index) { R.string.accent_color })
            // 48 dp touch target with a named, selectable radio item for screen readers.
            Box(Modifier.size(48.dp).clip(CircleShape)
                .selectable(selected = active, role = Role.RadioButton) { onSelect(color) }
                .semantics { contentDescription = name }
                .testTag("accent:$index"), contentAlignment = Alignment.Center) {
                Box(Modifier.size(44.dp).clip(CircleShape)
                    .border(if (active) 3.dp else 1.dp, if (active) MaterialTheme.colorScheme.onSurface else Color.White.copy(alpha = .5f), CircleShape)
                    .padding(if (active) 6.dp else 3.dp).clip(CircleShape).background(Color(color)))
            }
        }
    }
}

private val ACCENT_NAMES = listOf(R.string.accent_violet, R.string.accent_blue, R.string.accent_teal, R.string.accent_green,
    R.string.accent_orange, R.string.accent_red, R.string.accent_pink, R.string.accent_graphite)
