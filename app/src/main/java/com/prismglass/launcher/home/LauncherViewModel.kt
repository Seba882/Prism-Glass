package com.prismglass.launcher.home

import android.app.Application
import android.appwidget.AppWidgetHost
import android.os.Bundle
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.asStateFlow
import com.prismglass.launcher.backup.*
import com.prismglass.launcher.pet.PetRepository
import com.prismglass.launcher.pet.petDataStore
import java.io.File
import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filterNotNull
import com.prismglass.launcher.R
import com.prismglass.launcher.settings.*
import com.prismglass.launcher.widgets.PendingWidget
import com.prismglass.launcher.widgets.WIDGET_HOST_ID
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.prismglass.launcher.workspace.*
import com.prismglass.launcher.apps.AppsRepository
import com.prismglass.launcher.apps.DrawerFolderCategory
import com.prismglass.launcher.apps.LauncherApp
import com.prismglass.launcher.apps.replacementAppKeys
import com.prismglass.launcher.apps.recentAppsDataStore
import com.prismglass.launcher.ai.AiException
import com.prismglass.launcher.ai.FolderPlanner
import com.prismglass.launcher.ai.FolderSuggestion
import com.prismglass.launcher.ai.messageRes
import com.prismglass.launcher.ha.HaAppLaunchEvent
import com.prismglass.launcher.ha.HaConnection
import com.prismglass.launcher.ha.HaSettings
import com.prismglass.launcher.ha.readConnectedWifiSsid

data class AppsState(val apps: List<LauncherApp> = emptyList(), val loading: Boolean = true, val failed: Boolean = false, val revision: Long = 0)

@OptIn(ExperimentalCoroutinesApi::class)
class LauncherViewModel(application: Application, private val savedStateHandle: SavedStateHandle) : AndroidViewModel(application) {
    val preferencesRepository = PreferencesRepository(application.launcherDataStore)
    private val notices = Channel<Int>(Channel.BUFFERED)
    val notifications = notices.receiveAsFlow()
    private val mutableHaRefresh = MutableStateFlow(0)
    val haRefresh = mutableHaRefresh.asStateFlow()
    fun refreshHa() { mutableHaRefresh.value++ }
    private val mutableDiscoverRefresh = MutableStateFlow(0)
    val discoverRefresh = mutableDiscoverRefresh.asStateFlow()
    fun refreshDiscover() { mutableDiscoverRefresh.value++ }
    val preferences = preferencesRepository.data.catch { error ->
        if (error is CancellationException) throw error
        notices.send(R.string.preferences_read_error)
        emit(LauncherPreferences())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LauncherPreferences())
    val pendingWidget = savedStateHandle.getStateFlow<Bundle?>("pending_widget", null)
    fun pending(): PendingWidget? = pendingWidget.value?.let(PendingWidget::from)
    fun setPending(value: PendingWidget?) { savedStateHandle["pending_widget"] = value?.bundle() }
    fun notify(resource: Int) { notices.trySend(resource) }
    fun updatePreferences(transform: (LauncherPreferences) -> LauncherPreferences) {
        viewModelScope.launch {
            try { edits.withLock { backupRestorer.recover(); preferencesRepository.update(transform) } }
            catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { notices.send(R.string.preferences_save_error) }
        }
    }
    private suspend fun requireUnlocked() {
        if (preferencesRepository.data.first().locked) throw LayoutRejected(LayoutRejected.Reason.LOCKED)
    }
    private val widgetCommits = mutableSetOf<Int>()
    fun cancelWidget() {
        val pending = pending() ?: return
        if (pending.id in widgetCommits) return
        if (!pending.configureOnly) releaseWidgetId(pending.id)
        setPending(null)
    }
    private fun releaseWidgetId(id: Int) {
        runCatching { AppWidgetHost(getApplication(), WIDGET_HOST_ID).deleteAppWidgetId(id) }
    }
    fun commitWidget() {
        val pending = pending() ?: return
        if (pending.configureOnly) { setPending(null); return }
        if (!widgetCommits.add(pending.id)) return
        setPending(pending.copy(stage = "commit"))
        viewModelScope.launch {
            edits.withLock {
                var oldId: Int? = null
                try {
                    backupRestorer.recover()
                    if (pending.replaceId == null) requireUnlocked()
                    layoutRepository.edit { state ->
                        oldId = state.items.find { it.id == pending.replaceId }?.widgetId
                        if (state.items.any { it.widgetId == pending.id }) state else LayoutEngine.addWidget(state, pending.id, pending.provider, pending.label,
                            pending.spanX, pending.spanY, pending.page, pending.replaceId)
                    }
                    if (oldId != null && oldId != pending.id) releaseWidgetId(oldId!!)
                } catch (cancel: CancellationException) { throw cancel }
                catch (error: Exception) {
                    releaseWidgetId(pending.id)
                    messages.send((error as? LayoutRejected)?.reason)
                } finally { widgetCommits.remove(pending.id); if (this@LauncherViewModel.pending()?.id == pending.id) setPending(null) }
            }
        }
    }
    private data class UndoStep(val id: Long, val before: LayoutState, val after: LayoutState)
    private var lastEdit: UndoStep? = null
    private var nextEditId = 0L
    private val undoEvent = MutableStateFlow<Long?>(null)
    val undoAvailable = undoEvent.asStateFlow()

    // Keep snapshots only for operations whose Android widget bindings remain valid.
    private suspend fun userEdit(undoable: Boolean = true, transform: (LayoutState) -> LayoutState) {
        var step: UndoStep? = null
        var changed = false
        layoutRepository.edit { before ->
            val after = transform(before)
            if (before != after) {
                changed = true
                if (undoable && before.items.mapNotNull { it.widgetId }.toSet() == after.items.mapNotNull { it.widgetId }.toSet())
                    step = UndoStep(++nextEditId, before, after)
            }
            after
        }
        if (changed) {
            lastEdit = step
            undoEvent.value = step?.id
        }
    }

    fun dismissUndo(id: Long) {
        if (lastEdit?.id == id) { lastEdit = null; undoEvent.value = null }
    }

    fun undo(id: Long) {
        viewModelScope.launch { edits.withLock {
            val step = lastEdit?.takeIf { it.id == id } ?: return@withLock
            try {
                backupRestorer.recover()
                requireUnlocked()
                layoutRepository.edit { current ->
                    if (current.config == step.after.config && current.items.toSet() == step.after.items.toSet())
                        step.before
                    else throw LayoutRejected(LayoutRejected.Reason.INVALID)
                }
            } catch (cancel: CancellationException) { throw cancel }
            catch (error: Exception) { messages.send((error as? LayoutRejected)?.reason) }
            finally { dismissUndo(id) }
        } }
    }

    fun removeItem(id: String, undoable: Boolean = true) {
        viewModelScope.launch { edits.withLock {
            try {
                backupRestorer.recover()
                requireUnlocked()
                var widgetId: Int? = null
                userEdit(undoable) { state -> widgetId = state.items.find { it.id == id }?.widgetId; LayoutEngine.remove(state, id) }
                widgetId?.let(::releaseWidgetId)
            } catch (cancel: CancellationException) { throw cancel }
            catch (error: Exception) { messages.send((error as? LayoutRejected)?.reason) }
        } }
    }
    // Retained across configuration changes, deliberately fresh after process death.
    var hasHostedActivity = false
    val repository = AppsRepository(application)
    val layoutRepository = LayoutRepository(LayoutDatabase.get(application))
    private val restartLayout = MutableStateFlow(0)
    private val edits = Mutex()
    private val petPreferences = PetRepository(application.petDataStore)
    private val backupRestorer = BackupRestorer(layoutRepository, preferencesRepository,
        File(application.filesDir, "restore-pending.json"), ::releaseWidgetId, petPreferences)
    private val mutableBackup = MutableStateFlow(BackupState())
    val backup = mutableBackup.asStateFlow()
    fun dismissBackupPreview() { if(!mutableBackup.value.busy) mutableBackup.value = BackupState() }
    private fun backupWork(work: suspend () -> Unit) {
        if(mutableBackup.value.busy) return
        mutableBackup.value = mutableBackup.value.copy(busy = true, message = null)
        viewModelScope.launch {
            try { work() }
            catch(cancel: CancellationException) { throw cancel }
            catch(error: Exception) {
                mutableBackup.value = mutableBackup.value.copy(message = if(error is LayoutRejected && error.reason == LayoutRejected.Reason.LOCKED)
                    R.string.layout_locked else R.string.backup_error)
            } finally { mutableBackup.value = mutableBackup.value.copy(busy = false) }
        }
    }
    fun exportBackup(uri: Uri) = backupWork {
        require(uri.scheme == "content")
        withContext(Dispatchers.IO) {
            val bytes = edits.withLock {
                backupRestorer.recover()
                BackupCodec.encode(BackupCodec.capture(requireNotNull(layoutRepository.state.filterNotNull().first()),
                    preferencesRepository.data.first(), pet = petPreferences.settings.first()))
            }
            requireNotNull(getApplication<Application>().contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes); it.flush() }
        }
        mutableBackup.value = mutableBackup.value.copy(message = R.string.backup_exported)
    }
    fun inspectBackup(uri: Uri) {
        if(mutableBackup.value.busy) return
        mutableBackup.value = BackupState()
        backupWork {
        require(uri.scheme == "content")
        val document = withContext(Dispatchers.IO) {
            requireNotNull(getApplication<Application>().contentResolver.openInputStream(uri)).use { BackupCodec.decode(BackupCodec.read(it)) }
        }
        mutableBackup.value = mutableBackup.value.copy(preview = document)
        }
    }
    fun restoreBackup() {
        val document = mutableBackup.value.preview ?: return
        backupWork {
            edits.withLock {
                check(pending() == null) { "widget_pending" }
                val recovered = backupRestorer.recover()
                if(recovered != document) { requireUnlocked(); backupRestorer.restore(document) }
            }
            mutableBackup.value = BackupState(busy = true, message = R.string.backup_restored)
            notify(R.string.backup_restored)
        }
    }
    private val messages = Channel<LayoutRejected.Reason?>(Channel.BUFFERED)
    val layoutErrors = messages.receiveAsFlow()
    val workspace = restartLayout.flatMapLatest {
        layoutRepository.state.onStart {
            edits.withLock {
            backupRestorer.recover()
            layoutRepository.initialize()
            if (preferencesRepository.data.first().desktopRevision < 1) {
                layoutRepository.edit { LayoutEngine.resize(it, maxOf(6, it.config.columns), it.config.rows, maxOf(6, it.config.dockSlots)) }
                preferencesRepository.update { it.copy(desktopRevision = 1, dockBackground = false) }
            }
            }
        }
            .map { WorkspaceState(it) }
            .catch { error ->
                if (error is CancellationException) throw error
                emit(WorkspaceState(failed = true))
            }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WorkspaceState())
    private val refresh = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val state = merge(repository.changes, refresh).transform {
        val apps = try { repository.load() }
        catch (cancel: CancellationException) { throw cancel }
        catch (_: Exception) { emit(AppsState(loading = false, failed = true)); return@transform }
        edits.withLock { reconcileApps(apps) }
        emit(AppsState(apps = apps, loading = false, revision = repository.iconRevision))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppsState())

    fun setAutoAddNewApps(enabled: Boolean) {
        viewModelScope.launch {
            edits.withLock {
                try {
                    backupRestorer.recover()
                    val packages = if (enabled) repository.load().mapTo(HashSet()) { it.component.packageName } else emptySet()
                    preferencesRepository.setAutoAddNewApps(enabled, packages)
                    refresh()
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    notices.send(R.string.preferences_save_error)
                }
            }
        }
    }

    private suspend fun relinkUpdatedApps(apps: List<LauncherApp>, prefs: LauncherPreferences): LauncherPreferences {
        val installed = apps.mapTo(HashSet()) { it.key }
        val savedPreferences = prefs.savedAppKeys()
        val savedLayout = layoutRepository.state.first()?.items.orEmpty().mapNotNullTo(HashSet()) { it.appKey }
        val replacements = replacementAppKeys(savedLayout + savedPreferences, installed)
        if (replacements.isEmpty()) return prefs

        if (savedLayout.any { it in replacements }) {
            layoutRepository.edit { LayoutEngine.relinkAppKeys(it, replacements) }
            lastEdit = lastEdit?.let {
                it.copy(before = LayoutEngine.relinkAppKeys(it.before, replacements),
                    after = LayoutEngine.relinkAppKeys(it.after, replacements))
            }
        }
        if (savedPreferences.none { it in replacements }) return prefs
        return prefs.relinkAppKeys(replacements).also { updated -> preferencesRepository.update { updated } }
    }

    private suspend fun reconcileApps(apps: List<LauncherApp>) {
        try {
            backupRestorer.recover()
            val prefs = relinkUpdatedApps(apps, preferencesRepository.data.first())
            if (prefs.autoAddNewApps || prefs.aiFolders.enabled) {
                val byPackage = apps.distinctBy { it.component.packageName }.associateBy { it.component.packageName }
                val previous = preferencesRepository.knownAutoAddPackages()
                if (byPackage.keys != previous) {
                    if (previous != null && !prefs.locked) {
                        val added = byPackage.values.filter { it.component.packageName !in previous && it.key !in prefs.hiddenApps }
                        if (added.isNotEmpty() && prefs.aiFolders.enabled && !prefs.automaticDrawerFolders) {
                            // Keep network classification outside the edits lock.
                            viewModelScope.launch { sortIntoFolders(added, manual = false) }
                        } else if (added.isNotEmpty() && prefs.autoAddNewApps) {
                            layoutRepository.edit { start -> added.fold(start) { layout, app ->
                                LayoutEngine.addNewApp(layout, app.key, app.label)
                            } }
                        }
                    }
                    preferencesRepository.rememberAutoAddPackages(byPackage.keys.toSet())
                }
            }
            if (prefs.automaticDrawerFolders && !prefs.locked) {
                val classified = withContext(Dispatchers.Default) {
                    apps.associateWith {
                        DrawerFolderCategory.classify(it.label, it.component.packageName, it.category, it.isWork)
                    }
                }
                val grouped = classified.entries.asSequence().filterNot { it.key.key in prefs.hiddenApps }
                    .groupBy(keySelector = { it.value.title }, valueTransform = { (app, _) ->
                        ItemPayload(appKey = app.key, title = app.label.ifBlank { app.component.packageName })
                    })
                layoutRepository.edit { state ->
                    val filled = LayoutEngine.categorizeDrawerApps(state, DrawerFolderCategory.titles, grouped, DrawerFolderCategory.renamedTitles)
                    val revision = filled.config.drawerCategoryRevision
                    if (classified.isEmpty() || revision >= DrawerFolderCategory.RULE_REVISION) filled
                    else {
                        val corrections = buildMap {
                            for ((app, category) in classified) {
                                val former = DrawerFolderCategory.previousFolder(app.label, app.component.packageName,
                                    app.category, app.isWork, revision, category) ?: continue
                                put(app.key, former to category.title)
                            }
                        }
                        LayoutEngine.correctDrawerCategories(filled, DrawerFolderCategory.RULE_REVISION, corrections)
                    }
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            notices.send(R.string.layout_save_error)
        }
    }

    private val recentRepository = com.prismglass.launcher.apps.RecentAppsRepository(application.recentAppsDataStore)
    private val usageEdits = Mutex()
    val recentApps = recentRepository.data.catch { error -> if (error is CancellationException) throw error; emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val appUsage = recentRepository.usage.catch { error -> if (error is CancellationException) throw error; emit(emptyMap()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    fun launchApp(app: LauncherApp): Boolean {
        if (!repository.launch(app)) return false
        val prefs = preferences.value
        if (prefs.drawerRecentRow) viewModelScope.launch {
            try {
                usageEdits.withLock { if (preferencesRepository.data.first().drawerRecentRow) recentRepository.record(app.key) }
            } catch (cancel: CancellationException) { throw cancel } catch (_: Exception) {}
        }
        if (prefs.ha.enabled && app.key in prefs.haLaunchApps && hasHaToken.value) sendHaAppLaunchEvent(app)
        return true
    }
    fun setDrawerTopRow(mode: DrawerTopRow?) {
        viewModelScope.launch {
            try {
                usageEdits.withLock {
                    edits.withLock {
                        backupRestorer.recover()
                        preferencesRepository.update { it.copy(drawerRecentRow = mode != null, drawerTopRow = mode ?: it.drawerTopRow) }
                    }
                    if (mode == null) recentRepository.clear()
                }
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { notices.send(R.string.preferences_save_error) }
        }
    }

    // ---- AI folders (step 3): only NEW or unplaced apps are ever put into folders ----
    private val secrets = com.prismglass.launcher.ai.SecretStore(application)
    private val folderAssistant = com.prismglass.launcher.ai.FolderAssistant(application, secrets)
    private val mutableHasAiKey = MutableStateFlow(secrets.hasApiKey())
    val hasAiKey = mutableHasAiKey.asStateFlow()
    private val mutableSuggestions = MutableStateFlow<List<FolderSuggestion>>(emptyList())
    val folderSuggestions = mutableSuggestions.asStateFlow()
    data class AiStatus(val running: Boolean = false, val placed: Int = 0, val suggested: Int = 0, val error: AiException.Reason? = null)
    private val mutableAiStatus = MutableStateFlow(AiStatus())
    val aiStatus = mutableAiStatus.asStateFlow()

    // ---- Assistant (step 5): chat with Gemini or Home Assistant Assist ----
    private val assistantClient = com.prismglass.launcher.assistant.AssistantClient(secrets)
    private val mutableChat = MutableStateFlow<List<com.prismglass.launcher.assistant.ChatMessage>>(emptyList())
    val chat = mutableChat.asStateFlow()
    private val mutableChatBusy = MutableStateFlow(false)
    val chatBusy = mutableChatBusy.asStateFlow()
    private val mutableHasHaToken = MutableStateFlow(secrets.has(com.prismglass.launcher.ai.SecretStore.HA_TOKEN))
    val hasHaToken = mutableHasHaToken.asStateFlow()
    fun sendChat(text: String) {
        val trimmed = text.trim().take(2000)
        if (trimmed.isEmpty() || mutableChatBusy.value) return
        mutableChat.value = mutableChat.value + com.prismglass.launcher.assistant.ChatMessage(true, trimmed)
        mutableChatBusy.value = true
        viewModelScope.launch {
            val prefs = preferencesRepository.data.first()
            val reply = try {
                val ssid = if (prefs.assistant.backend == com.prismglass.launcher.assistant.AssistantBackend.HOME_ASSISTANT) haSsid(prefs.ha) else null
                val text = assistantClient.reply(mutableChat.value, prefs.assistant, prefs.ha, prefs.aiFolders.endpoint, prefs.aiFolders.model, ssid)
                com.prismglass.launcher.assistant.ChatMessage(false, text.ifBlank { getApplication<Application>().getString(R.string.assistant_empty) })
            } catch (cancel: CancellationException) { throw cancel }
            catch (failure: AiException) {
                com.prismglass.launcher.assistant.ChatMessage(false, getApplication<Application>().getString(assistantError(failure.reason, prefs.assistant.backend)), error = true)
            } catch (_: Exception) {
                com.prismglass.launcher.assistant.ChatMessage(false, getApplication<Application>().getString(R.string.ai_error_network), error = true)
            }
            mutableChat.value = mutableChat.value + reply
            mutableChatBusy.value = false
        }
    }
    // ---- Universal search: Home Assistant entities (cached for 60 s) ----
    private val mutableHaEntities = MutableStateFlow<List<com.prismglass.launcher.search.HaEntity>>(emptyList())
    val haEntities = mutableHaEntities.asStateFlow()
    private var haEntitiesAt = 0L
    private suspend fun haSsid(settings: HaSettings): String? =
        if (settings.connection == HaConnection.AUTO) withContext(Dispatchers.IO) { getApplication<Application>().readConnectedWifiSsid() }
        else null

    private fun sendHaAppLaunchEvent(app: LauncherApp) {
        viewModelScope.launch {
            try {
                val prefs = preferencesRepository.data.first()
                if (app.key !in prefs.haLaunchApps || !prefs.ha.enabled) return@launch
                val url = HaAppLaunchEvent.url(prefs.ha, haSsid(prefs.ha)) ?: return@launch
                val token = withContext(Dispatchers.IO) { secrets.get(com.prismglass.launcher.ai.SecretStore.HA_TOKEN) } ?: return@launch
                HaAppLaunchEvent.send(url, token, app.component.packageName)
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { notices.send(R.string.ha_launch_event_failed) }
        }
    }

    fun refreshHaEntities(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - haEntitiesAt < 60_000) return
        haEntitiesAt = now
        viewModelScope.launch {
            val prefs = preferencesRepository.data.first()
            if (!prefs.searchHa) return@launch
            val token = withContext(Dispatchers.IO) { secrets.get(com.prismglass.launcher.ai.SecretStore.HA_TOKEN) } ?: return@launch
            val url = com.prismglass.launcher.search.HaEntities.statesUrl(prefs.ha, haSsid(prefs.ha)) ?: return@launch
            try {
                val body = com.prismglass.launcher.ai.GeminiClassifier.request(url, mapOf("Authorization" to "Bearer $token"), null)
                mutableHaEntities.value = withContext(Dispatchers.Default) { com.prismglass.launcher.search.HaEntities.parse(body) }
            } catch (cancel: CancellationException) { throw cancel } catch (_: Exception) { haEntitiesAt = 0L }
        }
    }
    fun toggleHaEntity(entity: com.prismglass.launcher.search.HaEntity) {
        viewModelScope.launch {
            val prefs = preferencesRepository.data.first()
            val token = withContext(Dispatchers.IO) { secrets.get(com.prismglass.launcher.ai.SecretStore.HA_TOKEN) } ?: return@launch
            val url = com.prismglass.launcher.search.HaEntities.serviceUrl(prefs.ha, entity, haSsid(prefs.ha)) ?: return@launch
            try {
                com.prismglass.launcher.ai.GeminiClassifier.request(url, mapOf("Authorization" to "Bearer $token"), com.prismglass.launcher.search.HaEntities.serviceBody(entity))
                kotlinx.coroutines.delay(400); refreshHaEntities(force = true)
            } catch (cancel: CancellationException) { throw cancel } catch (_: Exception) { notices.send(R.string.search_ha_error) }
        }
    }

    fun newChat() { mutableChat.value = emptyList(); assistantClient.reset() }
    private fun assistantError(reason: AiException.Reason, backend: com.prismglass.launcher.assistant.AssistantBackend): Int =
        if (backend == com.prismglass.launcher.assistant.AssistantBackend.HOME_ASSISTANT) when (reason) {
            AiException.Reason.NO_KEY -> R.string.assistant_ha_no_token
            AiException.Reason.INSECURE_URL -> R.string.assistant_ha_no_url
            AiException.Reason.KEY_REJECTED -> R.string.assistant_ha_rejected
            else -> assistantGeneric(reason)
        } else when (reason) {
            AiException.Reason.NO_KEY -> R.string.assistant_gemini_no_key
            AiException.Reason.KEY_REJECTED -> R.string.assistant_gemini_rejected
            else -> assistantGeneric(reason)
        }
    private fun assistantGeneric(reason: AiException.Reason) = when (reason) {
        AiException.Reason.QUOTA -> R.string.assistant_quota
        AiException.Reason.RESPONSE -> R.string.assistant_bad_response
        AiException.Reason.INSECURE_URL -> R.string.ai_error_url
        else -> R.string.assistant_network
    }
    fun saveHaToken(value: String) {
        viewModelScope.launch {
            try { withContext(Dispatchers.IO) { secrets.set(com.prismglass.launcher.ai.SecretStore.HA_TOKEN, value) }; mutableHasHaToken.value = true; notices.send(R.string.assistant_ha_token_saved) }
            catch (cancel: CancellationException) { throw cancel } catch (_: Exception) { notices.send(R.string.ai_key_error) }
        }
    }
    fun clearHaToken() {
        viewModelScope.launch { withContext(Dispatchers.IO) { secrets.clear(com.prismglass.launcher.ai.SecretStore.HA_TOKEN) }; mutableHasHaToken.value = false }
    }


    fun setAiFolders(enabled: Boolean) {
        viewModelScope.launch {
            edits.withLock {
                try {
                    backupRestorer.recover()
                    val packages = if (enabled) repository.load().mapTo(HashSet()) { it.component.packageName } else emptySet()
                    preferencesRepository.setAiFolders(enabled, packages)
                    if (!enabled) mutableSuggestions.value = emptyList()
                } catch (cancel: CancellationException) { throw cancel }
                catch (_: Exception) { notices.send(R.string.preferences_save_error) }
            }
        }
    }
    fun saveAiKey(value: String) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { secrets.setApiKey(value) }
                mutableHasAiKey.value = true; notices.send(R.string.ai_key_saved)
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { notices.send(R.string.ai_key_error) }
        }
    }
    fun clearAiKey() {
        viewModelScope.launch { withContext(Dispatchers.IO) { secrets.clear() }; mutableHasAiKey.value = false }
    }
    /** Manual action: classify every app that is not placed anywhere on the desktop, dock or in a folder. */
    fun assignUnassigned() {
        viewModelScope.launch {
            val prefs = preferencesRepository.data.first()
            if (prefs.locked) { messages.send(LayoutRejected.Reason.LOCKED); return@launch }
            val layout = layoutRepository.state.filterNotNull().first()
            sortIntoFolders(FolderPlanner.unassigned(state.value.apps.ifEmpty { repository.load() }, layout, prefs.hiddenApps), manual = true)
        }
    }
    private suspend fun sortIntoFolders(apps: List<LauncherApp>, manual: Boolean) {
        if (apps.isEmpty()) { if (manual) mutableAiStatus.value = AiStatus(); return }
        mutableAiStatus.value = AiStatus(running = true)
        try {
            val prefs = preferencesRepository.data.first()
            val plan = folderAssistant.plan(apps, layoutRepository.state.filterNotNull().first(), prefs.aiFolders)
            var placed = 0
            edits.withLock {
                backupRestorer.recover()
                if (preferencesRepository.data.first().locked) return@withLock
                layoutRepository.edit { start ->
                    var layout = start
                    plan.place.forEach { (app, choice) ->
                        val next = runCatching { LayoutEngine.addAppToFolder(layout, app.key, app.label, choice.folderId) }.getOrDefault(layout)
                        if (next !== layout) placed++
                        layout = next
                    }
                    // Without a folder proposal, a new app falls back to the regular "add to desktop" behaviour.
                    if (!manual && prefs.autoAddNewApps) plan.unmatched.forEach { app -> layout = LayoutEngine.addNewApp(layout, app.key, app.label) }
                    layout
                }
            }
            mutableSuggestions.value = (mutableSuggestions.value.filterNot { old -> plan.suggest.any { it.appKey == old.appKey } } + plan.suggest)
            mutableAiStatus.value = AiStatus(placed = placed, suggested = plan.suggest.size, error = plan.aiError)
            plan.aiError?.let { notices.send(it.messageRes()) }
        } catch (cancel: CancellationException) { throw cancel }
        catch (_: Exception) {
            mutableAiStatus.value = AiStatus(error = AiException.Reason.RESPONSE)
            notices.send(R.string.layout_save_error)
        }
    }
    fun acceptSuggestion(suggestion: FolderSuggestion, folderId: String = suggestion.folderId) {
        mutableSuggestions.value = mutableSuggestions.value.filterNot { it.appKey == suggestion.appKey }
        editLayout { LayoutEngine.addAppToFolder(it, suggestion.appKey, suggestion.label, folderId) }
    }
    private val mutableAiTest = MutableStateFlow<Pair<Boolean, Int>?>(null) // running?, message
    val aiTest = mutableAiTest.asStateFlow()
    fun testAi() {
        viewModelScope.launch {
            mutableAiTest.value = true to R.string.ai_test_running
            val settings = preferencesRepository.data.first().aiFolders
            mutableAiTest.value = false to try {
                com.prismglass.launcher.ai.GeminiClassifier(settings.endpoint, settings.model) { secrets.apiKey() }.testConnection()
                R.string.ai_test_ok
            } catch (cancel: CancellationException) { throw cancel }
            catch (failure: AiException) { failure.reason.messageRes() }
            catch (_: Exception) { R.string.ai_error_network }
        }
    }
    fun acceptSuggestions(selected: List<FolderSuggestion>) {
        if (selected.isEmpty()) return
        val keys = selected.mapTo(HashSet()) { it.appKey }
        mutableSuggestions.value = mutableSuggestions.value.filterNot { it.appKey in keys }
        editLayout { start -> selected.fold(start) { layout, s -> runCatching { LayoutEngine.addAppToFolder(layout, s.appKey, s.label, s.folderId) }.getOrDefault(layout) } }
    }
    /** Accepts every pending proposal in one layout edit. */
    fun acceptAllSuggestions() {
        val all = mutableSuggestions.value
        if (all.isEmpty()) return
        mutableSuggestions.value = emptyList()
        editLayout { start ->
            all.fold(start) { layout, s -> runCatching { LayoutEngine.addAppToFolder(layout, s.appKey, s.label, s.folderId) }.getOrDefault(layout) }
        }
    }
    fun dismissSuggestion(suggestion: FolderSuggestion) {
        mutableSuggestions.value = mutableSuggestions.value.filterNot { it.appKey == suggestion.appKey }
        viewModelScope.launch {
            if (preferencesRepository.data.first().autoAddNewApps) editLayout { LayoutEngine.addNewApp(it, suggestion.appKey, suggestion.label) }
        }
    }
    fun refresh() { refresh.tryEmit(Unit) }
    fun retryLayout() { restartLayout.value++ }

    fun editLayout(transform: (LayoutState) -> LayoutState) {
        viewModelScope.launch {
            edits.withLock {
                try { backupRestorer.recover(); requireUnlocked(); userEdit(transform = transform) }
                catch (cancel: CancellationException) { throw cancel }
                catch (error: Exception) { messages.send((error as? LayoutRejected)?.reason) }
            }
        }
    }
    fun place(payload: ItemPayload, slot: Slot, merge: Boolean = true) {
        if (!payload.fromShelf) {
            editLayout { LayoutEngine.place(it, payload, slot, merge) }
            return
        }
        val key = requireNotNull(payload.appKey)
        viewModelScope.launch { edits.withLock {
            try {
                backupRestorer.recover()
                requireUnlocked()
                if (key !in preferencesRepository.data.first().shelf) return@withLock
                // Save the destination before removing the original shortcut.
                withContext(NonCancellable) {
                    userEdit(undoable = false) { layout ->
                        if (layout.at(slot.container, slot.position)?.appKey == key) layout
                        else LayoutEngine.place(layout, payload, slot, merge)
                    }
                    preferencesRepository.update { it.copy(shelf = it.shelf.copy(apps = it.shelf.apps - key)) }
                }
            } catch (cancel: CancellationException) { throw cancel }
            catch (error: Exception) { messages.send((error as? LayoutRejected)?.reason) }
        } }
    }

    fun moveToShelf(payload: ItemPayload, anchor: String?, after: Boolean) {
        val key = requireNotNull(payload.appKey)
        viewModelScope.launch { edits.withLock {
            try {
                backupRestorer.recover()
                requireUnlocked()
                val prefs = preferencesRepository.data.first()
                if (!prefs.shelf.enabled || payload.fromShelf && key !in prefs.shelf) return@withLock
                if (key !in prefs.shelf) {
                    val visible = state.value.apps.count { it.key in prefs.shelf && it.key !in prefs.hiddenApps }
                    if (!prefs.shelf.canAccept(key) || visible >= prefs.shelf.capacity) throw LayoutRejected(LayoutRejected.Reason.FULL)
                }
                val itemId = payload.itemId
                if (itemId != null && layoutRepository.state.first()?.items?.none { it.id == itemId && it.appKey == key } != false) return@withLock
                val next = prefs.shelf.insert(key, anchor, after)
                withContext(NonCancellable) {
                    if (next != prefs.shelf) preferencesRepository.update { it.copy(shelf = next) }
                    if (itemId != null) userEdit(undoable = false) { LayoutEngine.remove(it, itemId) }
                }
            } catch (cancel: CancellationException) { throw cancel }
            catch (error: Exception) { messages.send((error as? LayoutRejected)?.reason) }
        } }
    }
    fun add(payload: ItemPayload, container: String) = editLayout { LayoutEngine.place(it, payload, LayoutEngine.firstFree(it, container)) }
    private suspend fun cleanupRemovedPackage(packageName: String) {
        val absent = withContext(Dispatchers.IO) {
            try { getApplication<Application>().packageManager.getApplicationInfo(packageName, 0); false }
            catch (_: android.content.pm.PackageManager.NameNotFoundException) { true }
            catch (_: RuntimeException) { false }
        }
        if (!absent) return
        edits.withLock {
            try {
                backupRestorer.recover()
                layoutRepository.edit { LayoutEngine.removePackage(it, packageName) }
                com.prismglass.launcher.apps.UninstallJournal.clear(getApplication(), packageName)
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { notices.send(R.string.layout_save_error) }
        }
    }
    fun reconcilePendingUninstall() {
        val name = com.prismglass.launcher.apps.UninstallJournal.pending(getApplication()) ?: return
        viewModelScope.launch { cleanupRemovedPackage(name) }
    }
    init { viewModelScope.launch { repository.removedPackages.collect { cleanupRemovedPackage(it) } } }
}

data class WorkspaceState(val layout: LayoutState? = null, val failed: Boolean = false)



