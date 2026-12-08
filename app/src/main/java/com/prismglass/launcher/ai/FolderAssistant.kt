package com.prismglass.launcher.ai

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.prismglass.launcher.apps.LauncherApp
import com.prismglass.launcher.settings.AiFolderSettings
import com.prismglass.launcher.workspace.LayoutState

data class FolderSuggestion(
    val appKey: String, val label: String, val folderId: String, val folderTitle: String,
    val confidence: Double, val source: ClassificationSource,
)

/** Result of one sorting run: confident placements and proposals that need the user's tap. */
data class FolderPlan(
    val place: List<Pair<LauncherApp, Classification>>,
    val suggest: List<FolderSuggestion>,
    val unmatched: List<LauncherApp>,
    val aiError: AiException.Reason? = null,
)

object FolderPlanner {
    /** AI wins over offline; when both agree the higher confidence is kept. */
    fun merge(ai: Classification?, offline: Classification?): Classification? = when {
        ai == null -> offline
        offline == null -> ai
        ai.folderId == offline.folderId -> if (offline.confidence > ai.confidence) offline else ai
        else -> ai
    }

    /** Top-level folders only (nested folders are not allowed by the layout engine). */
    fun folders(layout: LayoutState): List<FolderDescriptor> = layout.items
        .filter { it.isFolder && !it.container.startsWith("folder:") }
        .map { folder -> FolderDescriptor(folder.id, folder.title, layout.children(folder.id).mapNotNull { child ->
            child.appKey?.let { AppDescriptor(it, child.title, packageOf(it)) } }) }

    fun shareable(folders: List<FolderDescriptor>, excluded: Set<String>) = folders.filter { it.id !in excluded }

    fun packageOf(appKey: String) = appKey.substringAfter(':').substringBefore('/')

    /** Apps that are not placed anywhere in the layout and are not hidden. */
    fun unassigned(apps: List<LauncherApp>, layout: LayoutState, hidden: Set<String>): List<LauncherApp> {
        val placed = layout.items.mapNotNullTo(HashSet()) { it.appKey?.let(::packageOf) }
        return apps.filter { it.key !in hidden && it.component.packageName !in placed }.distinctBy { it.component.packageName }
    }

    fun plan(apps: List<LauncherApp>, folders: List<FolderDescriptor>, ai: Map<String, Classification>,
        offline: Map<String, Classification>, aiError: AiException.Reason? = null): FolderPlan {
        val byId = folders.associateBy { it.id }
        val place = mutableListOf<Pair<LauncherApp, Classification>>()
        val suggest = mutableListOf<FolderSuggestion>()
        val unmatched = mutableListOf<LauncherApp>()
        apps.forEach { app ->
            val choice = merge(ai[app.key], offline[app.key])?.takeIf { it.folderId in byId }
            when {
                choice == null -> unmatched += app
                choice.confidence >= AiProtocol.AUTO_ASSIGN_CONFIDENCE -> place += app to choice
                else -> suggest += FolderSuggestion(app.key, app.label, choice.folderId, byId.getValue(choice.folderId).title,
                    choice.confidence, choice.source)
            }
        }
        return FolderPlan(place, suggest, unmatched, aiError)
    }
}

class FolderAssistant(context: Context, private val secrets: SecretStore) {
    private val packageManager = context.applicationContext.packageManager

    suspend fun plan(apps: List<LauncherApp>, layout: LayoutState, settings: AiFolderSettings): FolderPlan {
        val folders = FolderPlanner.folders(layout)
        if (apps.isEmpty() || folders.isEmpty()) return FolderPlan(emptyList(), emptyList(), apps)
        val descriptors = withContext(Dispatchers.IO) {
            apps.map { app ->
                val category = runCatching { packageManager.getApplicationInfo(app.component.packageName, 0).category }.getOrDefault(CATEGORY_UNDEFINED)
                AppDescriptor(app.key, app.label, app.component.packageName, category)
            }
        }
        val offline = OfflineClassifier().classify(descriptors, folders)
        var error: AiException.Reason? = null
        // Excluded folders (name and contents) never leave the device; they are matched offline only.
        val shared = FolderPlanner.shareable(folders, settings.excludedFolders)
        val ai = if (settings.offlineOnly || !secrets.hasApiKey() || shared.isEmpty()) emptyMap() else try {
            GeminiClassifier(settings.endpoint, settings.model) { secrets.apiKey() }.classify(descriptors, shared)
        } catch (failure: AiException) { error = failure.reason; emptyMap() }
        return FolderPlanner.plan(apps, folders, ai, offline, error)
    }
}
