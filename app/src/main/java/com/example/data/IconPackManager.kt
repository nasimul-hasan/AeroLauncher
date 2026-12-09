package com.example.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.drawable.Drawable
import android.util.Xml
import androidx.core.content.res.ResourcesCompat
import org.xmlpull.v1.XmlPullParser

/**
 * Lightweight, off-main-thread third-party Icon Pack loader adapted from Kvaesitso's icon pack pipeline.
 *
 * - Discovers installed icon packs via ADW (`org.adw.launcher.THEMES`), Nova (`com.novalauncher.THEME`),
 *   and Go Launcher (`com.gau.go.launcherex.theme`) theme intents.
 * - Parses `appfilter.xml` (checking `res/xml/appfilter.xml`, `assets/appfilter.xml`, and `res/raw/appfilter.xml`)
 *   to map `ComponentInfo{pkg/activity}` and package names to icon pack drawable names.
 */
data class ParsedIconPack(
    val packageName: String,
    val resources: Resources,
    val componentToDrawable: Map<String, String>,
    val packageToDrawable: Map<String, String>
) {
    fun loadDrawable(componentName: String?, packageName: String): Drawable? {
        val drawableName = componentName?.let { cmp ->
            componentToDrawable[cmp] ?: componentToDrawable[normalizeComponentKey(cmp)]
        } ?: packageToDrawable[packageName] ?: return null

        val resId = resources.getIdentifier(drawableName, "drawable", this.packageName)
        if (resId == 0) return null
        return runCatching {
            ResourcesCompat.getDrawable(resources, resId, null)
        }.getOrNull()
    }
}

object IconPackManager {

    private val ICON_PACK_INTENT_ACTIONS = listOf(
        "org.adw.launcher.THEMES",
        "com.novalauncher.THEME",
        "com.gau.go.launcherex.theme"
    )

    fun queryInstalledIconPacks(context: Context): List<IconPackInfo> {
        val pm = context.packageManager
        val found = LinkedHashMap<String, IconPackInfo>()
        for (action in ICON_PACK_INTENT_ACTIONS) {
            val resolved = runCatching {
                pm.queryIntentActivities(Intent(action), PackageManager.MATCH_ALL)
            }.getOrDefault(emptyList())
            for (info in resolved) {
                val pkg = info.activityInfo?.packageName ?: continue
                if (pkg == context.packageName || found.containsKey(pkg)) continue
                val label = runCatching {
                    info.loadLabel(pm).toString().trim()
                }.getOrNull().orEmpty().ifBlank { pkg }
                found[pkg] = IconPackInfo(packageName = pkg, label = label)
            }
        }
        return found.values.sortedBy { it.label.lowercase() }
    }

    /**
     * Loads and parses `appfilter.xml` for [packPackageName] off the main thread.
     * When [installedPackages] is provided, only entries for installed apps are retained in RAM
     * (reducing 10,000+ entry packs from ~10-15 MB down to <50 KB).
     * Returns null if the pack is uninstalled or has no valid `appfilter.xml`.
     */
    fun loadIconPack(
        context: Context,
        packPackageName: String,
        installedPackages: Set<String>? = null
    ): ParsedIconPack? {
        val res = runCatching {
            context.packageManager.getResourcesForApplication(packPackageName)
        }.getOrNull() ?: return null

        val initialCap = (installedPackages?.size ?: 256).coerceIn(32, 512)
        val componentMap = HashMap<String, String>(initialCap * 2)
        val packageMap = HashMap<String, String>(initialCap)

        // 1. Try res/xml/appfilter.xml
        val xmlId = res.getIdentifier("appfilter", "xml", packPackageName)
        if (xmlId != 0) {
            runCatching {
                res.getXml(xmlId).use { parser ->
                    parseAppFilterXml(parser, componentMap, packageMap, installedPackages)
                }
            }
        }

        // 2. Fallback to assets/appfilter.xml
        if (componentMap.isEmpty()) {
            runCatching {
                res.assets.open("appfilter.xml").use { stream ->
                    val parser = Xml.newPullParser()
                    parser.setInput(stream, "UTF-8")
                    parseAppFilterXml(parser, componentMap, packageMap, installedPackages)
                }
            }
        }

        // 3. Fallback to res/raw/appfilter.xml
        if (componentMap.isEmpty()) {
            val rawId = res.getIdentifier("appfilter", "raw", packPackageName)
            if (rawId != 0) {
                runCatching {
                    res.openRawResource(rawId).use { stream ->
                        val parser = Xml.newPullParser()
                        parser.setInput(stream, "UTF-8")
                        parseAppFilterXml(parser, componentMap, packageMap, installedPackages)
                    }
                }
            }
        }

        if (componentMap.isEmpty() && packageMap.isEmpty()) return null
        return ParsedIconPack(
            packageName = packPackageName,
            resources = res,
            componentToDrawable = componentMap,
            packageToDrawable = packageMap
        )
    }

    /**
     * Pure XmlPullParser routine (unit-testable on JVM!) that extracts `ComponentInfo{pkg/activity}`
     * -> drawable name mappings from standard ADW/Nova `appfilter.xml` documents.
     */
    fun parseAppFilterXml(
        parser: XmlPullParser,
        componentOut: MutableMap<String, String>,
        packageOut: MutableMap<String, String>,
        allowedPackages: Set<String>? = null
    ) {
        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            if (eventType == XmlPullParser.START_TAG && parser.name.equals("item", ignoreCase = true)) {
                val rawComponent = parser.getAttributeValue(null, "component")?.trim()
                val drawable = parser.getAttributeValue(null, "drawable")?.trim()
                if (!rawComponent.isNullOrEmpty() && !drawable.isNullOrEmpty()) {
                    val inner = extractComponentInner(rawComponent)
                    if (inner != null) {
                        val slashIdx = inner.indexOf('/')
                        val pkg = if (slashIdx > 0) inner.substring(0, slashIdx) else null
                        if (allowedPackages != null && (pkg == null || pkg !in allowedPackages)) {
                            eventType = parser.next()
                            continue
                        }
                        componentOut[inner] = drawable
                        val normalized = normalizeComponentKey(inner)
                        componentOut[normalized] = drawable
                        if (pkg != null) {
                            packageOut.putIfAbsent(pkg, drawable)
                        }
                    }
                }
            }
            eventType = parser.next()
        }
    }

    internal fun extractComponentInner(raw: String): String? {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start >= 0 && end > start + 1) {
            return raw.substring(start + 1, end).trim()
        }
        return if (raw.contains('/')) raw.trim() else null
    }
}

internal fun normalizeComponentKey(component: String): String {
    val slashIdx = component.indexOf('/')
    if (slashIdx <= 0 || slashIdx >= component.lastIndex) return component
    val pkg = component.substring(0, slashIdx)
    val cls = component.substring(slashIdx + 1)
    return if (cls.startsWith(".")) {
        "$pkg/$pkg$cls"
    } else if (cls.startsWith(pkg) && cls.length > pkg.length && cls[pkg.length] == '.') {
        "$pkg/${cls.substring(pkg.length)}"
    } else {
        component
    }
}
