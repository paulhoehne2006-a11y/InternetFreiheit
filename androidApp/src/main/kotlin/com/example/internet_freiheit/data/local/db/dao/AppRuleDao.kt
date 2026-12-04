package com.example.internet_freiheit.data.local.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.example.internet_freiheit.data.local.db.entity.AppRuleEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AppRuleDao {
    @Query("SELECT * FROM app_rules ORDER BY package_name")
    fun observeAll(): Flow<List<AppRuleEntity>>

    @Query("SELECT * FROM app_rules ORDER BY package_name")
    suspend fun getAll(): List<AppRuleEntity>

    @Query("SELECT * FROM app_rules WHERE package_name = :packageName")
    fun observe(packageName: String): Flow<AppRuleEntity?>

    @Query("SELECT * FROM app_rules WHERE package_name = :packageName")
    suspend fun get(packageName: String): AppRuleEntity?

    @Upsert
    suspend fun upsert(rule: AppRuleEntity)

    @Upsert
    suspend fun upsertAll(rules: List<AppRuleEntity>)

    @Query("DELETE FROM app_rules WHERE package_name = :packageName")
    suspend fun delete(packageName: String)
}
