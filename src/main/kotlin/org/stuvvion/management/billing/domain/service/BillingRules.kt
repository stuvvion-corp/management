package org.stuvvion.management.billing.domain.service

import java.math.BigDecimal
import java.math.RoundingMode
import org.stuvvion.management.billing.domain.model.InvoiceLine
import org.stuvvion.management.billing.domain.model.InvoiceStatus
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.InvalidInputException

object BillingRules {
    private val TRANSITIONS = mapOf(
        InvoiceStatus.DRAFT to setOf(InvoiceStatus.ISSUED, InvoiceStatus.VOID),
        InvoiceStatus.ISSUED to setOf(InvoiceStatus.PAID, InvoiceStatus.VOID),
        InvoiceStatus.PAID to setOf(InvoiceStatus.VOID), // solo por reembolso total (InvoiceRefundSettlement); la API manual no anula facturas pagadas
        InvoiceStatus.VOID to emptySet(),
    )
    private val METRIC = Regex("^[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)+$")
    private val CURRENCY = Regex("^[A-Z]{3}$")

    fun requireTransition(from: InvoiceStatus, to: InvoiceStatus) {
        if (to !in TRANSITIONS.getValue(from)) throw ConflictException("illegal invoice transition $from -> $to")
    }

    fun requireRate(metric: String, currency: String, priceMinor: Long, perUnits: Long) {
        if (!METRIC.matches(metric) || metric.length > 100) throw InvalidInputException("invalid metric")
        if (!CURRENCY.matches(currency)) throw InvalidInputException("invalid currency")
        if (priceMinor < 0) throw InvalidInputException("price must be >= 0")
        if (perUnits < 1) throw InvalidInputException("perUnits must be >= 1")
    }

    fun overageAmountMinor(overage: BigDecimal, priceMinor: Long, perUnits: Long): Long =
        overage.multiply(BigDecimal(priceMinor)).divide(BigDecimal(perUnits), 0, RoundingMode.HALF_UP).longValueExact()

    fun total(lines: List<InvoiceLine>): Long = lines.fold(0L) { acc, l -> Math.addExact(acc, l.amountMinor) }
}
