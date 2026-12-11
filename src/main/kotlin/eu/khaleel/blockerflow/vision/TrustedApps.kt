package eu.khaleel.blockerflow.vision

import java.io.InputStream

/**
 * Useful apps the picture check never looks at (owner, 2026-11-23, after "Explicit picture in Kindle",
 * note "scrolling through kindle": "completely ignore explicit picture check on some useful apps like
 * kindle"). E-readers, Bible and Quran apps, office, notes, learning, banks, government ID, airlines,
 * trains, authenticators and similar apps that show a curated catalogue, the user's own data, or tools.
 *
 * The list itself is shared/blocklists/categories/trusted-apps/apps.txt (owner, 2026-11-23: "keep a
 * list like we do for the porn list on Cloudflare"). It ships in the app as [LIST_PATH] and is replaced
 * by the signed list packs from lists.blockerflow.net, so apps can be added or taken out without an app
 * update. The file's header has the rules and the apps deliberately left out (email, file openers,
 * user uploads). Until it is loaded the set is empty, which only means more looks, never fewer.
 */
object TrustedApps {
    const val LIST_PATH = "trusted-apps/apps.txt"

    private val PACKAGE = Regex("[a-zA-Z][\\w]*(\\.[\\w]+)+")

    /** The packages never looked at; replaced as a whole by [load]. */
    @Volatile
    var ALL: Set<String> = emptySet()
        private set

    /** Package names from the list file: one per line, `#` starts a comment, anything else is skipped. */
    fun parse(lines: List<String>): Set<String> =
        lines.map { it.substringBefore('#').trim() }.filter { PACKAGE.matches(it) }.toSet()

    /** Reads the list through [open] (the pack's file, else the bundled one); a failed read keeps the current set. */
    fun load(open: (String) -> InputStream) {
        val loaded = try { open(LIST_PATH).bufferedReader().use { parse(it.readLines()) } } catch (e: Exception) { null }
        if (loaded != null) ALL = loaded
    }
}
