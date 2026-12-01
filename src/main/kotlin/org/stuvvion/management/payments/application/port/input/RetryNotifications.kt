package org.stuvvion.management.payments.application.port.input

interface RetryNotifications {
    /** Reintenta avisar a los contextos de los cobros ya finales cuyo aviso falló. Devuelve cuántos avisó. */
    suspend fun retry(): Int
}
