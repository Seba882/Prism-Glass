package pl.violetglass.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import pl.violetglass.launcher.R
import pl.violetglass.launcher.settings.AccentPalette

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccentPicker(selected: Int, onSelect: (Int) -> Unit) {
    Text(stringResource(R.string.accent_color), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
    FlowRow(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AccentPalette.presets.forEachIndexed { index, color ->
            val active = AccentPalette.opaque(selected) == color
            Box(Modifier.size(44.dp).clip(CircleShape)
                .border(if (active) 3.dp else 1.dp, if (active) MaterialTheme.colorScheme.onSurface else Color.White.copy(alpha = .5f), CircleShape)
                .padding(if (active) 6.dp else 3.dp).clip(CircleShape).background(Color(color))
                .semantics { this.selected = active }
                .clickable(role = Role.RadioButton) { onSelect(color) }
                .testTag("accent:$index"), contentAlignment = Alignment.Center) {}
        }
    }
}
