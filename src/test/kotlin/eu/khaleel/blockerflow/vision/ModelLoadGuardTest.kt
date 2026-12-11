package eu.khaleel.blockerflow.vision

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Play vitals 2026-11-16: on a Nokia C30 (32-bit ARM, Android 11) loading the model crashed the
 * vision process natively (SIGBUS in OrtSession) 293 times. A load that never finished counts;
 * after [ModelLoadGuard.MAX_FAILED] the model is not loaded again until a day has passed or the app
 * is updated. A day, not for good: Android can also kill the process mid-load (low memory, the app
 * swiped away), and that must not switch the image check off for good.
 */
class ModelLoadGuardTest {
    private val day = ModelLoadGuard.RETRY_AFTER_MS
    private val t0 = 1_000_000_000L

    @Test fun firstLoadIsTried() {
        assertTrue(ModelLoadGuard.mayTry(null, version = 38, now = t0))
    }

    @Test fun twoUnfinishedLoadsStopTheTries() {
        var stored: String? = null
        stored = ModelLoadGuard.starting(stored, 38, t0)          // crashed
        assertTrue(ModelLoadGuard.mayTry(stored, 38, t0 + 1000))
        stored = ModelLoadGuard.starting(stored, 38, t0 + 2000)   // crashed again
        assertFalse(ModelLoadGuard.mayTry(stored, 38, t0 + 3000))
        assertFalse(ModelLoadGuard.mayTry(stored, 38, t0 + 2000 + day - 1))
    }

    @Test fun aDayLaterItIsTriedOnceMore() {
        val stored = ModelLoadGuard.starting(ModelLoadGuard.starting(null, 38, t0), 38, t0)
        assertTrue(ModelLoadGuard.mayTry(stored, 38, t0 + day))
        // That try crashing too stops it for another day.
        val again = ModelLoadGuard.starting(stored, 38, t0 + day)
        assertFalse(ModelLoadGuard.mayTry(again, 38, t0 + day + 1000))
    }

    @Test fun aFinishedLoadClearsTheCount() {
        assertTrue(ModelLoadGuard.mayTry(ModelLoadGuard.finished(38), 38, t0))
    }

    @Test fun anAppUpdateTriesAgain() {
        val stored = ModelLoadGuard.starting(ModelLoadGuard.starting(null, 38, t0), 38, t0)
        assertTrue(ModelLoadGuard.mayTry(stored, 39, t0 + 1000))
    }

    @Test fun unreadableOrOldRecordIsTried() {
        assertTrue(ModelLoadGuard.mayTry("garbage", 38, t0))
        assertTrue(ModelLoadGuard.mayTry("38:5", 38, t0))   // 1.0.31 test builds wrote no time
    }
}
