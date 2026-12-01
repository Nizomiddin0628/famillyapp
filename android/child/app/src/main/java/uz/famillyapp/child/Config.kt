package uz.famillyapp.child

/** Everything that is a number or an address, in one place. */
object Config {
    const val API = "https://famillyapp.185-196-215-179.sslip.io/api/v1/"
    const val APP_VERSION = "0.1"

    // How often the service looks at which app is on screen. Fast on the home screen and right
    // after an app comes up (that is when a blocked app is about to appear), slower inside an app.
    const val POLL_FAST_MS = 100L
    const val POLL_NORMAL_MS = 400L
    const val FAST_WINDOW_MS = 5_000L

    // The block window stays this long after the phone is back on the home screen, so the child can read why.
    const val BLOCK_LINGER_MS = 3_000L

    const val RULES_EVERY_MS = 2 * 60_000L
    const val HEARTBEAT_EVERY_MS = 10 * 60_000L
    const val APPS_EVERY_MS = 24 * 3_600_000L
    const val PERMISSION_CHECK_MS = 30_000L
    const val USAGE_SAVE_MS = 30_000L
    const val USAGE_REBUILD_MS = 5 * 60_000L
    const val ALIVE_MS = 60_000L
    const val WARN_LEFT_SECONDS = 5 * 60
    const val APPROVAL_POLL_MS = 3_000L

    /**
     * Never blocked and never counted, whatever the rules say: without them the phone could not
     * be used for a call, set up, or brought back under control. The home screens and the default
     * phone app are added at run time (see GuardService).
     */
    val ALWAYS_OPEN = setOf(
        "android",
        "com.android.systemui",
        "com.android.settings",
        "com.android.phone",
        "com.android.dialer",
        "com.google.android.dialer",
        "com.samsung.android.dialer",
        "com.android.incallui",
        "com.samsung.android.incallui",
        "com.android.emergency",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.google.android.gms",
        "com.miui.securitycenter",
    )
}
