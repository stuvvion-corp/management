package org.stuvvion.management.entitlements.application.command

import java.util.UUID

data class AssignSubscriptionCommand(
    val planVersionId: UUID,
    val trialDays: Int,
    /** Plan de pago contratado por el cliente sin prueba: nace PENDING_PAYMENT hasta confirmar el primer pago. */
    val awaitPayment: Boolean = false,
)