package org.stuvvion.management.integrations.api

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.integrations.api.model.IntegrationCharge

/**
 * Contrato público de `integrations` para `billing`. Regla (decisión comercial `[VERIFICAR]`): se factura la cuota recurrente de cada
 * periodo en el que la instalación estuvo ACTIVA desde antes de que empezara el periodo (sin prorrateo; el mes de activación queda cubierto
 * por el pago de activación autorizado al instalar). La cuota de activación NO se factura aquí: se cobra por `PaymentAuthorizer`.
 * Consumo (modelo USAGE): ver [usageCharges].
 */
interface IntegrationChargesApi {
    suspend fun recurringCharges(organizationId: UUID, appKey: String, periodStart: Instant, periodEnd: Instant): List<IntegrationCharge>

    /**
     * Cargos por consumo del periodo. La app reporta el consumo a `usage` con la métrica `integration.<integrationKey>.<usageUnit>`
     * (debe existir en el catálogo de métricas con esa unidad). [consumedByMetric] = totales del periodo de `usage` por métrica.
     * Se factura (consumo − unidades incluidas) × precio por unidad, redondeado hacia arriba a la unidad menor.
     */
    suspend fun usageCharges(
        organizationId: UUID, appKey: String, periodStart: Instant, periodEnd: Instant, consumedByMetric: Map<String, java.math.BigDecimal>,
    ): List<IntegrationCharge> = emptyList()
}
