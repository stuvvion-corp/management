package org.stuvvion.management.shared.adapter.output.persistence

import org.springframework.transaction.reactive.TransactionalOperator
import org.springframework.transaction.reactive.executeAndAwait
import org.stuvvion.management.shared.application.port.output.TransactionRunner

class R2dbcTransactionRunner(
    private val operator: TransactionalOperator,
) : TransactionRunner {

    override suspend fun <T> inTransaction(block: suspend () -> T): T =
        operator.executeAndAwait { block() }
}