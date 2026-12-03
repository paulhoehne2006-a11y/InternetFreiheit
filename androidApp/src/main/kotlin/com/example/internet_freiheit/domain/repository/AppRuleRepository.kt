package com.example.internet_freiheit.domain.repository

import com.example.internet_freiheit.domain.model.AppRule
import kotlinx.coroutines.flow.Flow

interface AppRuleRepository {
    fun observeRules(): Flow<List<AppRule>>

    fun observeRule(packageName: String): Flow<AppRule?>

    suspend fun getRule(packageName: String): AppRule?

    suspend fun upsertRule(rule: AppRule)

    suspend fun upsertRules(rules: List<AppRule>)

    suspend fun deleteRule(packageName: String)
}
