package com.kgwlabs.ogar.drawer

import kotlinx.serialization.Serializable

/** An app shown in the drawer. [id] points to one icon in one user profile. */
data class AppEntry(
    val packageName: String,
    val activityName: String,
    val label: String,
    val userSerial: Long = 0,
    val isMainProfile: Boolean = true,
    val canUninstall: Boolean = true,
) {
    val id: String = "$userSerial:$packageName/$activityName"
}

@Serializable
data class Folder(
    val id: String,
    val name: String,
    val ruleWords: List<String> = emptyList(),
)

/** The user's manual choice. No [folderId] means "deliberately outside folders". */
@Serializable
data class Pin(val folderId: String? = null)

/** Everything the user has set. Places given by rules are not stored, they are computed on the fly. */
@Serializable
data class Layout(
    val version: Int = 1,
    val folders: List<Folder> = emptyList(),
    val pins: Map<String, Pin> = emptyMap(),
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

enum class PlacementSource { MANUAL, RULE, NONE }

data class Placement(val folderId: String?, val source: PlacementSource)

data class FolderContents(val folder: Folder, val apps: List<AppEntry>)

data class ArrangedApps(
    val folders: List<FolderContents> = emptyList(),
    val loose: List<AppEntry> = emptyList(),
    val placements: Map<String, Placement> = emptyMap(),
)
