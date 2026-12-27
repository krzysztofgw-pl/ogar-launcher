package com.kgwlabs.ogar.drawer

import kotlinx.serialization.Serializable

/**
 * Apps that fit together. With [folderId] they join an existing folder, otherwise a new one is created.
 * Its name comes from the [topic] or, when Claude made the suggestion, from [name].
 */
data class FolderSuggestion(
    val topic: AppTopic?,
    val folderId: String?,
    val apps: List<AppEntry>,
    val name: String? = null,
)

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

const val MIN_APPS_IN_NEW_FOLDER = 3

/** Suggests places only for apps that have none. Manual settings and rules stay as they are. */
fun suggestFolders(arranged: ArrangedApps): List<FolderSuggestion> {
    val existing = folderByTopic(arranged.folders)
    val byTopic = arranged.loose
        .filter { arranged.placements[it.id]?.source == PlacementSource.NONE }
        .mapNotNull { app -> findTopic(app)?.let { it to app } }
        .groupBy({ it.first }, { it.second })
        .toMutableMap()

    // The most detailed topics come last in the chain, so they are joined first: coding, network, tools.
    for (topic in AppTopic.entries.sortedByDescending { it.depth }) {
        val broader = topic.broader ?: continue
        val apps = byTopic[topic] ?: continue
        val hasOwnFolder = topic in existing || (apps.size >= MIN_APPS_IN_NEW_FOLDER && broader !in existing)
        if (hasOwnFolder) continue
        byTopic.remove(topic)
        byTopic[broader] = byTopic[broader].orEmpty() + apps
    }

    return byTopic
        .map { (topic, apps) -> FolderSuggestion(topic, existing[topic], apps.sortedBy { it.normalizedLabel }) }
        .filter { it.folderId != null || it.apps.size >= MIN_APPS_IN_NEW_FOLDER }
        .sortedByDescending { it.apps.size }
}

private val AppTopic.depth: Int get() = generateSequence(broader) { it.broader }.count()

/** Recognizes the user's own folders by what most of their apps are and by name. */
private fun folderByTopic(folders: List<FolderContents>): Map<AppTopic, String> {
    val result = mutableMapOf<AppTopic, String>()
    for ((folder) in folders) {
        val words = normalize(folder.name).split(' ')
        AppTopic.entries.find { topic -> words.any(topic.folderNames::matches) }?.let { result.putIfAbsent(it, folder.id) }
    }
    for ((folder, apps) in folders) {
        val (topic, count) = apps.mapNotNull(::findTopic).groupingBy { it }.eachCount().maxByOrNull { it.value } ?: continue
        if (count >= 2 && count * 2 > apps.size) result.putIfAbsent(topic, folder.id)
    }
    return result
}

/**
 * The layout from before all accepted suggestions, so that they can be made again. Manual settings
 * and rules stay. A folder that held nothing but suggested apps goes away with them.
 */
fun Layout.withoutSuggestions(apps: List<AppEntry>): Layout {
    val suggested = pins.values.filter { it.isSuggestion }.mapNotNullTo(HashSet()) { it.folderId }
    val base = copy(pins = pins.filterValues { !it.isSuggestion })
    val used = arrange(apps, base).folders.filter { it.apps.isNotEmpty() }.mapTo(HashSet()) { it.folder.id }
    return base.copy(folders = folders.filter { it.id in used || it.id !in suggested || it.ruleWords.isNotEmpty() })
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
