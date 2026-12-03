package com.example.internet_freiheit.domain.repository

/** Lets the UI ask the enforcement services to apply changed rules immediately. */
interface EnforcementController {
    fun refresh()
}
