package com.example.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.drawable.Drawable
import android.util.Xml
import androidx.core.content.res.ResourcesCompat
import java.util.Calendar
import kotlin.math.abs
import org.xmlpull.v1.XmlPullParser

/**
 * Full-featured, lightweight, off-main-thread third-party Icon Pack engine inspired by Kvaesitso & Nova:
 *
 * - Discovers installed icon packs via ADW (`org.adw.launcher.THEMES`), Nova (`com.novalauncher.THEME`),
 *   and Go Launcher (`com.gau.go.launcherex.theme`) theme intents.
 * - Parses `appfilter.xml` (`res/xml`, `assets`, `res/raw`) for:
 *   1. `<item component="..." drawable="..."/>` direct app icon mappings (filtered to installed apps for <50 KB RAM)
 *   2. `<calendar component="..." prefix="..."/>` dynamic date-aware calendar icons (`prefix + dayOfMonth`)
 *   3. `<iconback img1="..." .../>`, `<iconmask img1="..."/>`, `<iconupon img1="..."/>`, and `<scale factor="..."/>`
 *      so unthemed apps blend seamlessly with the icon pack's aesthetic.
 */
data class IconPackMaskSpec(
    val iconBacks: List<String> = emptyList(),
    val iconMasks: List<String> = emptyList(),
    val iconUpons: List<String> = emptyList(),
    val scaleFactor: Float = 0.78f
) {
    val hasMasking: Boolean
        get() = iconBacks.isNotEmpty() || iconMasks.isNotEmpty() || iconUpons.isNotEmpty()
}

data class ParsedIconPack(
    val packageName: String,
    val resources: Resources,
    val componentToDrawable: Map<String, String>,
    val packageToDrawable: Map<String, String>,
    val calendarComponentPrefixes: Map<String, String> = emptyMap(),
    val calendarPackagePrefixes: Map<String, String> = emptyMap(),
    val maskSpec: IconPackMaskSpec = IconPackMaskSpec()
) {
    fun loadDrawable(componentName: String?, packageName: String): Drawable? {
        // 1. Dynamic Calendar icon support (e.g. calendar_1..calendar_31 for today's date)
        val calPrefix = componentName?.let { cmp ->
            calendarComponentPrefixes[cmp] ?: calendarComponentPrefixes[normalizeComponentKey(cmp)]
        } ?: calendarPackagePrefixes[packageName]
        if (!calPrefix.isNullOrEmpty()) {
            val day = Calendar.getInstance().get(Calendar.DAY_OF_MONTH)
            loadNamedDrawable("$calPrefix$day")?.let { return it }
        }

        // 2. Direct component / package drawable mapping
        val drawableName = componentName?.let { cmp ->
            componentToDrawable[cmp] ?: componentToDrawable[normalizeComponentKey(cmp)]
        } ?: packageToDrawable[packageName] ?: return null

        return loadNamedDrawable(drawableName)
    }

    /**
     * Composites an unthemed app icon through the icon pack's `iconback` -> scaled original ->
     * `DST_OUT` `iconmask` -> `iconupon` pipeline off the main thread.
     * Uses deterministic hash selection when a pack defines multiple `iconback` variants.
     */
    fun compositeFallbackIcon(sourceDrawable: Drawable, packageName: String, px: Int): Bitmap? {
        if (!maskSpec.hasMasking) return null
        val hash = abs(packageName.hashCode())
        val backDrawable = maskSpec.iconBacks
            .takeIf { it.isNotEmpty() }
            ?.let { list -> loadNamedDrawable(list[hash % list.size]) }
        val maskDrawable = maskSpec.iconMasks
            .takeIf { it.isNotEmpty() }
            ?.let { list -> loadNamedDrawable(list[hash % list.size]) }
        val uponDrawable = maskSpec.iconUpons
            .takeIf { it.isNotEmpty() }
            ?.let { list -> loadNamedDrawable(list[hash % list.size]) }

        if (backDrawable == null && maskDrawable == null && uponDrawable == null) return null

        val output = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)

        // Step 1: Draw iconback
        backDrawable?.let { back ->
            back.setBounds(0, 0, px, px)
            back.draw(canvas)
        }

        // Step 2: Draw scaled original app icon into an intermediate bitmap so iconmask clips ONLY the app icon
        val fgBitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val fgCanvas = Canvas(fgBitmap)
        val scale = maskSpec.scaleFactor.coerceIn(0.45f, 1.15f)
        val scaledSize = (px * scale).toInt().coerceAtLeast(1)
        val inset = (px - scaledSize) / 2
        sourceDrawable.setBounds(inset, inset, inset + scaledSize, inset + scaledSize)
        sourceDrawable.draw(fgCanvas)

        // Step 3: Apply iconmask (standard ADW/Nova opaque alpha cutout via DST_OUT)
        if (maskDrawable != null) {
            val maskBmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
            val maskCanvas = Canvas(maskBmp)
            maskDrawable.setBounds(0, 0, px, px)
            maskDrawable.draw(maskCanvas)
            val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
            }
            fgCanvas.drawBitmap(maskBmp, 0f, 0f, maskPaint)
            maskBmp.recycle()
        }

        canvas.drawBitmap(fgBitmap, 0f, 0f, null)
        fgBitmap.recycle()

        // Step 4: Draw iconupon (glass/highlight overlay on top)
        uponDrawable?.let { upon ->
            upon.setBounds(0, 0, px, px)
            upon.draw(canvas)
        }

        return output
    }

    private fun loadNamedDrawable(drawableName: String): Drawable? {
        val resId = resources.getIdentifier(drawableName, "drawable", this.packageName)
        if (resId == 0) return null
        return runCatching {
            ResourcesCompat.getDrawable(resources, resId, null)
        }.getOrNull()
    }
}

data class AppFilterParseResult(
    val componentToDrawable: MutableMap<String, String> = HashMap(),
    val packageToDrawable: MutableMap<String, String> = HashMap(),
    val calendarComponentPrefixes: MutableMap<String, String> = HashMap(),
    val calendarPackagePrefixes: MutableMap<String, String> = HashMap(),
    val iconBacks: MutableList<String> = mutableListOf(),
    val iconMasks: MutableList<String> = mutableListOf(),
    val iconUpons: MutableList<String> = mutableListOf(),
    var scaleFactor: Float = 0.78f
) {
    fun toMaskSpec(): IconPackMaskSpec = IconPackMaskSpec(
        iconBacks = iconBacks.distinct(),
        iconMasks = iconMasks.distinct(),
        iconUpons = iconUpons.distinct(),
        scaleFactor = scaleFactor
    )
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
        val result = AppFilterParseResult(
            componentToDrawable = HashMap(initialCap * 2),
            packageToDrawable = HashMap(initialCap)
        )

        // 1. Try res/xml/appfilter.xml
        val xmlId = res.getIdentifier("appfilter", "xml", packPackageName)
        if (xmlId != 0) {
            runCatching {
                res.getXml(xmlId).use { parser ->
                    parseAppFilterXmlFull(parser, result, installedPackages)
                }
            }
        }

        // 2. Fallback to assets/appfilter.xml
        if (result.componentToDrawable.isEmpty() && !result.toMaskSpec().hasMasking) {
            runCatching {
                res.assets.open("appfilter.xml").use { stream ->
                    val parser = Xml.newPullParser()
                    parser.setInput(stream, "UTF-8")
                    parseAppFilterXmlFull(parser, result, installedPackages)
                }
            }
        }

        // 3. Fallback to res/raw/appfilter.xml
        if (result.componentToDrawable.isEmpty() && !result.toMaskSpec().hasMasking) {
            val rawId = res.getIdentifier("appfilter", "raw", packPackageName)
            if (rawId != 0) {
                runCatching {
                    res.openRawResource(rawId).use { stream ->
                        val parser = Xml.newPullParser()
                        parser.setInput(stream, "UTF-8")
                        parseAppFilterXmlFull(parser, result, installedPackages)
                    }
                }
            }
        }

        val maskSpec = result.toMaskSpec()
        if (result.componentToDrawable.isEmpty() &&
            result.packageToDrawable.isEmpty() &&
            result.calendarComponentPrefixes.isEmpty() &&
            !maskSpec.hasMasking
        ) {
            return null
        }

        return ParsedIconPack(
            packageName = packPackageName,
            resources = res,
            componentToDrawable = result.componentToDrawable,
            packageToDrawable = result.packageToDrawable,
            calendarComponentPrefixes = result.calendarComponentPrefixes,
            calendarPackagePrefixes = result.calendarPackagePrefixes,
            maskSpec = maskSpec
        )
    }

    /**
     * Backward-compatible XmlPullParser entry point used by existing JVM unit tests.
     */
    fun parseAppFilterXml(
        parser: XmlPullParser,
        componentOut: MutableMap<String, String>,
        packageOut: MutableMap<String, String>,
        allowedPackages: Set<String>? = null
    ) {
        val result = AppFilterParseResult(
            componentToDrawable = componentOut,
            packageToDrawable = packageOut
        )
        parseAppFilterXmlFull(parser, result, allowedPackages)
    }

    /**
     * Full XmlPullParser routine (unit-testable on JVM) extracting `<item>`, `<calendar>`,
     * `<iconback>`, `<iconmask>`, `<iconupon>`, and `<scale>` from ADW/Nova `appfilter.xml`.
     */
    fun parseAppFilterXmlFull(
        parser: XmlPullParser,
        out: AppFilterParseResult,
        allowedPackages: Set<String>? = null
    ) {
        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            if (eventType == XmlPullParser.START_TAG) {
                when (parser.name.lowercase()) {
                    "item" -> {
                        val rawComponent = parser.getAttributeValue(null, "component")?.trim()
                        val drawable = parser.getAttributeValue(null, "drawable")?.trim()
                        if (!rawComponent.isNullOrEmpty() && !drawable.isNullOrEmpty()) {
                            val inner = extractComponentInner(rawComponent)
                            if (inner != null) {
                                val slashIdx = inner.indexOf('/')
                                val pkg = if (slashIdx > 0) inner.substring(0, slashIdx) else null
                                if (allowedPackages == null || (pkg != null && pkg in allowedPackages)) {
                                    out.componentToDrawable[inner] = drawable
                                    out.componentToDrawable[normalizeComponentKey(inner)] = drawable
                                    if (pkg != null) {
                                        out.packageToDrawable.putIfAbsent(pkg, drawable)
                                    }
                                }
                            }
                        }
                    }
                    "calendar" -> {
                        val rawComponent = parser.getAttributeValue(null, "component")?.trim()
                        val prefix = parser.getAttributeValue(null, "prefix")?.trim()
                        if (!rawComponent.isNullOrEmpty() && !prefix.isNullOrEmpty()) {
                            val inner = extractComponentInner(rawComponent)
                            if (inner != null) {
                                val slashIdx = inner.indexOf('/')
                                val pkg = if (slashIdx > 0) inner.substring(0, slashIdx) else null
                                if (allowedPackages == null || (pkg != null && pkg in allowedPackages)) {
                                    out.calendarComponentPrefixes[inner] = prefix
                                    out.calendarComponentPrefixes[normalizeComponentKey(inner)] = prefix
                                    if (pkg != null) {
                                        out.calendarPackagePrefixes.putIfAbsent(pkg, prefix)
                                    }
                                }
                            }
                        }
                    }
                    "iconback" -> collectImageAttributes(parser, out.iconBacks)
                    "iconmask" -> collectImageAttributes(parser, out.iconMasks)
                    "iconupon" -> collectImageAttributes(parser, out.iconUpons)
                    "scale" -> {
                        val rawFactor = parser.getAttributeValue(null, "factor")?.trim()
                        val parsed = rawFactor?.toFloatOrNull()
                        if (parsed != null && parsed.isFinite() && parsed in 0.4f..1.25f) {
                            out.scaleFactor = parsed
                        }
                    }
                }
            }
            eventType = parser.next()
        }
    }

    private fun collectImageAttributes(parser: XmlPullParser, target: MutableList<String>) {
        val count = parser.attributeCount
        for (i in 0 until count) {
            val attrName = parser.getAttributeName(i)
            if (attrName != null && attrName.startsWith("img", ignoreCase = true)) {
                val value = parser.getAttributeValue(i)?.trim()
                if (!value.isNullOrEmpty()) {
                    target.add(value)
                }
            }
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
