package com.chargewatch.app

import android.app.Application
import com.chargewatch.app.data.AppContainer

class ChargeWatchApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.notifications.createChannels()
    }
}
