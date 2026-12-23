package com.adshield.app

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.adshield.app.database.AdShieldDatabase
import com.adshield.app.database.entities.CustomRuleEntity
import com.adshield.app.database.entities.DailyStatsEntity
import com.adshield.app.filtering.matcher.FilterMatcher
import com.adshield.app.filtering.parser.FilterRuleParser
import com.adshield.app.filtering.rules.RuleCategory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AdShieldInstrumentationTest {
    private lateinit var db: AdShieldDatabase

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AdShieldDatabase::class.java
        ).build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun roomDatabaseStoresCustomRulesAndAggregateStats() = runBlocking {
        val id = db.customRuleDao().insert(
            CustomRuleEntity(pattern = "||ads.example.com^", isAllow = false, note = "test")
        )
        assertTrue(id > 0)
        val rules = db.customRuleDao().getEnabled()
        assertEquals(1, rules.size)

        db.dailyStatsDao().upsert(
            DailyStatsEntity(dateKey = "2026-12-21", adsBlocked = 42, trackersBlocked = 15, allowedRequests = 200)
        )
        val loaded = db.dailyStatsDao().observeSince("2026-12-01").first()
        assertEquals(1, loaded.size)
        assertEquals(42L, loaded[0].adsBlocked)
    }

    @Test
    fun bundledStarterRulesAssetLoadsAndBlocksKnownAdDomains() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val builder = FilterMatcher.Builder()
        context.assets.open("starter_rules.txt").bufferedReader(Charsets.UTF_8).use { reader ->
            FilterRuleParser.parseStream(reader, RuleCategory.AD) { rule ->
                builder.addRule(rule, isCustom = false)
            }
        }
        val matcher = FilterMatcher().apply { replaceSnapshot(builder.build()) }
        assertTrue(matcher.activeRuleCount() > 30)
        assertTrue(matcher.evaluate("pagead2.googlesyndication.com").blocked)
        assertTrue(matcher.evaluate("stats.g.doubleclick.net").blocked)
    }
}
