// Stand-in for com.google.android.gms:play-services-base (see README.md). Not part of the app.
package com.google.android.gms.common

import android.content.Context

class ConnectionResult private constructor() {
    companion object {
        const val SUCCESS = 0
    }
}

open class GoogleApiAvailability {
    open fun isGooglePlayServicesAvailable(context: Context): Int = ConnectionResult.SUCCESS

    companion object {
        @JvmStatic
        fun getInstance(): GoogleApiAvailability = GoogleApiAvailability()
    }
}
