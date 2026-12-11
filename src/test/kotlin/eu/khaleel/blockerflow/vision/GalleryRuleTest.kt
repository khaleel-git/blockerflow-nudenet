package eu.khaleel.blockerflow.vision

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Galleries hold the user's own photos (owner, 2026-11-16: wrong blocks in Photos). There a still
 * picture blocks only on one very sure look; half-sure looks no longer add up. A playing video
 * keeps the moving-video rule, so a saved porn video is still blocked.
 */
class GalleryRuleTest {
    private val n = NudeNetLabels.ALL.size
    private fun reply(genitals: Float = 0f, fresh: Float = 0f) = VisionReply(
        FloatArray(n).also { it[NudeNetLabels.ALL.indexOf("MALE_GENITALIA_EXPOSED")] = genitals }, 14, 14, 100L, false, fresh
    )

    private fun run(looks: List<VisionReply>, gallery: Boolean): List<WatcherCore.Outcome> {
        val c = WatcherCore()
        return looks.mapIndexed { i, r ->
            val t = i * 2000L
            c.lookStarted(t)
            c.onReply("com.google.android.apps.photos", r, "com.google.android.apps.photos", t + 100, false, gallery = gallery)
        }
    }

    private val halfSure = listOf(reply(0.79f), reply(0.69f), reply(0.70f))

    @Test fun halfSureLooksAtAPhotoDoNotBlockInAGallery() {
        assertTrue(run(halfSure, gallery = true).all { it == WatcherCore.Outcome.None })
        assertTrue("other apps unchanged", run(halfSure, gallery = false).any { it is WatcherCore.Outcome.Block })
    }

    @Test fun oneVerySureLookBlocksInAGallery() {
        assertTrue(run(listOf(reply(0.86f)), gallery = true).single() is WatcherCore.Outcome.Block)
    }

    @Test fun aPlayingVideoStillBlocksInAGallery() {
        val video = List(8) { reply(fresh = 0.7f) }
        assertTrue(run(video, gallery = true).any { it is WatcherCore.Outcome.Block })
    }

    @Test fun galleriesAreMediaAppsThatAreNotBrowsersChatsOrSocialApps() {
        assertTrue(LookPolicy.isGallery("com.miui.gallery", isBrowser = false, opensMedia = true))
        assertTrue(LookPolicy.isGallery("org.videolan.vlc", isBrowser = false, opensMedia = true))
        // Known galleries count even where the video probe missed them.
        assertTrue(LookPolicy.isGallery("com.google.android.apps.photos", isBrowser = false, opensMedia = false))
        assertTrue(LookPolicy.isGallery("com.sec.android.gallery3d", isBrowser = false, opensMedia = false))
        assertFalse(LookPolicy.isGallery("com.android.chrome", isBrowser = true, opensMedia = true))
        assertFalse(LookPolicy.isGallery("org.telegram.messenger", isBrowser = false, opensMedia = true))
        assertFalse(LookPolicy.isGallery("com.whatsapp", isBrowser = false, opensMedia = true))
        assertFalse(LookPolicy.isGallery("com.example.notes", isBrowser = false, opensMedia = false))
    }

    /**
     * Owner, 2026-11-16 (report "Explicit picture in WhatsApp", "it wasn't a explicit pic"): private
     * chats hold family and holiday photos, so they get the gallery rule too. Telegram and Discord,
     * where porn channels are common, keep the normal rules.
     */
    @Test fun privateChatsUseTheGalleryRule() {
        for (p in listOf("com.whatsapp", "com.whatsapp.w4b", "com.facebook.orca", "org.thoughtcrime.securesms",
                "com.viber.voip", "jp.naver.line.android"))
            assertTrue(p, LookPolicy.strictStills(p, isBrowser = false, opensMedia = false))
        for (p in listOf("org.telegram.messenger", "com.discord", "com.twitter.android", "com.android.chrome"))
            assertFalse(p, LookPolicy.strictStills(p, isBrowser = p == "com.android.chrome", opensMedia = false))
        assertTrue(LookPolicy.strictStills("com.miui.gallery", isBrowser = false, opensMedia = true))
    }
}
