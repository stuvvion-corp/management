package org.stuvvion.management.billing.application.port.output

import org.stuvvion.management.billing.domain.model.AutoRenewal

interface RenewalMailer {
    /** Aviso previo al cobro. */
    suspend fun upcoming(renewal: AutoRenewal)
    /** El cobro no pasó; si sigue activa, se reintentará en [AutoRenewal.nextAttemptAt]. */
    suspend fun notCharged(renewal: AutoRenewal)
}
