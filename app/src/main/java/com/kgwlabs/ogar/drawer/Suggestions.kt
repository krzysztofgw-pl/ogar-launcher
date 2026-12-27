package com.kgwlabs.ogar.drawer

import kotlinx.serialization.Serializable

/** Apps that fit together. With [folderId] they join an existing folder, otherwise a new one is created. */
data class FolderSuggestion(val category: AppCategory, val folderId: String?, val apps: List<AppEntry>)

/** A suggestion after the user's corrections. */
data class AcceptedFolder(val folderId: String?, val name: String, val apps: List<AppEntry>)

/** What the user has already been asked about, so that no card comes back. */
@Serializable
data class SuggestionHistory(
    /** Null until the first look at the installed apps. Entries look like `profile:package`. */
    val knownPackages: Set<String>? = null,
    val isStartCardClosed: Boolean = false,
)

val AppEntry.packageKey: String get() = "$userSerial:$packageName"

private const val MIN_APPS_IN_NEW_FOLDER = 3

/** Suggests places only for apps that have none. Manual settings and rules stay as they are. */
fun suggestFolders(arranged: ArrangedApps): List<FolderSuggestion> {
    val existing = folderByCategory(arranged.folders)
    return arranged.loose
        .filter { arranged.placements[it.id]?.source == PlacementSource.NONE }
        .groupBy(::categorize)
        .mapNotNull { (category, apps) ->
            if (category == null) return@mapNotNull null
            FolderSuggestion(category, existing[category], apps)
                .takeIf { it.folderId != null || apps.size >= MIN_APPS_IN_NEW_FOLDER }
        }
        .sortedByDescending { it.apps.size }
}

/** Recognizes the user's own folders, first by name, then by what most of their apps are. */
private fun folderByCategory(folders: List<FolderContents>): Map<AppCategory, String> {
    val result = mutableMapOf<AppCategory, String>()
    for ((folder) in folders) {
        val words = normalize(folder.name).split(' ')
        AppCategory.entries.find { category -> words.any(category.folderNames::contains) }
            ?.let { result.putIfAbsent(it, folder.id) }
    }
    for ((folder, apps) in folders) {
        if (folder.id in result.values) continue
        val (category, count) = apps.groupingBy(::categorize).eachCount().maxByOrNull { it.value } ?: continue
        if (category != null && count >= 2 && count * 2 > apps.size) result.putIfAbsent(category, folder.id)
    }
    return result
}

fun Layout.withAccepted(accepted: List<AcceptedFolder>, newId: () -> String): Layout =
    accepted.filter { it.apps.isNotEmpty() }.fold(this) { layout, item ->
        val name = item.name.trim()
        val folder = layout.folders.find { it.id == item.folderId }
            ?: layout.folders.find { normalize(it.name) == normalize(name) }
            ?: Folder(newId(), name)
        layout.withFolder(folder).copy(
            pins = layout.pins + item.apps.associate { it.id to Pin(folder.id, isSuggestion = true) },
        )
    }

/** A freshly installed app that fits a folder the user already has. */
data class NewAppSuggestion(val app: AppEntry, val folder: Folder)

fun suggestForNewApp(
    suggestions: List<FolderSuggestion>,
    layout: Layout,
    history: SuggestionHistory,
): NewAppSuggestion? {
    val known = history.knownPackages ?: return null
    return suggestions.firstNotNullOfOrNull { suggestion ->
        val folder = layout.folders.find { it.id == suggestion.folderId } ?: return@firstNotNullOfOrNull null
        suggestion.apps.find { it.packageKey !in known }?.let { NewAppSuggestion(it, folder) }
    }
}
