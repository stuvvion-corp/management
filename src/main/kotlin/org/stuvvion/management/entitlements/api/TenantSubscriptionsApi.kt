package org.stuvvion.management.entitlements.api

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.entitlements.api.model.TenantSubscriptionView

/** Operaciones de suscripción que puede hacer el propio cliente (panel de autoservicio). Una suscripción viva por organización y aplicación. */
interface TenantSubscriptionsApi {
    /** Suscripciones VIVAS (no canceladas) de la organización, una por aplicación. */
    suspend fun listLive(organizationId: UUID): List<TenantSubscriptionView>

    suspend fun findLive(organizationId: UUID, appKey: String): TenantSubscriptionView?

    /**
     * Contrata un plan publicado visible para la organización. Si el plan es de pago se inicia con [trialDays] de prueba;
     * si es gratuito (importe 0) no hay prueba. Falla si el plan no pertenece a [appKey] o ya hay una suscripción viva para esa app.
     */
    suspend fun subscribe(
        organizationId: UUID, appKey: String, planVersionId: UUID, trialDays: Int, actorId: String, correlationId: String?,
    ): TenantSubscriptionView

    /**
     * Cambia el plan de la suscripción viva de [appKey]. [immediately] = true aplica ya; false lo programa para el final del período
     * (requiere período vigente). Falla si no hay suscripción viva, si el plan es de otra app o si ya es el plan actual.
     */
    suspend fun changePlan(
        organizationId: UUID, appKey: String, planVersionId: UUID, immediately: Boolean, actorId: String, correlationId: String?,
    ): TenantSubscriptionView

    /** Primer pago confirmado: pasa una suscripción PENDING_PAYMENT a ACTIVE (el período empieza ahora). Idempotente: sin suscripción pendiente no hace nada. */
    suspend fun confirmPayment(organizationId: UUID, appKey: String, actorId: String, correlationId: String?)

    /**
     * Cuota del período siguiente pagada: extiende la suscripción si su período aún termina en [expectedPeriodEnd] (repetirlo no la extiende dos veces).
     * Una suscripción suspendida, cancelada o sin período no cambia.
     */
    suspend fun renewPeriod(organizationId: UUID, appKey: String, expectedPeriodEnd: Instant, actorId: String, correlationId: String?): TenantSubscriptionView
}
