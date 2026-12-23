package com.adshield.app.statistics

import com.adshield.app.database.dao.DailyStatsDao
import com.adshield.app.database.entities.DailyStatsEntity
import com.adshield.app.filtering.engine.DnsStatsSink
import com.adshield.app.filtering.rules.RuleCategory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicLong

data class LiveAggregateStats(
    val adsBlocked: Long = 0L,
    val trackersBlocked: Long = 0L,
    val malwareBlocked: Long = 0L,
    val customBlocked: Long = 0L,
    val allowedRequests: Long = 0L,
    val cacheHits: Long = 0L,
    val upstreamErrors: Long = 0L
) {
    val totalBlocked: Long
        get() = adsBlocked + trackersBlocked + malwareBlocked + customBlocked
    val totalRequests: Long
        get() = totalBlocked + allowedRequests
    val blockedPercentage: Float
        get() = if (totalRequests == 0L) 0f else (totalBlocked.toFloat() / totalRequests.toFloat()) * 100f
}

/**
 * Aggregate-only statistics tracker.
 * Flushes deltas to Room periodically so packet-processing threads never hit SQLite directly.
 * Privacy guarantee: never records queried domains or browsing history.
 */
class StatsRepository(private val dao: DailyStatsDao) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dateFmt = DateTimeFormatter.ISO_LOCAL_DATE

    private val adsTotal = AtomicLong(0)
    private val trackersTotal = AtomicLong(0)
    private val malwareTotal = AtomicLong(0)
    private val customTotal = AtomicLong(0)
    private val allowedTotal = AtomicLong(0)
    private val cacheTotal = AtomicLong(0)
    private val errorTotal = AtomicLong(0)

    private val adsDelta = AtomicLong(0)
    private val trackersDelta = AtomicLong(0)
    private val malwareDelta = AtomicLong(0)
    private val customDelta = AtomicLong(0)
    private val allowedDelta = AtomicLong(0)
    private val cacheDelta = AtomicLong(0)
    private val errorDelta = AtomicLong(0)

    @Volatile
    private var dayKey: String = todayKey()

    private val _liveStats = MutableStateFlow(LiveAggregateStats())
    val liveStats: StateFlow<LiveAggregateStats> = _liveStats.asStateFlow()

    val dnsStatsSink: DnsStatsSink = object : DnsStatsSink {
        override fun onBlocked(category: RuleCategory) {
            when (category) {
                RuleCategory.AD -> {
                    adsTotal.incrementAndGet()
                    adsDelta.incrementAndGet()
                }
                RuleCategory.TRACKER -> {
                    trackersTotal.incrementAndGet()
                    trackersDelta.incrementAndGet()
                }
                RuleCategory.MALWARE -> {
                    malwareTotal.incrementAndGet()
                    malwareDelta.incrementAndGet()
                }
                RuleCategory.CUSTOM -> {
                    customTotal.incrementAndGet()
                    customDelta.incrementAndGet()
                }
            }
            publishLive()
        }

        override fun onAllowed(fromCache: Boolean) {
            allowedTotal.incrementAndGet()
            allowedDelta.incrementAndGet()
            if (fromCache) {
                cacheTotal.incrementAndGet()
                cacheDelta.incrementAndGet()
            }
            publishLive()
        }

        override fun onUpstreamError() {
            errorTotal.incrementAndGet()
            errorDelta.incrementAndGet()
            publishLive()
        }
    }

    init {
        scope.launch {
            hydrateFromToday()
            while (isActive) {
                delay(2_000L)
                if (todayKey() != dayKey) rollOverDay()
                flushDeltas()
            }
        }
    }

    fun observeLastDays(days: Int): Flow<List<DailyStatsEntity>> {
        val since = LocalDate.now().minusDays((days - 1).coerceAtLeast(0).toLong()).format(dateFmt)
        return dao.observeSince(since)
    }

    fun observeAllTimeTotals(): Flow<LiveAggregateStats> = dao.observeAll().map { rows ->
        LiveAggregateStats(
            adsBlocked = rows.sumOf { it.adsBlocked },
            trackersBlocked = rows.sumOf { it.trackersBlocked },
            malwareBlocked = rows.sumOf { it.malwareBlocked },
            customBlocked = rows.sumOf { it.customBlocked },
            allowedRequests = rows.sumOf { it.allowedRequests },
            cacheHits = rows.sumOf { it.cacheHits },
            upstreamErrors = rows.sumOf { it.upstreamErrors }
        )
    }

    suspend fun resetAllStats() {
        adsTotal.set(0); adsDelta.set(0)
        trackersTotal.set(0); trackersDelta.set(0)
        malwareTotal.set(0); malwareDelta.set(0)
        customTotal.set(0); customDelta.set(0)
        allowedTotal.set(0); allowedDelta.set(0)
        cacheTotal.set(0); cacheDelta.set(0)
        errorTotal.set(0); errorDelta.set(0)
        dao.clearAll()
        publishLive()
    }

    /** Midnight rollover: save yesterday's counters, then start today's live counters from zero. */
    private suspend fun rollOverDay() {
        flushDeltas()
        adsTotal.set(0)
        trackersTotal.set(0)
        malwareTotal.set(0)
        customTotal.set(0)
        allowedTotal.set(0)
        cacheTotal.set(0)
        errorTotal.set(0)
        dayKey = todayKey()
        publishLive()
    }

    private suspend fun hydrateFromToday() {
        val today = dao.getByDate(dayKey) ?: return
        adsTotal.addAndGet(today.adsBlocked)
        trackersTotal.addAndGet(today.trackersBlocked)
        malwareTotal.addAndGet(today.malwareBlocked)
        customTotal.addAndGet(today.customBlocked)
        allowedTotal.addAndGet(today.allowedRequests)
        cacheTotal.addAndGet(today.cacheHits)
        errorTotal.addAndGet(today.upstreamErrors)
        publishLive()
    }

    suspend fun flushDeltas() {
        val dAds = adsDelta.getAndSet(0)
        val dTrk = trackersDelta.getAndSet(0)
        val dMal = malwareDelta.getAndSet(0)
        val dCus = customDelta.getAndSet(0)
        val dAll = allowedDelta.getAndSet(0)
        val dCch = cacheDelta.getAndSet(0)
        val dErr = errorDelta.getAndSet(0)
        if ((dAds or dTrk or dMal or dCus or dAll or dCch or dErr) == 0L) return

        val key = dayKey
        val prev = dao.getByDate(key) ?: DailyStatsEntity(dateKey = key)
        dao.upsert(
            prev.copy(
                adsBlocked = prev.adsBlocked + dAds,
                trackersBlocked = prev.trackersBlocked + dTrk,
                malwareBlocked = prev.malwareBlocked + dMal,
                customBlocked = prev.customBlocked + dCus,
                allowedRequests = prev.allowedRequests + dAll,
                cacheHits = prev.cacheHits + dCch,
                upstreamErrors = prev.upstreamErrors + dErr
            )
        )
    }

    private fun publishLive() {
        _liveStats.value = LiveAggregateStats(
            adsBlocked = adsTotal.get(),
            trackersBlocked = trackersTotal.get(),
            malwareBlocked = malwareTotal.get(),
            customBlocked = customTotal.get(),
            allowedRequests = allowedTotal.get(),
            cacheHits = cacheTotal.get(),
            upstreamErrors = errorTotal.get()
        )
    }

    private fun todayKey(): String = LocalDate.now().format(dateFmt)
}
