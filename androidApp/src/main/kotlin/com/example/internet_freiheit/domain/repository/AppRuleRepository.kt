package com.example.internet_freiheit.domain.repository

import com.example.internet_freiheit.domain.model.AppRule
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

interface AppRuleRepository {
    fun observeRules(): Flow<List<AppRule>>

    suspend fun getRules(): List<AppRule> = observeRules().first()

    fun observeRule(packageName: String): Flow<AppRule?>

    suspend fun getRule(packageName: String): AppRule?

    suspend fun upsertRule(rule: AppRule)

    suspend fun upsertRules(rules: List<AppRule>)

    suspend fun deleteRule(packageName: String)
}
