package org.stuvvion.management.payments.adapter.output.persistence

import io.r2dbc.spi.Readable
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.flow.toList
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.flow
import org.stuvvion.management.payments.application.port.output.SettlementPaymentLookup
import org.stuvvion.management.payments.domain.model.PaymentProvider
import org.stuvvion.management.payments.domain.model.PaymentSnapshot

class R2dbcSettlementPaymentLookup(private val db: DatabaseClient) : SettlementPaymentLookup {

    override suspend fun findSucceededByReference(provider: PaymentProvider, references: Collection<String>): List<PaymentSnapshot> {
        if (references.isEmpty()) return emptyList()
        return db.sql("SELECT id, provider_reference, amount_minor, currency FROM payments.payment WHERE provider = :p AND status = 'SUCCEEDED' AND provider_reference = ANY(:refs)")
            .bind("p", provider.name)
            .bind("refs", references.toTypedArray())
            .map { r, _ -> r.toSnapshot() }.flow().toList()
    }

    override suspend fun listSucceededSettledBetween(provider: PaymentProvider, from: Instant, to: Instant): List<PaymentSnapshot> =
        db.sql("SELECT id, provider_reference, amount_minor, currency FROM payments.payment WHERE provider = :p AND status = 'SUCCEEDED' AND settled_at >= :f AND settled_at < :t")
            .bind("p", provider.name)
            .bind("f", from.atOffset(ZoneOffset.UTC))
            .bind("t", to.atOffset(ZoneOffset.UTC))
            .map { r, _ -> r.toSnapshot() }.flow().toList()

    private fun Readable.toSnapshot() = PaymentSnapshot(
        get("id", UUID::class.java)!!,
        get("provider_reference", String::class.java),
        get("amount_minor", Long::class.javaObjectType)!!,
        get("currency", String::class.java)!!,
    )
}
