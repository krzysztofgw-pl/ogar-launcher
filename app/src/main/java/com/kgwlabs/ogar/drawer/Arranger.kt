package com.kgwlabs.ogar.drawer

import java.text.Collator
import java.text.Normalizer
import java.util.Locale

private val diacritics = Regex("\\p{Mn}+")
private val separators = Regex("[^\\p{L}\\p{N}]+")

/** Lowercases the text and strips diacritics, so that "lodz" finds "Łódź". */
fun normalize(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD)
        .replace(diacritics, "")
        .replace('ł', 'l')
        .replace('Ł', 'l')
        .lowercase(Locale.ROOT)
        .replace(separators, " ")
        .trim()

fun parseRuleWords(text: String): List<String> =
    text.split(',', ';', '\n').map(String::trim).filter { normalize(it).isNotEmpty() }.distinctBy(::normalize)

/**
 * A rule matches the beginning of any word in the label or a whole segment of the package name.
 * Matching inside words would catch unrelated apps.
 */
fun matchesRuleWord(app: AppEntry, word: String): Boolean {
    val wanted = normalize(word)
    if (wanted.isEmpty()) return false
    return " ${app.normalizedLabel}".contains(" $wanted") || wanted in app.packageWords
}

fun labelOrder(locale: Locale = Locale.getDefault()): Comparator<String> {
    val collator = Collator.getInstance(locale).apply { strength = Collator.SECONDARY }
    return Comparator { a, b -> collator.compare(a, b) }
}

/** One place in the grid: a folder or an app outside folders. */
sealed interface DrawerItem {
    data class OfFolder(val contents: FolderContents) : DrawerItem
    data class OfApp(val app: AppEntry) : DrawerItem
}

fun drawerItems(arranged: ArrangedApps, areFoldersFirst: Boolean, order: Comparator<String> = labelOrder()): List<DrawerItem> {
    val items = arranged.folders.map(DrawerItem::OfFolder) + arranged.loose.map(DrawerItem::OfApp)
    if (areFoldersFirst) return items
    return items.sortedWith(
        compareBy(order) {
            when (it) {
                is DrawerItem.OfFolder -> it.contents.folder.name
                is DrawerItem.OfApp -> it.app.label
            }
        },
    )
}

/** Hidden apps and the remaining ones, both in the order of labels. */
fun splitHidden(
    installed: List<AppEntry>,
    hidden: Set<String>,
    order: Comparator<String> = labelOrder(),
): Pair<List<AppEntry>, List<AppEntry>> =
    installed.sortedWith(compareBy(order) { it.label }).partition { it.id in hidden }

/** Order of decisions: manual setting, folder rule, accepted suggestion, no folder. */
fun arrange(apps: List<AppEntry>, layout: Layout, order: Comparator<String> = labelOrder()): ArrangedApps {
    val folders = layout.folders.sortedWith(compareBy(order) { it.name })
    val folderIds = folders.mapTo(HashSet()) { it.id }
    val pins = PinLookup(apps, layout.pins)

    val placements = apps.associate { app ->
        val pin = pins.find(app)?.takeIf { it.folderId == null || it.folderId in folderIds }
        app.id to when {
            pin != null && !pin.isSuggestion -> Placement(pin.folderId, PlacementSource.MANUAL)
            else -> folderByRule(app, folders)?.let { Placement(it.id, PlacementSource.RULE) }
                ?: pin?.let { Placement(it.folderId, PlacementSource.SUGGESTION) }
                ?: Placement(null, PlacementSource.NONE)
        }
    }

    val sorted = apps.sortedWith(compareBy<AppEntry, String>(order) { it.label }.thenBy { it.id })
    val byFolder = sorted.groupBy { placements.getValue(it.id).folderId }
    return ArrangedApps(
        folders = folders.map { FolderContents(it, byFolder[it.id].orEmpty()) },
        loose = byFolder[null].orEmpty(),
        placements = placements,
    )
}

/** When several folders match, the longest and so the most specific word wins. */
private fun folderByRule(app: AppEntry, folders: List<Folder>): Folder? =
    folders
        .mapNotNull { folder ->
            folder.ruleWords.filter { matchesRuleWord(app, it) }.maxOfOrNull { normalize(it).length }?.let { folder to it }
        }
        .maxByOrNull { it.second }
        ?.first

/**
 * An app update can rename the launcher activity. If the package has a single icon and the saved
 * setting points to an activity that is gone, the setting moves to the new icon.
 */
private class PinLookup(apps: List<AppEntry>, private val pins: Map<String, Pin>) {
    private val installed = apps.mapTo(HashSet()) { it.id }
    private val iconsPerPackage = apps.groupingBy { packageKey(it.id) }.eachCount()
    private val orphans = pins.filterKeys { it !in installed }.entries.groupBy({ packageKey(it.key) }, { it.value })

    fun find(app: AppEntry): Pin? {
        pins[app.id]?.let { return it }
        val key = packageKey(app.id)
        return if (iconsPerPackage[key] == 1) orphans[key]?.lastOrNull() else null
    }

    private fun packageKey(id: String) = id.substringBefore('/')
}

/** Removes the manual setting, also when saved under a former launcher activity name. */
fun Layout.withoutPin(app: AppEntry, installed: List<AppEntry>): Layout {
    val packageKey = app.id.substringBefore('/')
    val installedIds = installed.mapTo(HashSet()) { it.id }
    return copy(
        pins = pins.filterKeys { it != app.id && (it.substringBefore('/') != packageKey || it in installedIds) },
    )
}

/** Applies the selection to a folder, changing only the apps the user actually switched. */
fun Layout.withFolderApps(folderId: String, selected: Set<String>, apps: List<AppEntry>): Layout {
    val current = arrange(apps, this).placements
    return apps.fold(this) { layout, app ->
        val isInside = current.getValue(app.id).folderId == folderId
        when (app.id in selected) {
            isInside -> layout
            true -> layout.withPin(app, folderId)
            false -> layout.withPin(app, null)
        }
    }
}

/** Labels starting with the query come first, then words in the label, then any fragment. */
fun search(apps: List<AppEntry>, query: String, usage: Map<String, Double>): List<AppEntry> {
    val wanted = normalize(query)
    if (wanted.isEmpty()) return emptyList()
    fun rank(app: AppEntry): Int? {
        val label = app.normalizedLabel
        return when {
            label.startsWith(wanted) -> 0
            label.contains(" $wanted") -> 1
            label.replace(" ", "").contains(wanted.replace(" ", "")) -> 2
            else -> null
        }
    }
    return apps
        .mapNotNull { app -> rank(app)?.let { app to it } }
        .sortedWith(
            compareBy<Pair<AppEntry, Int>> { it.second }
                .thenByDescending { usage[it.first.id] ?: 0.0 }
                .thenBy(labelOrder()) { it.first.label },
        )
        .map { it.first }
}
