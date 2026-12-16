package com.mobicart

import android.app.Application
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
    }
}
