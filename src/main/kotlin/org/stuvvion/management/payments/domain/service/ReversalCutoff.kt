package org.stuvvion.management.payments.domain.service

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/**
 * Cierre de lote diario de los adquirentes de Nuvei Ecuador (Medianet 17:00, DataFast 17:50). Un cobro solo se reversa por API antes del primer cierre
 * posterior al pago; después lo devuelve el banco a mano. Nuvei no informa qué adquirente procesó el cobro, así que vale el cierre más próximo.
 */
class ReversalCutoff(private val cutoffs: List<LocalTime>, private val zone: ZoneId = ZoneId.of("America/Guayaquil")) {
    init { require(cutoffs.isNotEmpty()) { "at least one reversal cutoff is required" } }

    fun deadline(settledAt: Instant): Instant {
        val paid = settledAt.atZone(zone)
        val sorted = cutoffs.sorted()
        val next = sorted.firstOrNull { paid.toLocalTime().isBefore(it) }
        val day = if (next != null) paid.toLocalDate() else paid.toLocalDate().plusDays(1)
        return day.atTime(next ?: sorted.first()).atZone(zone).toInstant()
    }

    companion object {
        fun parse(raw: String) = ReversalCutoff(raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.map(LocalTime::parse))
    }
}
