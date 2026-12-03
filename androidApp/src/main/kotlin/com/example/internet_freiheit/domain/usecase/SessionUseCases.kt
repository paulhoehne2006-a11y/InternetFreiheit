package com.example.internet_freiheit.domain.usecase

import com.example.internet_freiheit.domain.repository.ParentSessionRepository
import javax.inject.Inject

/**
 * The parent is about to open a system screen from inside the app: keep the parent session open and
 * let the settings guard ignore protected screens for a short time.
 */
class AllowSystemScreenVisitUseCase @Inject constructor(
    private val session: ParentSessionRepository,
) {
    operator fun invoke() {
        session.allowLeavingApp(GRACE_MILLIS)
        session.grantSettingsAccess(GRACE_MILLIS)
    }

    private companion object {
        const val GRACE_MILLIS = 5 * 60_000L
    }
}
