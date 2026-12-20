package uz.famillyapp.parent

object Config {
    const val HOST = "https://famillyapp.185-196-215-179.sslip.io"
    const val API = "$HOST/api/v1/"

    /** The pairing QR code is this address with the 6-digit code after it; the child's phone opens it. */
    const val PAIR_LINK = "$HOST/p/"

    /** A teacher's group QR code: this address with the group's 6-letter code; a parent's phone opens it (kinder/LinkActivity). */
    const val GROUP_LINK = "$HOST/k/"
    const val APP_VERSION = uz.famillyapp.APP_VERSION

    /** The server's API level (its X-Birga-Api header) this app needs; see config/middleware.py. */
    const val NEEDS_API = 3
    const val PAIR_POLL_MS = 3_000L
    const val HOME_REFRESH_MS = 30_000L
}
