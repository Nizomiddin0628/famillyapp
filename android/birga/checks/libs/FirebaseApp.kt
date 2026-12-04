// Stand-in for com.google.firebase:firebase-common (see README.md). Not part of the app.
package com.google.firebase

import android.content.Context

class FirebaseApp private constructor() {
    companion object {
        @JvmStatic
        fun getApps(context: Context): List<FirebaseApp> = if (context.packageName.isEmpty()) listOf(FirebaseApp()) else emptyList()
    }
}
