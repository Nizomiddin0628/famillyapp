package uz.famillyapp.lib

import uz.famillyapp.PushInbox

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * The only file that calls Firebase Cloud Messaging. Firebase starts by itself when the app was
 * built with app/google-services.json (see app/build.gradle.kts); without it [ready] is false and
 * the app works as before, without push. What a message means is decided in PushInbox.
 * Checked without the library against checks/libs (the same names, nothing inside).
 */
object Push {
    fun ready(context: Context): Boolean = FirebaseApp.getApps(context).isNotEmpty()

    /** Asks Firebase for this phone's token; PushInbox sends it on (to the parent's sign-in or with the child's heartbeat). */
    fun refresh(context: Context) {
        if (!ready(context)) return
        val app = context.applicationContext
        try {
            FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                if (!task.isSuccessful) return@addOnCompleteListener
                val token = task.result ?: return@addOnCompleteListener
                PushInbox.token(app, token)
            }
        } catch (e: Exception) {
            // No Google Play services on this phone: no push here, everything else works.
        }
    }
}

/** Firebase calls this on its own background thread. */
class PushService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        PushInbox.token(this, token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val shown = message.notification
        PushInbox.message(this, message.data, shown?.title, shown?.body, shown?.channelId)
    }
}
