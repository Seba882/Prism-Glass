package com.prismglass.launcher.ui

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.prismglass.launcher.R
import com.prismglass.launcher.assistant.AssistantBackend
import com.prismglass.launcher.home.LauncherViewModel
import java.util.Locale

/** Polish chat with Gemini or Home Assistant Assist, with Android speech recognition and optional spoken replies. */
@Composable
fun AssistantScreen(model: LauncherViewModel, onClose: () -> Unit) {
    val prefs = LocalLauncherPreferences.current
    val messages by model.chat.collectAsStateWithLifecycle()
    val busy by model.chatBusy.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var input by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    // Text-to-speech in Polish, created only when spoken replies are enabled.
    val tts = remember(prefs.assistant.speak) {
        if (!prefs.assistant.speak) null else {
            var engine: TextToSpeech? = null
            engine = TextToSpeech(context.applicationContext) { status -> if (status == TextToSpeech.SUCCESS) engine?.language = Locale.forLanguageTag("pl-PL") }
            engine
        }
    }
    DisposableEffect(tts) { onDispose { tts?.stop(); tts?.shutdown() } }
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
        messages.lastOrNull()?.takeIf { !it.fromUser && !it.error }?.let { tts?.speak(it.text, TextToSpeech.QUEUE_FLUSH, null, "reply") }
    }
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val text = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (result.resultCode == Activity.RESULT_OK && !text.isNullOrBlank()) model.sendChat(text)
    }
    val listeningPrompt = stringResource(R.string.assistant_listening)
    val speechIntent = remember(listeningPrompt) {
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pl-PL")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, listeningPrompt)
    }
    val canListen = remember { speechIntent.resolveActivity(context.packageManager) != null }
    fun send() { if (input.isNotBlank()) { model.sendChat(input); input = "" } }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // Solid surface: chat text must stay readable over any wallpaper or dialog behind it.
        Surface(Modifier.fillMaxWidth(.96f).fillMaxHeight(.9f).testTag("assistant"), shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 6.dp) {
            Column(Modifier.padding(16.dp).imePadding()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.assistant_title), style = MaterialTheme.typography.headlineSmall)
                        Text(stringResource(if (prefs.assistant.backend == AssistantBackend.GEMINI) R.string.assistant_backend_gemini else R.string.assistant_backend_ha),
                            style = MaterialTheme.typography.labelMedium)
                    }
                    TextButton(onClick = model::newChat, enabled = messages.isNotEmpty() && !busy) { Text(stringResource(R.string.assistant_new)) }
                    TextButton(onClick = onClose, modifier = Modifier.testTag("assistantClose")) { Text(stringResource(R.string.close)) }
                }
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState, verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 8.dp)) {
                    if (messages.isEmpty()) item { Text(stringResource(R.string.assistant_hint), style = MaterialTheme.typography.bodyMedium) }
                    items(messages) { message ->
                        Box(Modifier.fillMaxWidth(), contentAlignment = if (message.fromUser) Alignment.CenterEnd else Alignment.CenterStart) {
                            Text(message.text, Modifier.widthIn(max = 300.dp)
                                .background(when {
                                    message.error -> MaterialTheme.colorScheme.errorContainer
                                    message.fromUser -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.surface
                                }, RoundedCornerShape(16.dp)).padding(horizontal = 12.dp, vertical = 8.dp),
                                color = when {
                                    message.error -> MaterialTheme.colorScheme.onErrorContainer
                                    message.fromUser -> MaterialTheme.colorScheme.onPrimary
                                    else -> MaterialTheme.colorScheme.onSurface
                                })
                        }
                    }
                    if (busy) item { CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(value = input, onValueChange = { value: String -> input = value.take(2000) }, modifier = Modifier.weight(1f).testTag("assistantInput"),
                        placeholder = { Text(stringResource(R.string.assistant_placeholder)) }, maxLines = 4,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { send() }))
                    if (canListen) TextButton(onClick = { runCatching { speech.launch(speechIntent) } }, enabled = !busy,
                        modifier = Modifier.testTag("assistantMic")) { Text("🎤") }
                    TextButton(onClick = ::send, enabled = !busy && input.isNotBlank(), modifier = Modifier.testTag("assistantSend")) {
                        Text(stringResource(R.string.assistant_send))
                    }
                }
            }
        }
    }
}
