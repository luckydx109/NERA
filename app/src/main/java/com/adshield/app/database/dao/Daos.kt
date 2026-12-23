package com.adshield.app.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.adshield.app.database.entities.CustomRuleEntity
import com.adshield.app.database.entities.DailyStatsEntity
import com.adshield.app.database.entities.FilterListEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface FilterListDao {
    @Query("SELECT * FROM filter_lists ORDER BY isDefault DESC, name ASC")
    fun observeAll(): Flow<List<FilterListEntity>>

    @Query("SELECT * FROM filter_lists ORDER BY isDefault DESC, name ASC")
    suspend fun getAll(): List<FilterListEntity>

    @Query("SELECT * FROM filter_lists WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): FilterListEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: FilterListEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(entities: List<FilterListEntity>)

    @Update
    suspend fun update(entity: FilterListEntity)

    @Query("UPDATE filter_lists SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean)

    @Query("DELETE FROM filter_lists WHERE id = :id AND isDefault = 0")
    suspend fun deleteCustom(id: String)

    @Query("DELETE FROM filter_lists WHERE isDefault = 1")
    suspend fun deleteDefaults()
}

@Dao
interface CustomRuleDao {
    @Query("SELECT * FROM custom_rules ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<CustomRuleEntity>>

    @Query("SELECT * FROM custom_rules WHERE enabled = 1 ORDER BY createdAtMs DESC")
    suspend fun getEnabled(): List<CustomRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(rule: CustomRuleEntity): Long

    @Query("UPDATE custom_rules SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean)

    @Delete
    suspend fun delete(rule: CustomRuleEntity)
}

@Dao
interface DailyStatsDao {
    @Query("SELECT * FROM daily_stats WHERE dateKey >= :sinceDate ORDER BY dateKey ASC")
    fun observeSince(sinceDate: String): Flow<List<DailyStatsEntity>>

    @Query("SELECT * FROM daily_stats ORDER BY dateKey DESC")
    fun observeAll(): Flow<List<DailyStatsEntity>>

    @Query("SELECT * FROM daily_stats WHERE dateKey = :dateKey LIMIT 1")
    suspend fun getByDate(dateKey: String): DailyStatsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DailyStatsEntity)

    @Query("DELETE FROM daily_stats")
    suspend fun clearAll()
}
