package eu.khaleel.blockerflow.vision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LookPolicyTest {
    private val open = LookGate(adultOn = true, consent = true, sdk = 30, screenOn = true)
    private val own = "eu.khaleel.blockerflow"
    private val skip = setOf("com.miui.home", "com.android.systemui", "com.google.android.inputmethod.latin")

    @Test fun gateOpenWhenEverythingAllows() = assertTrue(LookPolicy.gateOpen(open))

    @Test fun gateClosedTakesNoScreenshot() {
        assertFalse(LookPolicy.gateOpen(open.copy(adultOn = false)))
        assertFalse(LookPolicy.gateOpen(open.copy(consent = false)))
        assertFalse(LookPolicy.gateOpen(open.copy(sdk = 29)))
        assertFalse(LookPolicy.gateOpen(open.copy(screenOn = false)))
    }

    @Test fun neverLooksAtOwnOrSystemWindows() {
        assertFalse(LookPolicy.covers(own, ownPackage = own, skip = skip))
        for (p in skip) assertFalse(p, LookPolicy.covers(p, ownPackage = own, skip = skip))
    }

    /** Owner, 2026-11-01: every app is looked at, not a list of kinds (a file manager was missed). */
    @Test fun everyOtherAppIsCovered() {
        for (p in listOf("com.sec.android.app.sbrowser", "com.miui.gallery", "com.whatsapp", "org.telegram.messenger",
            "com.mi.android.globalFileexplorer", "com.zhiliaoapp.musically.go", "com.some.vault.calculator",
            "com.supercell.clashofclans", "com.google.android.apps.maps"))
            assertTrue(p, LookPolicy.covers(p, ownPackage = own, skip = skip))
    }

    /** Owner, 2026-11-01: apps where porn is impossible are never looked at; the same on every phone. */
    @Test fun universalToolsAreNeverLookedAt() {
        for (p in listOf("com.android.deskclock", "com.google.android.deskclock", "com.sec.android.app.clockpackage",
            "com.miui.calculator", "com.google.android.calculator", "com.sec.android.app.popupcalculator",
            "com.google.android.calendar", "com.google.android.apps.authenticator2", "com.azure.authenticator",
            "com.samsung.android.lool", "com.miui.cleaner", "com.google.android.apps.wellbeing"))
            assertFalse(p, LookPolicy.covers(p, ownPackage = own, skip = skip))
        // A "calculator" vault has its own name and stays looked at.
        assertTrue(LookPolicy.covers("com.calculator.vault.hide.photos", ownPackage = own, skip = skip))
    }

    @Test fun videoCallsAreNeverLookedAt() {
        for (p in LookPolicy.CALL_APPS) assertFalse(p, LookPolicy.covers(p, ownPackage = own, skip = skip))
        assertFalse("WhatsApp call", LookPolicy.covers("com.whatsapp", own, skip, "com.whatsapp.voipcalling.VoipActivityV2"))
        assertFalse(LookPolicy.covers("com.facebook.orca", own, skip, "com.facebook.rtc.activities.WebrtcIncallActivity"))
        assertTrue("WhatsApp chat", LookPolicy.covers("com.whatsapp", own, skip, "com.whatsapp.Conversation"))
        assertTrue("not a call", LookPolicy.covers("com.example", own, skip, "com.example.RecallListActivity"))
    }

    /** Owner, 2026-11-01: apps outside the old list (maps, games...) are looked at half as often. */
    @Test fun otherAppsAtHalfPace() {
        assertEquals(3000L, LookPolicy.nextDelayMs(lastLookCounted = false, quietLooks = 0, fullSpeed = false))
        assertEquals(6000L, LookPolicy.nextDelayMs(lastLookCounted = false, quietLooks = 4, fullSpeed = false))
        assertEquals("something seen: fast again", 400L, LookPolicy.nextDelayMs(lastLookCounted = true, quietLooks = 0, fullSpeed = false))
    }

    @Test fun whereItMattersRunsAtFullSpeed() {
        for (p in listOf("com.whatsapp", "org.telegram.messenger", "com.instagram.android", "com.reddit.frontpage", "com.mi.android.globalFileexplorer"))
            assertTrue(p, LookPolicy.fullSpeed(p, isBrowser = false, opensMedia = false))
        assertTrue(LookPolicy.fullSpeed("com.sec.android.app.sbrowser", isBrowser = true, opensMedia = false))
        assertTrue(LookPolicy.fullSpeed("com.miui.gallery", isBrowser = false, opensMedia = true))
        // YouTube removes porn itself (owner, 2026-11-01): half speed, like maps and games.
        for (p in listOf("com.google.android.apps.maps", "com.supercell.clashofclans", "com.miui.calculator", "com.google.android.youtube"))
            assertFalse(p, LookPolicy.fullSpeed(p, isBrowser = false, opensMedia = false))
    }

    @Test fun pace() {
        assertEquals(400L, LookPolicy.nextDelayMs(lastLookCounted = true, quietLooks = 0))
        assertEquals(1500L, LookPolicy.nextDelayMs(lastLookCounted = false, quietLooks = 3))
        assertEquals(3000L, LookPolicy.nextDelayMs(lastLookCounted = false, quietLooks = 4))
        assertEquals(400L, LookPolicy.nextDelayMs(lastLookCounted = true, quietLooks = 9))
    }

    @Test fun modelUnloadsAfterTenIdleMinutes() = assertEquals(600_000L, LookPolicy.UNLOAD_AFTER_MS)
}
