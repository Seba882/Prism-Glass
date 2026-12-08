package com.prismglass.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.prismglass.launcher.R
import com.prismglass.launcher.settings.AccentPalette
import com.prismglass.launcher.settings.ColorTheme

private val darkThemes = ColorTheme.entries.filter { it.alwaysDark }
private val otherThemes = listOf(null) + ColorTheme.entries.filterNot { it.alwaysDark }

@Composable
internal fun ColorThemePicker(selected: ColorTheme?, customAccent: Int, onSelect: (ColorTheme?) -> Unit) {
    Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ThemeGroup(R.string.theme_dark_palettes, darkThemes, selected, customAccent, onSelect)
        ThemeGroup(R.string.theme_other_palettes, otherThemes, selected, customAccent, onSelect)
    }
}

@Composable
private fun ThemeGroup(
    title: Int,
    themes: List<ColorTheme?>,
    selected: ColorTheme?,
    customAccent: Int,
    onSelect: (ColorTheme?) -> Unit,
) {
    val dark = MaterialTheme.colorScheme.background.luminance() < .5f
    val shape = RoundedCornerShape(12.dp)
    val chrome = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
        themes.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { theme ->
                    val active = selected == theme
                    val colors = theme?.scheme(dark) ?: if (dark) AccentPalette.dark(customAccent) else AccentPalette.light(customAccent)
                    Column(Modifier.weight(1f).fillMaxHeight().clip(shape)
                        .border(if (active) 2.dp else 1.dp, if (active) chrome.primary else chrome.outlineVariant, shape)
                        .selectable(selected = active, role = Role.RadioButton) { onSelect(theme) }
                        .testTag("colorTheme:${theme?.name ?: "PRISM"}").padding(8.dp)) {
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(Color(colors.background)).padding(6.dp),
                            horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.width(28.dp).height(18.dp).background(Color(colors.surfaceContainer), RoundedCornerShape(4.dp)))
                            Box(Modifier.size(12.dp).background(Color(theme?.fill ?: customAccent), CircleShape))
                            Box(Modifier.size(12.dp).background(Color(theme?.highlight ?: colors.primary), CircleShape))
                        }
                        Row(Modifier.padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = active, onClick = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(stringResource(themeLabel(theme)), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

private fun themeLabel(theme: ColorTheme?): Int = when (theme) {
    null -> R.string.app_name
    ColorTheme.NIGHT_OWL -> R.string.theme_night_owl
    ColorTheme.VAMPIRE -> R.string.theme_vampire
    ColorTheme.POLAR_BEAR -> R.string.theme_polar_bear
    ColorTheme.DEEP_SEA -> R.string.theme_deep_sea
    ColorTheme.WOODLAND -> R.string.theme_woodland
    ColorTheme.MIDNIGHT_SNACK -> R.string.theme_midnight_snack
    ColorTheme.SUNBURN -> R.string.theme_sunburn
    ColorTheme.MATRIX -> R.string.theme_matrix
    ColorTheme.GRAPHITE -> R.string.theme_graphite
    ColorTheme.MIDNIGHT_INK -> R.string.theme_midnight_ink
}
