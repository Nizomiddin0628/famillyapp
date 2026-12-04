// Stand-in for com.google.firebase:firebase-messaging (see README.md). Not part of the app.
package com.google.firebase.messaging

import android.app.Service
import android.content.Intent
import android.os.IBinder
import com.google.android.gms.tasks.Task

abstract class FirebaseMessagingService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
    open fun onMessageReceived(message: RemoteMessage) {}
    open fun onNewToken(token: String) {}
}

class RemoteMessage private constructor() {
    val data: Map<String, String> = emptyMap()
    val notification: Notification? = null

    class Notification private constructor() {
        val title: String? = null
        val body: String? = null
        val channelId: String? = null
    }
}

abstract class FirebaseMessaging {
    abstract val token: Task<String>

    companion object {
        @JvmStatic
        fun getInstance(): FirebaseMessaging = throw UnsupportedOperationException("stand-in")
    }
}
