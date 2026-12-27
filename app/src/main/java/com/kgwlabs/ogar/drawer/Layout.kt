package com.kgwlabs.ogar.drawer

import kotlinx.serialization.Serializable

private val joinedWords = Regex("(\\p{Ll})(\\p{Lu})")

/** An app shown in the drawer. [id] points to one icon in one user profile. */
data class AppEntry(
    val packageName: String,
    val activityName: String,
    val label: String,
    val userSerial: Long = 0,
    val isMainProfile: Boolean = true,
    val canUninstall: Boolean = true,
    /** A constant from `ApplicationInfo.CATEGORY_*`. */
    val systemCategory: Int = -1,
) {
    val id: String = "$userSerial:$packageName/$activityName"

    /** Prepared once, because sorting and rules compare these texts many times. */
    val normalizedLabel: String by lazy(LazyThreadSafetyMode.PUBLICATION) { normalize(label) }
    /** Also splits names written together, such as "ZnanyLekarz". */
    val labelWords: Set<String> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        (normalizedLabel.split(' ') + normalize(label.replace(joinedWords, "$1 $2")).split(' ')).toSet()
    }
    val packageWords: List<String> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        packageName.split('.').map(::normalize)
    }
}

@Serializable
data class Folder(
    val id: String,
    val name: String,
    val ruleWords: List<String> = emptyList(),
)

/**
 * The user's choice. No [folderId] means "deliberately outside folders".
 * An accepted suggestion is weaker than a manual setting: a folder rule can still move the app.
 */
@Serializable
data class Pin(val folderId: String? = null, val isSuggestion: Boolean = false)

/** Everything the user has set. Places given by rules are not stored, they are computed on the fly. */
@Serializable
data class Layout(
    val version: Int = 1,
    val folders: List<Folder> = emptyList(),
    val pins: Map<String, Pin> = emptyMap(),
    /** Apps that show up nowhere in the drawer, not even in the search. */
    val hidden: Set<String> = emptySet(),
) {
    fun withFolder(folder: Folder): Layout =
        if (folders.any { it.id == folder.id }) {
            copy(folders = folders.map { if (it.id == folder.id) folder else it })
        } else {
            copy(folders = folders + folder)
        }

    /** Apps from a deleted folder go back to the rules of the remaining folders. */
    fun withoutFolder(folderId: String): Layout = copy(
        folders = folders.filterNot { it.id == folderId },
        pins = pins.filterValues { it.folderId != folderId },
    )

    fun withPin(app: AppEntry, folderId: String?): Layout = copy(pins = pins + (app.id to Pin(folderId)))
}

enum class PlacementSource { MANUAL, RULE, SUGGESTION, NONE }

data class Placement(val folderId: String?, val source: PlacementSource)

data class FolderContents(val folder: Folder, val apps: List<AppEntry>)

data class ArrangedApps(
    val folders: List<FolderContents> = emptyList(),
    val loose: List<AppEntry> = emptyList(),
    val placements: Map<String, Placement> = emptyMap(),
)
