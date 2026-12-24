package org.stuvvion.management.payments.adapter.output.nuvei

import java.math.BigDecimal
import java.math.RoundingMode
import kotlinx.serialization.json.JsonPrimitive
import org.stuvvion.management.payments.domain.model.Payment
import org.stuvvion.management.payments.domain.service.MinorUnits

/** Bloque `order` de la API de Paymentez. El importe se cobra con IVA incluido. */
internal object NuveiOrder {
    fun of(payment: Payment, vatPercent: BigDecimal): Map<String, JsonPrimitive> {
        val total = BigDecimal(MinorUnits.toDecimal(payment.amountMinor, payment.currency))
        val taxable = total.divide(BigDecimal.ONE + vatPercent.movePointLeft(2), 2, RoundingMode.HALF_UP)
        return mapOf(
            "amount" to JsonPrimitive(total.toDouble()), "description" to JsonPrimitive(payment.description.take(250).ifBlank { "STUVVION" }),
            "dev_reference" to JsonPrimitive(payment.id.toString()), "vat" to JsonPrimitive(total.subtract(taxable).toDouble()),
            "taxable_amount" to JsonPrimitive(taxable.toDouble()), "tax_percentage" to JsonPrimitive(vatPercent.toDouble()),
        )
    }
}
