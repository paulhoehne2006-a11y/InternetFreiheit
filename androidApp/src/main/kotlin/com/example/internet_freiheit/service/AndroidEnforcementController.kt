package com.example.internet_freiheit.service

import android.content.Context
import com.example.internet_freiheit.domain.repository.EnforcementController
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AndroidEnforcementController @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : EnforcementController {
    override fun refresh() {
        GuardForegroundService.start(context)
        InternetBlockerVpnService.reconcile(context)
    }
}
