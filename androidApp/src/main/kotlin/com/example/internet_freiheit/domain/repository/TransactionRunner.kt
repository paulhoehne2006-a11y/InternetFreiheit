package com.example.internet_freiheit.domain.repository

/** Runs several repository writes as one database transaction: all of them happen or none. */
interface TransactionRunner {
    suspend fun <T> run(block: suspend () -> T): T
}
