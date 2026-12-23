package com.adshield.app

import android.app.Application
import com.adshield.app.di.AppContainer
import com.adshield.app.notifications.AdShieldNotifications
import com.adshield.app.workers.FilterUpdateWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class AdShieldApp : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        AdShieldNotifications.createChannels(this)
        container = AppContainer(this)

        appScope.launch {
            container.filterRepository.ensureLoaded()
            val settings = container.settingsRepository.settings.first()
            FilterUpdateWorker.schedule(this@AdShieldApp, settings.autoUpdateFilters)
        }
    }
}
