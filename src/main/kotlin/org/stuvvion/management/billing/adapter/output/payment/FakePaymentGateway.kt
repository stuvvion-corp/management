package org.stuvvion.management.billing.adapter.output.payment

import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import org.stuvvion.management.billing.application.port.output.PaymentGatewayPort
import org.stuvvion.management.billing.application.result.ChargeResult

class FakePaymentGateway : PaymentGatewayPort {
    private val charges = ConcurrentHashMap<String, ChargeResult>()
    override suspend fun charge(idempotencyKey: String, organizationId: UUID, amountMinor: Long, currency: String): ChargeResult =
        charges.computeIfAbsent(idempotencyKey) { ChargeResult(true, "fake-$it") }
}