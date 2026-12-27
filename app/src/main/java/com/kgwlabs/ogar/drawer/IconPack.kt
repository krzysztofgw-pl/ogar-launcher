package com.kgwlabs.ogar.drawer

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.drawable.Drawable
import android.util.Log
import android.util.Xml
import androidx.core.content.res.ResourcesCompat
import java.io.IOException
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException

data class IconPackInfo(val packageName: String, val label: String)

/** Contents of `appfilter.xml`, the format shared by icon packs for most launchers. */
data class AppFilter(
    val icons: Map<String, String> = emptyMap(),
    /** Calendar icons end with the day of the month, so only the prefix is given. */
    val calendars: Map<String, String> = emptyMap(),
    val backs: List<String> = emptyList(),
    val masks: List<String> = emptyList(),
    val overlays: List<String> = emptyList(),
    val scale: Float = 1f,
)

/** Decorations a pack gives to apps it has no icon for. */
class IconFrame(val back: Drawable?, val mask: Drawable?, val overlay: Drawable?, val scale: Float)

class IconPack(private val filter: AppFilter, private val drawable: (String) -> Drawable?) {
    fun icon(app: AppEntry, dayOfMonth: Int): Drawable? {
        val component = "${app.packageName}/${app.activityName}"
        return filter.calendars[component]?.let { drawable(it + dayOfMonth) }
            ?: filter.icons[component]?.let(drawable)
    }

    /** The choice between several backgrounds is fixed for each app. */
    fun frame(app: AppEntry): IconFrame? {
        fun pick(names: List<String>) =
            if (names.isEmpty()) null else drawable(names[Math.floorMod(app.id.hashCode(), names.size)])
        val frame = IconFrame(pick(filter.backs), pick(filter.masks), pick(filter.overlays), filter.scale)
        return frame.takeIf { it.back != null || it.mask != null || it.overlay != null }
    }

    companion object {
        private val announcements =
            listOf("org.adw.launcher.THEMES", "com.novalauncher.THEME", "com.gau.go.launcherex.theme")

        fun installed(context: Context): List<IconPackInfo> {
            val packages = context.packageManager
            return announcements
                .flatMap { packages.queryIntentActivities(Intent(it), 0) }
                .distinctBy { it.activityInfo.packageName }
                .map { IconPackInfo(it.activityInfo.packageName, it.activityInfo.applicationInfo.loadLabel(packages).toString()) }
                .sortedWith(compareBy(labelOrder()) { it.label })
        }

        /** Null when the pack is gone or unreadable. */
        // The names come from another app, so they are known only while running.
        @SuppressLint("DiscouragedApi")
        fun load(context: Context, packageName: String): IconPack? = try {
            val resources = context.packageManager.getResourcesForApplication(packageName)
            IconPack(readFilter(resources, packageName)) { name ->
                resources.getIdentifier(name, "drawable", packageName).takeIf { it != 0 }?.let { id ->
                    try {
                        ResourcesCompat.getDrawable(resources, id, null)
                    } catch (_: Resources.NotFoundException) {
                        null
                    }
                }
            }
        } catch (_: PackageManager.NameNotFoundException) {
            null
        } catch (e: IOException) {
            unreadable(packageName, e)
        } catch (e: XmlPullParserException) {
            unreadable(packageName, e)
        }

        private fun unreadable(packageName: String, cause: Exception): IconPack? {
            Log.w("Ogar", "Cannot read the icon pack $packageName", cause)
            return null
        }

        @SuppressLint("DiscouragedApi")
        private fun readFilter(resources: Resources, packageName: String): AppFilter {
            val id = resources.getIdentifier("appfilter", "xml", packageName)
            if (id != 0) return resources.getXml(id).use(::parseAppFilter)
            return resources.assets.open("appfilter.xml").use { stream ->
                parseAppFilter(Xml.newPullParser().apply { setInput(stream, null) })
            }
        }
    }
}

fun parseAppFilter(parser: XmlPullParser): AppFilter {
    val icons = HashMap<String, String>()
    val calendars = HashMap<String, String>()
    val backs = mutableListOf<String>()
    val masks = mutableListOf<String>()
    val overlays = mutableListOf<String>()
    var scale = 1f

    fun attribute(name: String): String? = parser.getAttributeValue(null, name)
    fun images() = (0 until parser.attributeCount).map(parser::getAttributeValue)

    while (parser.next() != XmlPullParser.END_DOCUMENT) {
        if (parser.eventType != XmlPullParser.START_TAG) continue
        when (parser.name) {
            "item" -> put(icons, attribute("component"), attribute("drawable"))
            "calendar" -> put(calendars, attribute("component"), attribute("prefix"))
            "iconback" -> backs += images()
            "iconmask" -> masks += images()
            "iconupon" -> overlays += images()
            "scale" -> attribute("factor")?.toFloatOrNull()?.let { scale = it.coerceIn(0.3f, 1.5f) }
        }
    }
    return AppFilter(icons, calendars, backs, masks, overlays, scale)
}

/** Components look like `ComponentInfo{package/activity}`, and the activity may be shortened to `.Name`. */
private fun put(target: MutableMap<String, String>, component: String?, image: String?) {
    val flat = component?.substringAfter('{', "")?.substringBefore('}') ?: return
    val name = ComponentName.unflattenFromString(flat) ?: return
    if (!image.isNullOrBlank()) target.putIfAbsent("${name.packageName}/${name.className}", image)
}
