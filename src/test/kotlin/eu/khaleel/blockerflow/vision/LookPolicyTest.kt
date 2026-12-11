package eu.khaleel.blockerflow.vision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LookPolicyTest {
    private val open = LookGate(picturesOn = true, consent = true, sdk = 30, screenOn = true, modelReady = true)
    private val own = "eu.khaleel.blockerflow"
    private val skip = setOf("com.miui.home", "com.android.systemui", "com.google.android.inputmethod.latin")

    @Test fun gateOpenWhenEverythingAllows() = assertTrue(LookPolicy.gateOpen(open))

    @Test fun gateClosedTakesNoScreenshot() {
        assertFalse(LookPolicy.gateOpen(open.copy(picturesOn = false)))
        assertFalse(LookPolicy.gateOpen(open.copy(consent = false)))
        assertFalse(LookPolicy.gateOpen(open.copy(sdk = 29)))
        assertFalse(LookPolicy.gateOpen(open.copy(screenOn = false)))
    }

    /**
     * Emulator, 2026-11-13: without the model, every look started `:vision`, which found nothing,
     * asked Play and ended itself; seven starts (and seven Play requests) in 90 seconds.
     */
    @Test fun gateStaysClosedUntilTheModelIsOnThePhone() {
        assertFalse(LookPolicy.gateOpen(open.copy(modelReady = false)))
    }

    @Test fun neverLooksAtOwnOrSystemWindows() {
        assertFalse(LookPolicy.covers(own, ownPackage = own, skip = skip))
        for (p in skip) assertFalse(p, LookPolicy.covers(p, ownPackage = own, skip = skip))
    }

    /** Owner, 2026-11-01: every app is looked at, not a list of kinds (a file manager was missed). */
    @Test fun everyOtherAppIsCovered() {
        for (p in listOf("com.sec.android.app.sbrowser", "com.miui.gallery", "com.whatsapp", "org.telegram.messenger",
            "com.mi.android.globalFileexplorer", "com.pinterest", "com.some.vault.calculator",
            "com.supercell.clashofclans", "com.snapchat.android"))
            // Chat apps that can call are looked at once their screen is known (not a call screen).
            assertTrue(p, LookPolicy.covers(p, ownPackage = own, skip = skip, screenClass = if (p in LookPolicy.CALLING_APPS) "$p.Conversation" else null))
    }

    /** Owner, 2026-11-16: wrong picture blocks reported there; Messenger (a chat app) is still looked at. */
    @Test fun youTubeAndFacebookAreNeverLookedAt() {
        for (p in listOf("com.google.android.youtube", "com.google.android.apps.youtube.music",
            "com.google.android.apps.youtube.kids", "com.facebook.katana", "com.facebook.lite"))
            assertFalse(p, LookPolicy.covers(p, ownPackage = own, skip = skip, screenClass = "$p.MainActivity"))
        assertTrue(LookPolicy.covers("com.facebook.orca", own, skip, "com.facebook.orca.ThreadViewActivity"))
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

    // Owner, 2026-11-11: a WhatsApp video call shrunk to a floating window was screenshot with the
    // app under it. The call itself is never looked at; the app under it still is where possible.
    @Test fun aFloatingCallIsLeftOutOfTheScreenshot() {
        assertEquals(LookPolicy.Shot.WHOLE_SCREEN, LookPolicy.shotFor(floating = emptyList(), sdk = 34))
        assertEquals(LookPolicy.Shot.WHOLE_SCREEN, LookPolicy.shotFor(floating = listOf("com.google.android.youtube"), sdk = 34))
        assertEquals(LookPolicy.Shot.ACTIVE_WINDOW, LookPolicy.shotFor(floating = listOf("com.whatsapp"), sdk = 34))
        assertEquals(LookPolicy.Shot.ACTIVE_WINDOW, LookPolicy.shotFor(floating = listOf("us.zoom.videomeetings"), sdk = 35))
        assertEquals(LookPolicy.Shot.NONE, LookPolicy.shotFor(floating = listOf("org.telegram.messenger"), sdk = 33))
        // A floating window Android gives no app name for ("") is treated as a call.
        assertEquals(LookPolicy.Shot.ACTIVE_WINDOW, LookPolicy.shotFor(floating = listOf(""), sdk = 34))
    }

    // Owner's Xiaomi, 2026-11-11: the blocker restarted during a WhatsApp Business video call; the
    // call screen was never announced to the new service, so the call was looked at every 2 s.
    @Test fun aCallingAppWithAnUnknownScreenIsNotLookedAt() {
        assertFalse(LookPolicy.covers("com.whatsapp.w4b", own, skip, screenClass = null))
        assertTrue(LookPolicy.covers("com.whatsapp.w4b", own, skip, screenClass = "com.whatsapp.Conversation"))
        assertTrue(LookPolicy.covers("com.snapchat.android", own, skip, screenClass = null))
    }

    /** Owner, 2026-11-23 ("Explicit picture in Kindle"): useful apps are never looked at; apps that open any file still are. */
    /** The list as it ships: shared/blocklists/categories/trusted-apps/apps.txt. */
    private fun loadTrustedApps() =
        TrustedApps.load { java.io.File("../../shared/blocklists/categories/$it").inputStream() }

    @Test fun trustedAppsAreNeverLookedAtButFileOpenersAre() {
        loadTrustedApps()
        for (p in listOf("com.amazon.kindle", "com.google.android.apps.books", "com.sirma.mobile.bible.android",
            "com.quran.labs.androidquran", "com.microsoft.office.word", "org.khanacademy.android", "com.duolingo"))
            assertFalse(p, LookPolicy.covers(p, ownPackage = own, skip = skip))
        // Second pass 2026-11-23: banks, airlines, authenticators skipped; user-upload apps and Gmail still looked at.
        for (p in listOf("com.hdfcbank.android.now", "com.afklm.mobile.android.gomobile.klm", "com.bitwarden.authenticator", "in.gov.uidai.pehchaan"))
            assertFalse(p, LookPolicy.covers(p, ownPackage = own, skip = skip))
        for (p in listOf("com.adobe.reader", "com.google.android.apps.docs", "wp.wattpad", "com.google.android.gm", "com.dropbox.android",
            "com.scribd.app.reader0", "com.sololearn", "com.myfitnesspal.android", "com.jio.myjio"))
            assertTrue(p, LookPolicy.covers(p, ownPackage = own, skip = skip))
    }

    /** A trusted app is never also in the moderated or open lists (one rule per app). */
    @Test fun trustedAppsHaveOneRule() {
        loadTrustedApps()
        assertTrue(TrustedApps.ALL.size > 80)
        assertTrue(TrustedApps.ALL.intersect(WatcherCore.MODERATED_APPS).toString(), TrustedApps.ALL.intersect(WatcherCore.MODERATED_APPS).isEmpty())
        assertTrue(TrustedApps.ALL.intersect(WatcherCore.OPEN_APPS).isEmpty())
        assertTrue(TrustedApps.ALL.all { Regex("[a-zA-Z][\\w]*(\\.[\\w]+)+").matches(it) })
        // Never in the list: mail, files, user uploads (owner, 2026-11-23: "dont add gmail").
        for (p in listOf("com.google.android.gm", "com.google.android.apps.docs", "com.scribd.app.reader0", "com.sololearn"))
            assertFalse(p, p in TrustedApps.ALL)
        // No overlap with the tools that are already never looked at.
        assertTrue(TrustedApps.ALL.intersect(LookPolicy.SAFE_TOOLS).toString(), TrustedApps.ALL.intersect(LookPolicy.SAFE_TOOLS).isEmpty())
    }

    @Test fun theListFileParses() {
        val set = TrustedApps.parse(listOf("# comment", "", "com.amazon.kindle", "  de.flixbus.app  # buses", "not a package", "a.b"))
        assertEquals(setOf("com.amazon.kindle", "de.flixbus.app", "a.b"), set)
    }

    @Test fun aFailedReadKeepsTheList() {
        loadTrustedApps()
        val before = TrustedApps.ALL
        TrustedApps.load { throw java.io.FileNotFoundException(it) }
        assertEquals(before, TrustedApps.ALL)
    }

    /** Owner, 2026-11-27 (report: "Just a normal youtube video" in Brave): YouTube is never looked at, in browsers too. */
    @Test fun youtubeInABrowserIsNeverLookedAt() {
        val brave = "com.brave.browser"
        for (host in listOf("youtube.com", "m.youtube.com", "www.youtube.com", "music.youtube.com", "youtu.be", "youtubekids.com", "www.youtube-nocookie.com")) {
            assertFalse(host, LookPolicy.covers(brave, "own", emptySet(), host = host))
        }
        assertTrue(LookPolicy.covers(brave, "own", emptySet(), host = "notyoutube.com"))
        assertTrue(LookPolicy.covers(brave, "own", emptySet(), host = null))
    }

    @Test fun aiChatAppsAndSitesAreNeverLookedAt() {
        assertFalse(LookPolicy.covers("com.openai.chatgpt", own, skip, "x.Main"))
        assertTrue(LookPolicy.isNotLookedSite("chatgpt.com"))
        assertTrue(LookPolicy.isNotLookedSite("gemini.google.com"))
        assertFalse("Google search is still looked at", LookPolicy.isNotLookedSite("www.google.com"))
    }
}
