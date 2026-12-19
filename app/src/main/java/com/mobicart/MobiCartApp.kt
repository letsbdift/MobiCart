package com.mobicart

import android.app.Application
import com.google.firebase.messaging.FirebaseMessaging
import com.mobicart.util.NotificationHelper
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class MobiCartApp : Application() {
    companion object {
        lateinit var instance: MobiCartApp
            private set
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        NotificationHelper.ensureChannel(this)
        if (!BuildConfig.IS_DEMO) {
            runCatching {
                FirebaseMessaging.getInstance().subscribeToTopic("mobicart_all_users")
            }
        }
    }
}
