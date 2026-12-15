package com.fifokit.app

import android.app.Application
import android.content.res.Configuration
import com.fifokit.app.widgets.RosterWidgetUpdater
import com.fifokit.app.data.billing.BillingRepository
import com.fifokit.app.widgets.RosterWidgetObserver
import com.fifokit.app.growth.InstallAttributionTracker
import com.fifokit.app.notifications.RosterNotificationManager

class FifokitApplication : Application() {

    lateinit var billingRepository: BillingRepository
        private set

    private lateinit var rosterWidgetObserver:
            RosterWidgetObserver

    private var nightMode = Configuration.UI_MODE_NIGHT_UNDEFINED

    override fun onCreate() {
        super.onCreate()
        nightMode = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK

        billingRepository = BillingRepository(this)

        RosterNotificationManager.createChannel(this)
        RosterNotificationManager.createSharedTimeChannel(this)

        rosterWidgetObserver =
            RosterWidgetObserver(this)
                .also { it.start() }

        billingRepository.startConnection()

        InstallAttributionTracker(
            this
        ).captureOnce()

        AppCheckInstaller.install()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val newNightMode = newConfig.uiMode and Configuration.UI_MODE_NIGHT_MASK
        if (newNightMode != nightMode) {
            nightMode = newNightMode
            RosterWidgetUpdater.updateAll(this)
        }
    }
}
