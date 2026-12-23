package com.adshield.app.database.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "filter_lists")
data class FilterListEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val sourceUrl: String,
    val category: String,          // AD, TRACKER, MALWARE
    val license: String,
    val enabled: Boolean,
    val isDefault: Boolean,
    val ruleCount: Int = 0,
    val unsupportedCount: Int = 0,
    val lastUpdatedMs: Long = 0L,
    val lastError: String? = null,
    val fileName: String
)

@Entity(tableName = "custom_rules")
data class CustomRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val pattern: String,
    val isAllow: Boolean,
    val enabled: Boolean = true,
    val note: String = "",
    val createdAtMs: Long = System.currentTimeMillis()
)

/**
 * Strictly aggregate-only daily counters.
 * Privacy invariant: no individual domains, URLs, or browsing history are stored.
 */
@Entity(tableName = "daily_stats")
data class DailyStatsEntity(
    @PrimaryKey val dateKey: String, // YYYY-MM-DD (local date)
    val adsBlocked: Long = 0L,
    val trackersBlocked: Long = 0L,
    val malwareBlocked: Long = 0L,
    val customBlocked: Long = 0L,
    val allowedRequests: Long = 0L,
    val cacheHits: Long = 0L,
    val upstreamErrors: Long = 0L
)
