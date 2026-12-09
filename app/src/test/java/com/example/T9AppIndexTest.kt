package com.example

import com.example.data.AppEntry
import com.example.data.T9AppIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class T9AppIndexTest {

    private val sampleApps = listOf(
        AppEntry("com.whatsapp", "com.whatsapp/.Main", "WhatsApp"),
        AppEntry("com.android.chrome", "com.android.chrome/.Main", "Google Chrome"),
        AppEntry("org.telegram.messenger", "org.telegram.messenger/.Main", "Telegram"),
        AppEntry("com.google.android.youtube", "com.google.android.youtube/.Main", "YouTube"),
        AppEntry("com.android.camera", "com.android.camera/.Main", "Camera"),
        AppEntry("com.android.calculator2", "com.android.calculator2/.Main", "Calculator")
    )

    @Test
    fun t9PrefixMatchesWhatsApp() {
        val index = T9AppIndex.build(sampleApps)
        // W(9) H(4) A(2) -> 942
        val results = index.search("942")
        assertTrue(results.isNotEmpty())
        assertEquals("com.whatsapp", results.first().packageName)
    }

    @Test
    fun t9InitialsMatchGoogleChrome() {
        val index = T9AppIndex.build(sampleApps)
        // G(4) C(2) -> 42
        val results = index.search("42")
        assertTrue(results.any { it.packageName == "com.android.chrome" })
    }

    @Test
    fun qwertySearchMatchesTelegram() {
        val index = T9AppIndex.build(sampleApps)
        val results = index.search("tele")
        assertEquals("org.telegram.messenger", results.firstOrNull()?.packageName)
    }

    @Test
    fun emptyQueryReturnsAllApps() {
        val index = T9AppIndex.build(sampleApps)
        assertEquals(sampleApps.size, index.search("").size)
    }
}
