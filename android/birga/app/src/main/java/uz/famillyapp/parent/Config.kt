package uz.famillyapp.parent

object Config {
    const val HOST = "https://famillyapp.185-196-215-179.sslip.io"
    const val API = "$HOST/api/v1/"

    /** The pairing QR code is this address with the 6-digit code after it; the child's phone opens it. */
    const val PAIR_LINK = "$HOST/p/"
    const val APP_VERSION = uz.famillyapp.APP_VERSION
    const val PAIR_POLL_MS = 3_000L
    const val HOME_REFRESH_MS = 30_000L
}
