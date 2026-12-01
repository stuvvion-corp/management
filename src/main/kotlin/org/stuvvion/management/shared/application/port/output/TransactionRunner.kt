package org.stuvvion.management.shared.application.port.output

interface TransactionRunner {
    suspend fun <T> inTransaction(block: suspend () -> T): T
}