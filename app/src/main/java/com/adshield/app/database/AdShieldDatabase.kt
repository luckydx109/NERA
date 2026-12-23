package com.adshield.app.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.adshield.app.database.dao.CustomRuleDao
import com.adshield.app.database.dao.DailyStatsDao
import com.adshield.app.database.dao.FilterListDao
import com.adshield.app.database.entities.CustomRuleEntity
import com.adshield.app.database.entities.DailyStatsEntity
import com.adshield.app.database.entities.FilterListEntity

@Database(
    entities = [
        FilterListEntity::class,
        CustomRuleEntity::class,
        DailyStatsEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class AdShieldDatabase : RoomDatabase() {
    abstract fun filterListDao(): FilterListDao
    abstract fun customRuleDao(): CustomRuleDao
    abstract fun dailyStatsDao(): DailyStatsDao

    companion object {
        private const val DB_NAME = "adshield_local.db"

        /**
         * Placeholder migration registry so future schema updates never fall back
         * to destructive wipes of user rules or filter lists.
         */
        val ALL_MIGRATIONS: Array<Migration> = emptyArray()

        @Volatile
        private var INSTANCE: AdShieldDatabase? = null

        fun getInstance(context: Context): AdShieldDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AdShieldDatabase::class.java,
                    DB_NAME
                )
                    .addMigrations(*ALL_MIGRATIONS)
                    .addCallback(object : Callback() {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            super.onCreate(db)
                            // Default filter sources are seeded by FilterRepository on startup.
                        }
                    })
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
