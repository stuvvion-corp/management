package org.stuvvion.management.billing.domain.model

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Base e IVA de un importe que ya incluye el IVA. Con dos decimales no todo total es base + IVA (p. ej. 80,00 al 15 %):
 * en ese caso [totalMinor] es el mayor posible sin superar lo cobrado, un centavo menos.
 */
data class TaxBreakdown(val netMinor: Long, val taxMinor: Long) {
    val totalMinor: Long get() = netMinor + taxMinor

    companion object {
        fun ofGross(grossMinor: Long, vatPercent: BigDecimal): TaxBreakdown {
            require(grossMinor > 0 && vatPercent.signum() >= 0) { "invalid amount or tax rate" }
            val rate = vatPercent.movePointLeft(2)
            var net = BigDecimal(grossMinor).divide(BigDecimal.ONE + rate, 0, RoundingMode.CEILING).toLong()
            while (true) {
                val tax = BigDecimal(net).multiply(rate).setScale(0, RoundingMode.HALF_UP).toLong()
                if (net + tax <= grossMinor) return TaxBreakdown(net, tax)
                net--
            }
        }
    }
}
