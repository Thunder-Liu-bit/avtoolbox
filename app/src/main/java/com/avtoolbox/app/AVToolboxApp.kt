package com.avtoolbox.app

import android.app.Application
import com.avtoolbox.app.data.AppDatabase
import com.avtoolbox.app.data.SettingsRepository

class AVToolboxApp : Application() {

    val database: AppDatabase by lazy { AppDatabase.get(this) }
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(this) }

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    companion object {
        lateinit var instance: AVToolboxApp
            private set
    }
}
