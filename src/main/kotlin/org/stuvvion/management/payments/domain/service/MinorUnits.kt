package org.stuvvion.management.payments.domain.service

import java.math.BigDecimal
import java.math.RoundingMode

/** Conversión entre unidades menores (bigint) y el importe decimal que exigen los proveedores. */
object MinorUnits {
    private val ZERO_DECIMAL = setOf("BIF", "CLP", "DJF", "GNF", "JPY", "KMF", "KRW", "MGA", "PYG", "RWF", "UGX", "VND", "VUV", "XAF", "XOF", "XPF")
    private val THREE_DECIMAL = setOf("BHD", "IQD", "JOD", "KWD", "LYD", "OMR", "TND")

    fun scale(currency: String): Int = when (currency.uppercase()) {
        in ZERO_DECIMAL -> 0
        in THREE_DECIMAL -> 3
        else -> 2
    }

    fun toDecimal(minor: Long, currency: String): String =
        BigDecimal(minor).movePointLeft(scale(currency)).setScale(scale(currency), RoundingMode.UNNECESSARY).toPlainString()

    /** Devuelve null si el texto no es un importe válido o tiene más decimales de los que admite la moneda. */
    fun toMinor(decimal: String, currency: String): Long? = try {
        BigDecimal(decimal.trim()).setScale(scale(currency), RoundingMode.UNNECESSARY).movePointRight(scale(currency)).longValueExact()
    } catch (_: ArithmeticException) { null } catch (_: NumberFormatException) { null }
}
