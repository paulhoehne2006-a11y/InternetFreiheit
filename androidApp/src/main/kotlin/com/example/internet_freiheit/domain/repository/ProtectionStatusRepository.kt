package com.example.internet_freiheit.domain.repository

import com.example.internet_freiheit.domain.model.ProtectionStatus

interface ProtectionStatusRepository {
    fun currentStatus(): ProtectionStatus
}
