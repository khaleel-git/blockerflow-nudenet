package eu.khaleel.blockerflow.vision

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

/** Which installed apps the image check treats specially, asked of Android itself. */
object DeviceApps {

    /**
     * Galleries and video players: apps that open a video file, asked the way Android's own
     * "Open with" asks (a content address plus a concrete type). Device-found 2026-10-31 on HyperOS:
     * a type-only query (any image type, no address) misses the Xiaomi Gallery, and an image query also
     * returns PDF readers, document scanners, chat and banking apps, which the disclosure does not
     * name and which are not where pictures are browsed. Video openers are galleries and players.
     */
    fun mediaOpeners(pm: PackageManager): Set<String> = try {
        listOf("video/mp4", "video/*").flatMap { type ->
            val probe = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://media/external/video/media/1"), type)
            pm.queryIntentActivities(probe, PackageManager.MATCH_ALL).map { it.activityInfo.packageName }
        }.toSet()
    } catch (e: RuntimeException) {
        emptySet()
    }

    /**
     * Never looked at: home screens and the system UI (nothing to see), and cameras and the phone
     * dialer (the viewfinder shows the user themselves; a call must never be interrupted). Cameras
     * are the apps that take a photo or a video for another app; "a camera app" in general also
     * returns Snapchat on the Xiaomi (2026-11-01), which must stay looked at.
     */
    fun neverLooked(pm: PackageManager): Set<String> = try {
        listOf(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE),
            Intent(android.provider.MediaStore.ACTION_VIDEO_CAPTURE),
            Intent(Intent.ACTION_DIAL)
        ).flatMap { probe -> pm.queryIntentActivities(probe, PackageManager.MATCH_ALL).map { it.activityInfo.packageName } }
            .toSet() + SYSTEM
    } catch (e: RuntimeException) {
        SYSTEM
    }

    private val SYSTEM = setOf("com.android.systemui", "android", "com.android.settings", "com.miui.securitycenter")
}
