package com.sharkaawy.carlauncher.phone

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/** Firebase push: a new token goes to the server; a "chat" message refreshes the chat or shows a notification (see [ChatHub.onPush]). */
class PushService : FirebaseMessagingService() {
    override fun onNewToken(token: String) = ChatHub.sendPushToken(token)

    override fun onMessageReceived(message: RemoteMessage) {
        if (message.data["type"] == "chat") ChatHub.onPush(applicationContext, message.data)
    }
}
