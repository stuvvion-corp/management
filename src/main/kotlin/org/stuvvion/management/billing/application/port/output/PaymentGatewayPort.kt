package org.stuvvion.management.billing.application.port.output

import java.util.UUID
import org.stuvvion.management.billing.application.result.ChargeResult

interface PaymentGatewayPort {
    suspend fun charge(idempotencyKey: String, organizationId: UUID, amountMinor: Long, currency: String): ChargeResult
}
