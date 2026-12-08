package com.prismglass.launcher.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.prismglass.launcher.R
import com.prismglass.launcher.ai.messageRes
import com.prismglass.launcher.ai.GeminiClassifier
import com.prismglass.launcher.home.LauncherViewModel

@Composable
fun AiFolderControls(model: LauncherViewModel) {
    val prefs = LocalLauncherPreferences.current
    val ai = prefs.aiFolders
    val hasKey by model.hasAiKey.collectAsStateWithLifecycle()
    val status by model.aiStatus.collectAsStateWithLifecycle()
    val test by model.aiTest.collectAsStateWithLifecycle()
    val workspace by model.workspace.collectAsStateWithLifecycle()
    val folders = workspace.layout?.items.orEmpty().filter { it.isFolder && !it.container.startsWith("folder:") }.sortedBy { it.title.lowercase() }
    var keyInput by remember { mutableStateOf("") }
    var endpoint by remember(ai.endpoint) { mutableStateOf(ai.endpoint) }
    var modelName by remember(ai.model) { mutableStateOf(ai.model) }

    Text(stringResource(R.string.ai_folders_intro), style = MaterialTheme.typography.bodyMedium)
    Toggle(stringResource(R.string.ai_folders_enabled), ai.enabled, "aiFoldersEnabled", model::setAiFolders)
    Toggle(stringResource(R.string.ai_offline_only), ai.offlineOnly, "aiOfflineOnly") { value ->
        model.updatePreferences { it.copy(aiFolders = it.aiFolders.copy(offlineOnly = value)) }
    }
    HorizontalDivider(Modifier.padding(vertical = 8.dp))
    Text(stringResource(R.string.ai_key_title), style = MaterialTheme.typography.titleMedium)
    if (hasKey) Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.ai_key_stored), Modifier.weight(1f))
        TextButton(onClick = model::clearAiKey, modifier = Modifier.testTag("aiKeyClear")) { Text(stringResource(R.string.ai_key_clear)) }
    } else {
        OutlinedTextField(keyInput, { keyInput = it.take(256) }, label = { Text(stringResource(R.string.ai_key_label)) },
            singleLine = true, visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth().testTag("aiKeyInput"))
        TextButton(onClick = { model.saveAiKey(keyInput); keyInput = "" }, enabled = keyInput.isNotBlank(),
            modifier = Modifier.testTag("aiKeySave")) { Text(stringResource(R.string.ai_key_save)) }
    }
    Text(stringResource(R.string.ai_key_hint), style = MaterialTheme.typography.bodySmall)
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = model::testAi, enabled = hasKey && test?.first != true, modifier = Modifier.testTag("aiTest")) {
            Text(stringResource(R.string.ai_test))
        }
        test?.let { (running, message) ->
            if (running) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Text(stringResource(message), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 6.dp),
                color = if (!running && message != R.string.ai_test_ok) MaterialTheme.colorScheme.error else LocalContentColor.current)
        }
    }
    HorizontalDivider(Modifier.padding(vertical = 8.dp))
    Text(stringResource(R.string.ai_provider_title), style = MaterialTheme.typography.titleMedium)
    OutlinedTextField(endpoint, { endpoint = it.take(256) }, label = { Text(stringResource(R.string.ai_endpoint)) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
        isError = !endpoint.trim().startsWith("https://"), modifier = Modifier.fillMaxWidth().testTag("aiEndpoint"))
    OutlinedTextField(modelName, { modelName = it.take(64) }, label = { Text(stringResource(R.string.ai_model)) }, singleLine = true,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false), modifier = Modifier.fillMaxWidth().testTag("aiModel"))
    Row {
        TextButton(onClick = {
            model.updatePreferences { it.copy(aiFolders = it.aiFolders.copy(endpoint = endpoint.trim(), model = modelName.trim())) }
        }, enabled = endpoint.trim().startsWith("https://") && modelName.isNotBlank(), modifier = Modifier.testTag("aiProviderSave")) {
            Text(stringResource(R.string.ai_provider_save))
        }
        TextButton(onClick = {
            endpoint = GeminiClassifier.DEFAULT_ENDPOINT; modelName = GeminiClassifier.DEFAULT_MODEL
            model.updatePreferences { it.copy(aiFolders = it.aiFolders.copy(endpoint = endpoint, model = modelName)) }
        }) { Text(stringResource(R.string.ai_provider_reset)) }
    }
    HorizontalDivider(Modifier.padding(vertical = 8.dp))
    Button(onClick = model::assignUnassigned, enabled = !status.running, modifier = Modifier.testTag("aiAssignUnassigned")) {
        Text(stringResource(R.string.ai_assign_unassigned))
    }
    when {
        status.running -> Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            Text(stringResource(R.string.ai_working), Modifier.padding(start = 8.dp))
        }
        status.placed > 0 || status.suggested > 0 || status.error != null -> {
            Text(stringResource(R.string.ai_result, status.placed, status.suggested), style = MaterialTheme.typography.bodySmall)
            status.error?.let { Text(stringResource(it.messageRes()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        }
    }
    if (folders.isNotEmpty()) {
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Text(stringResource(R.string.ai_shared_folders), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.ai_shared_folders_hint), style = MaterialTheme.typography.bodySmall)
        folders.forEach { folder ->
            Toggle(folder.title, folder.id !in ai.excludedFolders, "aiShare:${folder.id}") { share ->
                model.updatePreferences { p -> p.copy(aiFolders = p.aiFolders.copy(excludedFolders =
                    if (share) p.aiFolders.excludedFolders - folder.id else p.aiFolders.excludedFolders + folder.id)) }
            }
        }
    }
    Text(stringResource(R.string.ai_privacy), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
}
