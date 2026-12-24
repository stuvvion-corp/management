package org.stuvvion.management.payments.api.model

import java.util.UUID

/** Cobro directo con tarjeta tokenizada ([cardToken] viene del SDK de Paymentez en el navegador). */
data class CardPaymentRequest(
    val purpose: PaymentPurpose,
    val referenceId: UUID,
    val organizationId: UUID,
    val amountMinor: Long,
    val currency: String,
    val description: String,
    val payerEmail: String,
    val cardToken: String,
    val userId: String,
    val provider: String? = null,
    /** Con el titular presente: autentica el cobro con 3DS. Sin él (renovaciones automáticas) se cobra sin autenticación. */
    val threeDs: ThreeDsBrowser? = null,
)

/**
 * [status]: SUCCEEDED | DECLINED | PENDING | AUTHENTICATION_REQUIRED (el navegador debe resolver [threeDs] y volver a llamar).
 * DECLINED incluye el cobro que el banco no aprueba sin el titular ([message] `3ds_challenge_required` u `otp_required`).
 */
data class CardPaymentResult(val paymentId: UUID, val provider: String, val status: String, val message: String?, val threeDs: ThreeDsAction? = null)
