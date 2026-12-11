package eu.khaleel.blockerflow.vision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner, 2026-11-10 (Xiaomi, Play update to 1.0.28): Play's handover of the image model right after
 * the update failed (the app's receiving service was still switched off), and the app asked Play only
 * once per process, so "Image check downloading" stayed until the app was restarted. A second request
 * delivered it in 2 seconds. The app now asks again while the model is missing, at most once a minute.
 */
class ModelFetchPolicyTest {
    private val minute = 60_000L

    @Test fun asksAtOnceTheFirstTime() {
        assertTrue(ModelFetchPolicy.shouldAsk(lastAskedAtMs = null, nowMs = 5_000L))
    }

    @Test fun asksAgainAfterAMinuteWhileTheModelIsMissing() {
        assertFalse(ModelFetchPolicy.shouldAsk(lastAskedAtMs = 10_000L, nowMs = 10_000L + minute - 1))
        assertTrue(ModelFetchPolicy.shouldAsk(lastAskedAtMs = 10_000L, nowMs = 10_000L + minute))
    }

    /** 2026-11-13: a phone where Play cannot deliver is not asked every minute all day. */
    @Test fun waitsLongerAfterEachRequestUpToHalfAnHour() {
        assertEquals(minute, ModelFetchPolicy.intervalMs(timesAsked = 1))
        assertEquals(2 * minute, ModelFetchPolicy.intervalMs(timesAsked = 2))
        assertEquals(4 * minute, ModelFetchPolicy.intervalMs(timesAsked = 3))
        assertEquals(30 * minute, ModelFetchPolicy.intervalMs(timesAsked = 6))
        assertEquals(30 * minute, ModelFetchPolicy.intervalMs(timesAsked = 50))
        assertFalse(ModelFetchPolicy.shouldAsk(lastAskedAtMs = 0L, nowMs = 2 * minute - 1, timesAsked = 2))
        assertTrue(ModelFetchPolicy.shouldAsk(lastAskedAtMs = 0L, nowMs = 2 * minute, timesAsked = 2))
    }

    /** Emulator, 2026-11-13: after Clear data the app asked Play before the notice was accepted. */
    @Test fun asksOnlyOnceTheImageCheckIsOnAndAgreedTo() {
        assertTrue(ModelFetchPolicy.mayAsk(picturesOn = true, consent = true))
        assertFalse(ModelFetchPolicy.mayAsk(picturesOn = true, consent = false))
        assertFalse(ModelFetchPolicy.mayAsk(picturesOn = false, consent = true))
    }

    @Test fun theAsksFileIsReadSafely() {
        org.junit.Assert.assertEquals(1_700_000_000_000L to 3, ModelFetchPolicy.parse("1700000000000 3\n"))
        org.junit.Assert.assertEquals(null to 0, ModelFetchPolicy.parse(""))
        org.junit.Assert.assertEquals(null to 0, ModelFetchPolicy.parse("garbage"))
        org.junit.Assert.assertEquals(null to 0, ModelFetchPolicy.parse("123 -1"))
    }
}
