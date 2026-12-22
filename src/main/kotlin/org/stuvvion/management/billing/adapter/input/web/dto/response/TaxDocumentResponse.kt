package org.stuvvion.management.billing.adapter.input.web.dto.response

import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/** Lo que ve el cliente: sin errores internos. [needsProfile]: espera los datos fiscales. */
data class TaxDocumentResponse(
    val invoiceId: UUID, val status: String, val needsProfile: Boolean, val issueDate: LocalDate?, val accessKey: String?,
    val authorizationNumber: String?, val authorizedAt: Instant?, val sentTo: String?,
)
