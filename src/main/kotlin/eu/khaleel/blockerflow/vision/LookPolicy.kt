package eu.khaleel.blockerflow.vision

/** Everything that must be true before the image check takes a single screenshot. */
data class LookGate(
    /** "Block adult content" is on; the image check is part of it, not a switch of its own. */
    val adultOn: Boolean,
    /** The user accepted the disclosure that covers looking at pictures on screen. */
    val consent: Boolean,
    /** Android 11 (API 30) is the first with screenshots for accessibility services. */
    val sdk: Int,
    val screenOn: Boolean
)

/** When and where the image check looks. Pure, so every rule here is a unit test. */
object LookPolicy {

    const val MIN_SDK = 30

    /** The ordinary pace; Android refuses screenshots asked for too close together. */
    const val NORMAL_MS = 1500L
    /** After a look that counted: confirm before a short clip is swiped away. */
    const val CONFIRM_MS = 400L
    /** After [QUIET_AFTER] looks in a row that found only flat interface. */
    const val QUIET_MS = 3000L
    const val QUIET_AFTER = 4

    /** The model is given back after this long with no covered app in front (or at screen off). */
    const val UNLOAD_AFTER_MS = 600_000L

    /**
     * Video-call apps: a wrong block in the middle of a call would be the worst kind. Their chats
     * (WhatsApp, Telegram, Messenger) are looked at; only call screens are left out ([isCallScreen]).
     */
    val CALL_APPS: Set<String> = setOf(
        "com.google.android.apps.tachyon",   // Google Meet (was Duo)
        "us.zoom.videomeetings", "com.microsoft.teams", "com.skype.raider", "com.skype.m2",
        "com.android.incallui", "com.google.android.dialer", "com.samsung.android.incallui", "com.samsung.android.dialer"
    )

    /** A call screen inside a chat app: WhatsApp's VoipActivity, Messenger's WebrtcIncallActivity... */
    private val CALL_SCREEN = Regex("(?i)(voip|incall|videocall|voicecall|callactivity|callscreen)")

    fun isCallScreen(screenClass: String?): Boolean =
        screenClass?.substringAfterLast('.')?.let { CALL_SCREEN.containsMatchIn(it) } == true

    /**
     * Where porn is common and the image check looks at full speed: messengers and social apps
     * (besides every browser and every gallery or player, found on the phone: [fullSpeed]). Every
     * other app is looked at half as often (owner, 2026-11-01: maps, games, tools; and YouTube,
     * which removes porn itself: what gets through there is suggestive, which is not blocked anyway).
     */
    val FULL_SPEED_APPS: Set<String> = setOf(
        // Messengers
        "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "org.telegram.messenger.web",
        "org.thoughtcrime.securesms", "com.discord", "com.facebook.orca", "com.facebook.mlite",
        "jp.naver.line.android", "com.viber.voip", "com.kakao.talk", "com.imo.android.imoim",
        // Social apps
        "com.twitter.android", "com.instagram.android", "com.instagram.lite", "com.facebook.katana",
        "com.facebook.lite", "com.snapchat.android", "com.reddit.frontpage", "com.zhiliaoapp.musically",
        "com.zhiliaoapp.musically.go", "com.tiktok.lite.go",
        "com.ss.android.ugc.trill", "com.pinterest", "com.tumblr",
        "com.vkontakte.android", "org.joinmastodon.android", "com.bsky.app"
    )

    /**
     * File managers: they show pictures in their own preview but do not open videos, so they are
     * not found as media openers (device-found 2026-11-01: the Xiaomi File Manager was never looked at).
     */
    val FILE_MANAGERS: Set<String> = setOf(
        "com.mi.android.globalFileexplorer", "com.android.fileexplorer",           // Xiaomi
        "com.google.android.apps.nbu.files",                                        // Files by Google
        "com.google.android.documentsui", "com.android.documentsui",               // Android's Files
        "com.sec.android.app.myfiles",                                              // Samsung My Files
        "com.coloros.filemanager", "com.oneplus.filemanager",                       // Oppo, Realme, OnePlus
        "com.huawei.filemanager", "com.hihonor.filemanager",                        // Huawei, Honor
        "com.android.filemanager", "com.motorola.filemanager", "com.asus.filemanager",
        "com.estrongs.android.pop", "com.ghisler.android.TotalCommander", "pl.solidexplorer2",
        "com.mixplorer", "com.mixplorer.silver", "nextapp.fx", "com.alphainventor.filemanager",
        "com.rhmsoft.fm", "com.cvinfo.filemanager"
    )

    fun fullSpeed(pkg: String, isBrowser: Boolean, opensMedia: Boolean): Boolean =
        isBrowser || opensMedia || pkg in FULL_SPEED_APPS || pkg in FILE_MANAGERS

    fun gateOpen(g: LookGate): Boolean = g.adultOn && g.consent && g.sdk >= MIN_SDK && g.screenOn

    /**
     * @param skip launchers, system UI and keyboards: never something the user is looking at.
     */
    /**
     * Every app is looked at (owner, 2026-11-01), except [skip] (home screens, system UI, keyboards,
     * cameras and the dialer, found on the phone: [DeviceApps.neverLooked]), Blockerflow itself,
     * video-call apps ([CALL_APPS]) and call screens inside chat apps ([isCallScreen]). Before, only
     * listed kinds (browsers, messengers, social, galleries) were, and a file manager was missed.
     */
    fun covers(pkg: String, ownPackage: String, skip: Set<String>, screenClass: String? = null): Boolean =
        pkg != ownPackage && pkg !in skip && pkg !in CALL_APPS && pkg !in SAFE_TOOLS && !isCallScreen(screenClass)

    /**
     * Universal tools where porn is impossible (owner, 2026-11-01), by their standard package names
     * on Android, Google, Samsung, Xiaomi, Oppo/OnePlus/Realme, Huawei/Honor and Vivo: the same on
     * every phone, nothing learned from one user. Clocks, calculators, calendars, authenticators and
     * the makers' system tools. Banks need no list: most hide their screens from screenshots, and
     * the rest are looked at half as often. A rule from permissions (no internet and no photo
     * access) was tried and dropped: on a real phone it picked Gemini, Google Assistant and websites
     * installed from Chrome (a way around the check), and missed clocks and calculators, which go online.
     */
    val SAFE_TOOLS: Set<String> = setOf(
        // Clocks
        "com.android.deskclock", "com.google.android.deskclock", "com.sec.android.app.clockpackage",
        "com.coloros.alarmclock", "com.oneplus.deskclock", "com.huawei.deskclock", "com.hihonor.deskclock", "com.android.BBKClock",
        // Calculators
        "com.android.calculator2", "com.google.android.calculator", "com.miui.calculator", "com.sec.android.app.popupcalculator",
        "com.coloros.calculator", "com.oneplus.calculator", "com.huawei.calculator", "com.hihonor.calculator", "com.vivo.calculator",
        // Calendars
        "com.android.calendar", "com.google.android.calendar", "com.samsung.android.calendar", "com.xiaomi.calendar",
        "com.coloros.calendar", "com.huawei.calendar", "com.hihonor.calendar",
        // Authenticators
        "com.google.android.apps.authenticator2", "com.azure.authenticator", "com.authy.authy", "com.twofasapp",
        "com.beemdevelopment.aegis",
        // The makers' system tools
        "com.miui.securitycenter", "com.miui.cleaner", "com.samsung.android.lool", "com.coloros.phonemanager",
        "com.huawei.systemmanager", "com.hihonor.systemmanager", "com.iqoo.secure", "com.google.android.apps.wellbeing"
    )

    /** @param fullSpeed [fullSpeed] for the app in front; other apps wait twice as long, unless something was seen. */
    fun nextDelayMs(lastLookCounted: Boolean, quietLooks: Int, fullSpeed: Boolean = true): Long {
        if (lastLookCounted) return CONFIRM_MS
        val base = if (quietLooks >= QUIET_AFTER) QUIET_MS else NORMAL_MS
        return if (fullSpeed) base else base * 2
    }
}
