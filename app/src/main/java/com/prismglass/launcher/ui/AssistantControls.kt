package com.prismglass.launcher.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.prismglass.launcher.R
import com.prismglass.launcher.assistant.AssistantBackend
import com.prismglass.launcher.home.LauncherViewModel

@Composable
fun AssistantControls(model: LauncherViewModel, onOpen: () -> Unit) {
    val settings = LocalLauncherPreferences.current.assistant
    val hasToken by model.hasHaToken.collectAsStateWithLifecycle()
    val hasKey by model.hasAiKey.collectAsStateWithLifecycle()
    var token by remember { mutableStateOf("") }
    var agent by remember(settings.haAgentId) { mutableStateOf(settings.haAgentId) }

    Text(stringResource(R.string.assistant_intro), style = MaterialTheme.typography.bodyMedium)
    Button(onClick = onOpen, modifier = Modifier.padding(vertical = 8.dp).testTag("assistantOpen")) { Text(stringResource(R.string.assistant_open)) }
    Text(stringResource(R.string.assistant_backend), style = MaterialTheme.typography.titleMedium)
    RadioRow(stringResource(R.string.assistant_backend_gemini), settings.backend == AssistantBackend.GEMINI, "assistantGemini") {
        model.updatePreferences { it.copy(assistant = it.assistant.copy(backend = AssistantBackend.GEMINI)) }
    }
    if (settings.backend == AssistantBackend.GEMINI && !hasKey) Text(stringResource(R.string.assistant_needs_key), style = MaterialTheme.typography.bodySmall)
    RadioRow(stringResource(R.string.assistant_backend_ha), settings.backend == AssistantBackend.HOME_ASSISTANT, "assistantHa") {
        model.updatePreferences { it.copy(assistant = it.assistant.copy(backend = AssistantBackend.HOME_ASSISTANT)) }
    }
    Toggle(stringResource(R.string.assistant_speak), settings.speak, "assistantSpeak") { value ->
        model.updatePreferences { it.copy(assistant = it.assistant.copy(speak = value)) }
    }
    HorizontalDivider(Modifier.padding(vertical = 8.dp))
    Text(stringResource(R.string.assistant_ha_title), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.assistant_ha_hint), style = MaterialTheme.typography.bodySmall)
    if (hasToken) Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.assistant_ha_token_stored), Modifier.weight(1f))
        TextButton(onClick = model::clearHaToken) { Text(stringResource(R.string.ai_key_clear)) }
    } else {
        OutlinedTextField(token, { token = it.take(512) }, label = { Text(stringResource(R.string.assistant_ha_token)) }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth().testTag("haTokenInput"))
        TextButton(onClick = { model.saveHaToken(token); token = "" }, enabled = token.isNotBlank()) { Text(stringResource(R.string.ai_key_save)) }
    }
    OutlinedTextField(agent, { agent = it.take(80) }, label = { Text(stringResource(R.string.assistant_ha_agent)) }, singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("haAgent"))
    TextButton(onClick = { model.updatePreferences { it.copy(assistant = it.assistant.copy(haAgentId = agent.trim())) } }) { Text(stringResource(R.string.save)) }
    Text(stringResource(R.string.assistant_privacy), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
}
