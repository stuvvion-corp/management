package org.stuvvion.management.support

import org.stuvvion.management.shared.application.port.output.TransactionRunner

internal object PassThroughTx : TransactionRunner {
    override suspend fun <T> inTransaction(block: suspend () -> T): T = block()
}
