package com.prismglass.launcher.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.ContactsContract
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.prismglass.launcher.R
import com.prismglass.launcher.home.LauncherViewModel
import com.prismglass.launcher.search.Calculator
import com.prismglass.launcher.search.HaEntities
import com.prismglass.launcher.search.SettingsShortcuts

private data class ContactHit(val id: Long, val lookup: String, val name: String)

/** Extra results under the app grid while searching: calculator, settings, contacts, Home Assistant. */
@Composable
fun SearchResults(query: String, model: LauncherViewModel) {
    val prefs = LocalLauncherPreferences.current
    val context = LocalContext.current
    val shadow = Shadow(Color.Black, blurRadius = 4f)
    val calc = remember(query) { Calculator.evaluate(query) }
    val settings = remember(query) { SettingsShortcuts.matching(query) }
    val contactsAllowed = prefs.searchContacts &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
    val contacts by produceState(emptyList<ContactHit>(), query, contactsAllowed) {
        value = if (!contactsAllowed || query.isBlank()) emptyList() else withContext(Dispatchers.IO) { queryContacts(context, query) }
    }
    LaunchedEffect(prefs.searchHa) { if (prefs.searchHa) model.refreshHaEntities() }
    val entities by model.haEntities.collectAsStateWithLifecycle()
    val ha = remember(entities, query, prefs.searchHa) { if (prefs.searchHa) HaEntities.matching(entities, query) else emptyList() }

    Column(Modifier.fillMaxWidth().testTag("searchResults")) {
        calc?.let { value ->
            Section(stringResource(R.string.search_calculator), shadow)
            val text = Calculator.format(value)
            ResultRow("= $text", stringResource(R.string.search_copy), "calc") {
                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("wynik", text))
                Toast.makeText(context, R.string.search_copied, Toast.LENGTH_SHORT).show()
            }
        }
        if (settings.isNotEmpty()) {
            Section(stringResource(R.string.search_settings), shadow)
            settings.forEach { s -> ResultRow(s.label, null, "setting:${s.action}") {
                runCatching { context.startActivity(Intent(s.action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    .onFailure { Toast.makeText(context, R.string.search_unavailable, Toast.LENGTH_SHORT).show() }
            } }
        }
        if (contacts.isNotEmpty()) {
            Section(stringResource(R.string.search_contacts), shadow)
            contacts.forEach { c -> ResultRow(c.name, null, "contact:${c.id}") {
                val uri = ContactsContract.Contacts.getLookupUri(c.id, c.lookup)
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            } }
        }
        if (ha.isNotEmpty()) {
            Section(stringResource(R.string.search_ha), shadow)
            ha.forEach { e -> ResultRow(e.name, e.state + if (e.toggleable) " · " + stringResource(if (e.service == "toggle") R.string.search_ha_action_toggle else R.string.search_ha_run) else "",
                "ha:${e.id}", enabled = e.toggleable) { model.toggleHaEntity(e) } }
        }
    }
}

@Composable
private fun Section(title: String, shadow: Shadow) {
    Text(title, style = MaterialTheme.typography.labelLarge.copy(shadow = shadow), modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
}

@Composable
private fun ResultRow(title: String, detail: String?, tag: String, enabled: Boolean = true, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(enabled = enabled, onClick = onClick).padding(horizontal = 8.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall)
    }
}

private fun queryContacts(context: Context, query: String): List<ContactHit> = runCatching {
    val projection = arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.LOOKUP_KEY, ContactsContract.Contacts.DISPLAY_NAME_PRIMARY)
    val like = "%" + query.trim().take(40).replace("%", "").replace("_", "") + "%"
    context.contentResolver.query(ContactsContract.Contacts.CONTENT_URI, projection,
        "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} LIKE ?", arrayOf(like),
        "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} ASC")?.use { c ->
        buildList { while (c.moveToNext() && size < 6) add(ContactHit(c.getLong(0), c.getString(1).orEmpty(), c.getString(2).orEmpty())) }
    }.orEmpty()
}.getOrDefault(emptyList())
