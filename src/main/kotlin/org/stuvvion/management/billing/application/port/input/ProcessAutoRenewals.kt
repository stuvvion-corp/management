package org.stuvvion.management.billing.application.port.input

interface ProcessAutoRenewals {
    /** Cobra las renovaciones vencidas. Devuelve cuántas procesó. */
    suspend fun chargeDue(): Int

    /** Avisa de los cobros próximos. Devuelve cuántos avisos envió. */
    suspend fun sendNotices(): Int
}
