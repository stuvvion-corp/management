package org.stuvvion.management.billing.application.port.input

import java.util.UUID
import org.stuvvion.management.billing.domain.model.Invoice
import org.stuvvion.management.shared.domain.model.Actor

interface ManageInvoices {
    suspend fun issue(id: UUID, expectedVersion: Long, actor: Actor, correlationId: String?): Invoice

    suspend fun pay(id: UUID, expectedVersion: Long, actor: Actor, correlationId: String?): Invoice

    suspend fun void(id: UUID, expectedVersion: Long, reason: String, actor: Actor, correlationId: String?): Invoice
}