package com.adshield.app.di

import android.content.Context
import com.adshield.app.database.AdShieldDatabase
import com.adshield.app.filtering.dns.DnsCache
import com.adshield.app.filtering.matcher.FilterMatcher
import com.adshield.app.filters.updater.FilterRepository
import com.adshield.app.settings.SettingsRepository
import com.adshield.app.statistics.StatsRepository

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: AdShieldDatabase = AdShieldDatabase.getInstance(appContext)
    val filterMatcher: FilterMatcher = FilterMatcher()
    val dnsCache: DnsCache = DnsCache(maxEntries = 4096)
    val settingsRepository: SettingsRepository = SettingsRepository(appContext)
    val statsRepository: StatsRepository = StatsRepository(database.dailyStatsDao())
    val filterRepository: FilterRepository = FilterRepository(
        context = appContext,
        filterListDao = database.filterListDao(),
        customRuleDao = database.customRuleDao(),
        matcher = filterMatcher
    )
}
