package com.mobicart.service

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.mobicart.BuildConfig
import com.mobicart.data.model.Collections
import com.mobicart.util.NotificationHelper

class MobiCartMessagingService : FirebaseMessagingService() {

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val title = message.notification?.title
            ?: message.data["title"]
            ?: "MobiCart Alert"
        val body = message.notification?.body
            ?: message.data["body"]
            ?: message.data["message"]
            ?: return
        val key = message.messageId ?: "fcm-${System.currentTimeMillis()}"
        NotificationHelper.showPushNotification(applicationContext, key, title, body)
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        if (BuildConfig.IS_DEMO || token.isBlank()) return
        val uid = runCatching { FirebaseAuth.getInstance().currentUser?.uid }.getOrNull() ?: return
        runCatching {
            FirebaseFirestore.getInstance()
                .collection(Collections.USERS)
                .document(uid)
                .set(mapOf("fcmToken" to token, "fcmUpdatedAt" to System.currentTimeMillis()), SetOptions.merge())
        }
    }
}
