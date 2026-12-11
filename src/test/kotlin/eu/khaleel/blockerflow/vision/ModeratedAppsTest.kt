package eu.khaleel.blockerflow.vision

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * In apps that delete nudity themselves (Facebook, Instagram, Threads, YouTube, TikTok) only one
 * very sure look blocks (owner, 2026-11-05). The release build blocked a JerryRigEverything
 * teardown reel in Facebook on two looks in a row: genitals 0.79, then 0.69.
 */
class ModeratedAppsTest {
    private val n = NudeNetLabels.ALL.size
    private fun reply(genitals: Float = 0f, breast: Float = 0f, fresh: Float = genitals) = VisionReply(
        FloatArray(n).also {
            it[NudeNetLabels.ALL.indexOf("MALE_GENITALIA_EXPOSED")] = genitals
            it[NudeNetLabels.ALL.indexOf("FEMALE_BREAST_EXPOSED")] = breast
        }, 14, 14, 100L, false, fresh
    )

    private fun run(app: String, looks: List<VisionReply>): List<WatcherCore.Outcome> {
        val c = WatcherCore()
        return looks.mapIndexed { i, r ->
            val t = i * 2000L
            c.lookStarted(t)
            c.onReply(app, r, app, t + 100, false)
        }
    }

    /** The Xiaomi log of 2026-11-05 22:34:17 to 22:34:57, the looks that read genitals. */
    private val jerryRig = listOf(
        reply(0.40f), reply(), reply(0.10f), reply(0.20f), reply(0.58f), reply(0.16f),
        reply(0.30f), reply(), reply(0.79f), reply(0.69f), reply(0.62f), reply(0.70f),
    )

    @Test fun jerryRigReelDoesNotBlockInFacebook() {
        assertTrue(run("com.facebook.katana", jerryRig).all { it == WatcherCore.Outcome.None })
    }

    @Test fun sameLooksStillBlockInTelegram() {
        assertTrue(run("org.telegram.messenger", jerryRig).any { it is WatcherCore.Outcome.Block })
    }

    @Test fun oneVerySureLookStillBlocksInModeratedApps() {
        for (app in listOf("com.facebook.katana", "com.instagram.android", "com.google.android.youtube", "com.zhiliaoapp.musically")) {
            assertTrue(app, run(app, listOf(reply(0.86f))).single() is WatcherCore.Outcome.Block)
        }
    }

    @Test fun xAndRedditAllowPornSoKeepTheNormalRules() {
        for (app in listOf("com.twitter.android", "com.reddit.frontpage")) {
            assertTrue(app, run(app, listOf(reply(0.79f), reply(0.69f))).any { it is WatcherCore.Outcome.Block })
        }
    }

    // Owner, 2026-11-10: apps that ban nudity and show mostly products, places, food or people at
    // work get the same strict rule, so a swimsuit, a skin coloured dish or a pool photo is not read
    // as explicit. Apps where porn has been found (Pinterest, Spotify, eBay, AliExpress, Vinted) or
    // is allowed (Snapchat chats, Tumblr, Bluesky, Twitch, Kick) keep the normal rules.
    private val lowAdultApps = listOf(
        "com.linkedin.android", "com.google.android.apps.youtube.kids", "com.android.vending",
        "com.google.android.apps.maps", "com.amazon.mShop.android.shopping", "de.zalando.mobile",
        "com.hm.goe", "com.inditex.zara", "com.zzkko", "com.einnovation.temu", "com.booking",
        "com.airbnb.android", "com.ubercab.eats", "com.deliveroo.orderapp", "com.dd.doordash",
        "com.wolt.android", // Duolingo is in TrustedApps since 2026-11-23 (never looked at).
    )

    @Test fun lowAdultAppsUseTheModeratedRule() {
        for (app in lowAdultApps) {
            assertTrue(app, app in WatcherCore.MODERATED_APPS)
            assertTrue(app, run(app, jerryRig).all { it == WatcherCore.Outcome.None })
            assertTrue(app, run(app, listOf(reply(0.86f))).single() is WatcherCore.Outcome.Block)
        }
    }

    @Test fun appsWherePornIsFoundKeepTheNormalRules() {
        for (app in listOf("com.pinterest", "com.spotify.music", "com.ebay.mobile", "com.alibaba.aliexpresshd",
                "fr.vinted", "com.snapchat.android", "com.tumblr", "com.bsky.app", "tv.twitch.android.app")) {
            assertTrue(app, app !in WatcherCore.MODERATED_APPS)
            assertTrue(app, run(app, jerryRig).any { it is WatcherCore.Outcome.Block })
        }
    }

    /** Report 2026-11-22 (1.0.32): a Roblox fishing game was blocked. Roblox bans nudity, so only one very sure look blocks there. */
    @Test fun robloxIsModerated() {
        assertTrue(run("com.roblox.client", jerryRig).all { it == WatcherCore.Outcome.None })
        assertTrue(run("com.roblox.client", listOf(reply(0.86f))).single() is WatcherCore.Outcome.Block)
    }
}
