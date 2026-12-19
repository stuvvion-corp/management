package org.stuvvion.management.entitlements.api.model

import java.time.Instant
import java.util.UUID

/** Suscripción tal como la ve el cliente en su panel. `status` ya es el estado efectivo (p. ej. TRIAL vencido → PAST_DUE). */
data class TenantSubscriptionView(
    val subscriptionId: UUID,
    val appKey: String,
    val planVersionId: UUID,
    val status: String,
    val periodEnd: Instant?,
    val trialEnd: Instant?,
    val cancelAtPeriodEnd: Boolean,
    /** Plan que entrará en vigor al final del período (cambio programado), si lo hay. */
    val pendingPlanVersionId: UUID? = null,
) {
    /** El cliente puede abrir la app solo con una suscripción en uso: prueba o activa. */
    val grantsAccess: Boolean get() = status == "TRIAL" || status == "ACTIVE"
}
