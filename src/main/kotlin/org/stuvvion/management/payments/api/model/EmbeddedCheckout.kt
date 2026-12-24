package org.stuvvion.management.payments.api.model

import java.util.UUID

/** Pago único en el modal del proveedor: el navegador lo abre con [reference] en el ambiente [environment] (stg | prod). */
data class EmbeddedCheckout(val paymentId: UUID, val provider: String, val reference: String, val environment: String)
