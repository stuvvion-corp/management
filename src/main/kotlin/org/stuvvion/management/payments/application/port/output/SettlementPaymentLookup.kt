package org.stuvvion.management.payments.application.port.output

import java.time.Instant
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.domain.model.PaymentSnapshot

interface SettlementPaymentLookup {
    suspend fun findSucceededByReference(provider: PaymentProvider, references: Collection<String>): List<PaymentSnapshot>
    suspend fun listSucceededSettledBetween(provider: PaymentProvider, from: Instant, to: Instant): List<PaymentSnapshot>
}
