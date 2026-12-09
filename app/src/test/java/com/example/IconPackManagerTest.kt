package com.example

import android.content.Context
import android.util.Xml
import androidx.test.core.app.ApplicationProvider
import com.example.data.DesktopItem
import com.example.data.IconPackManager
import com.example.data.IconShape
import com.example.data.LauncherSettings
import com.example.data.LauncherStorage
import com.example.data.NotificationBadgeMode
import com.example.data.PersistedLayout
import com.example.data.normalizeComponentKey
import java.io.StringReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class IconPackManagerTest {

    @Test
    fun parseAppFilterXml_mapsComponentAndPackageDrawables() {
        val sampleXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <resources>
                <item component="ComponentInfo{com.google.android.gm/com.google.android.gm.ConversationListActivityGmail}" drawable="ic_gmail_custom" />
                <item component="ComponentInfo{com.android.chrome/.Main}" drawable="ic_chrome_custom" />
                <item component="ComponentInfo{com.whatsapp/com.whatsapp.Main}" drawable="ic_whatsapp" />
                <item component="malformed_entry" drawable="ignored" />
            </resources>
        """.trimIndent()

        val parser = Xml.newPullParser()
        parser.setInput(StringReader(sampleXml))

        val componentMap = HashMap<String, String>()
        val packageMap = HashMap<String, String>()
        IconPackManager.parseAppFilterXml(parser, componentMap, packageMap)

        assertEquals(
            "ic_gmail_custom",
            componentMap["com.google.android.gm/com.google.android.gm.ConversationListActivityGmail"]
        )
        assertEquals(
            "ic_gmail_custom",
            componentMap["com.google.android.gm/.ConversationListActivityGmail"]
        )
        assertEquals("ic_chrome_custom", componentMap["com.android.chrome/.Main"])
        assertEquals("ic_chrome_custom", componentMap["com.android.chrome/com.android.chrome.Main"])
        assertEquals("ic_whatsapp", packageMap["com.whatsapp"])
        assertNull(componentMap["malformed_entry"])

        // Filtered parse retains ONLY installed packages (saves 5-15 MB RAM on huge icon packs)
        val filteredParser = Xml.newPullParser()
        filteredParser.setInput(StringReader(sampleXml))
        val filteredComp = HashMap<String, String>()
        val filteredPkg = HashMap<String, String>()
        IconPackManager.parseAppFilterXml(
            parser = filteredParser,
            componentOut = filteredComp,
            packageOut = filteredPkg,
            allowedPackages = setOf("com.android.chrome")
        )
        assertEquals("ic_chrome_custom", filteredPkg["com.android.chrome"])
        assertNull(filteredPkg["com.whatsapp"])
        assertNull(filteredPkg["com.google.android.gm"])
    }

    @Test
    fun normalizeComponentKey_handlesShortAndFullClassNames() {
        assertEquals(
            "com.example.app/com.example.app.MainActivity",
            normalizeComponentKey("com.example.app/.MainActivity")
        )
        assertEquals(
            "com.example.app/.MainActivity",
            normalizeComponentKey("com.example.app/com.example.app.MainActivity")
        )
        assertEquals(
            "com.example.app/org.other.Activity",
            normalizeComponentKey("com.example.app/org.other.Activity")
        )
    }

    @Test
    fun phase2SettingsAndPinnedShortcuts_surviveJsonBackupRoundTrip() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val storage = LauncherStorage(context)

        val pinned = DesktopItem.PinnedShortcut(
            id = "sc_chrome_pwa_1",
            packageName = "com.android.chrome",
            shortcutId = "webapp_docs",
            label = "Google Docs",
            page = 0,
            col = 2,
            row = 3
        )
        val layout = PersistedLayout(
            items = listOf(pinned),
            dockPackages = listOf("com.android.chrome"),
            pageCount = 1
        )
        val settings = LauncherSettings(
            iconShape = IconShape.TEARDROP,
            iconPackPackage = "com.test.iconpack",
            dynamicColorEnabled = true,
            themedIconsEnabled = true,
            notificationBadgesEnabled = true,
            notificationBadgeMode = NotificationBadgeMode.NUMBER_COUNT
        )

        val json = storage.exportBackupJson(layout, settings)
        val restored = storage.importBackupJson(json)
        assertNotNull(restored)

        val (restoredLayout, restoredSettings) = restored!!
        assertEquals(IconShape.TEARDROP, restoredSettings.iconShape)
        assertEquals("com.test.iconpack", restoredSettings.iconPackPackage)
        assertEquals(true, restoredSettings.dynamicColorEnabled)
        assertEquals(true, restoredSettings.themedIconsEnabled)
        assertEquals(true, restoredSettings.notificationBadgesEnabled)
        assertEquals(NotificationBadgeMode.NUMBER_COUNT, restoredSettings.notificationBadgeMode)

        val restoredPinned = restoredLayout.items.filterIsInstance<DesktopItem.PinnedShortcut>().single()
        assertEquals("com.android.chrome", restoredPinned.packageName)
        assertEquals("webapp_docs", restoredPinned.shortcutId)
        assertEquals("Google Docs", restoredPinned.label)
        assertEquals(2, restoredPinned.col)
        assertEquals(3, restoredPinned.row)
    }
}
