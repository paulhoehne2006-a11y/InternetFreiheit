package com.example.internet_freiheit.data.repository

import com.example.internet_freiheit.data.local.db.dao.AppRuleDao
import com.example.internet_freiheit.data.local.db.toDomain
import com.example.internet_freiheit.data.local.db.toEntity
import com.example.internet_freiheit.domain.model.AppRule
import com.example.internet_freiheit.domain.repository.AppRuleRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppRuleRepositoryImpl @Inject constructor(
    private val dao: AppRuleDao,
) : AppRuleRepository {
    override fun observeRules(): Flow<List<AppRule>> =
        dao.observeAll().map { entities -> entities.map { it.toDomain() } }.distinctUntilChanged()

    override suspend fun getRules(): List<AppRule> = dao.getAll().map { it.toDomain() }

    override fun observeRule(packageName: String): Flow<AppRule?> =
        dao.observe(packageName).map { it?.toDomain() }.distinctUntilChanged()

    override suspend fun getRule(packageName: String): AppRule? = dao.get(packageName)?.toDomain()

    override suspend fun upsertRule(rule: AppRule) = dao.upsert(rule.toEntity())

    override suspend fun upsertRules(rules: List<AppRule>) = dao.upsertAll(rules.map { it.toEntity() })

    override suspend fun deleteRule(packageName: String) = dao.delete(packageName)
}
