package com.sharkaawy.carlauncher.phone

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/** Firebase push: a new token goes to the server; a "chat" message refreshes the chat or shows a notification (see [ChatHub.onPush]). */
class PushService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        ChatHub.sendPushToken(token)
        NoticeHub.hello(token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        when (message.data["type"]) {
            "chat" -> ChatHub.onPush(applicationContext, message.data)
            "notice" -> NoticeHub.show(applicationContext, message.data["title"].orEmpty(), message.data["body"].orEmpty())
            // The owner closed or opened this app.
            "lock" -> if (!BuildConfig.OWNER_TOOLS) Hub.applyLock(message.data["lock"]?.toIntOrNull() ?: 0)
        }
    }
}
