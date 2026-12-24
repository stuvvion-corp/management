package org.stuvvion.management.billing.application.command

import java.util.UUID
import org.stuvvion.management.payments.api.model.ThreeDsBrowser

/** [amountMinor] y [period] son los que el cliente vio al aceptar: si ya no coinciden con el plan, no se cobra. */
data class EnrollAutoRenewalCommand(
    val organizationId: UUID,
    val invoiceId: UUID,
    val cardToken: String,
    val cardBrand: String?,
    val cardLast4: String?,
    val cardExpiry: String?,
    val payerEmail: String,
    val amountMinor: Long,
    val period: String,
    val termsVersion: String,
    val acceptedBy: String,
    val browser: ThreeDsBrowser,
)
