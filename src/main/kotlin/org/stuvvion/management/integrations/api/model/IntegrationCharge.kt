package org.stuvvion.management.integrations.api.model

/** Cargo recurrente de una integración instalada, listo para convertirse en línea de factura. Importes en unidades menores. */
data class IntegrationCharge(
    val installId: java.util.UUID,
    val integrationKey: String,
    val currency: String,
    val amountMinor: Long,
    /** Solo cargos por consumo (modelo USAGE): métrica de `usage`, unidad, cantidad facturable y precio por unidad. */
    val metric: String? = null,
    val unit: String? = null,
    val quantity: java.math.BigDecimal? = null,
    val unitPriceMinor: Long? = null,
)
