package org.stuvvion.management.payments.adapter.output.nuvei

data class NuveiConfig(
    val merchantId: String,
    val merchantSiteId: String,
    val secretKey: String,
    /** [VERIFICAR] Sandbox y producción de la página de pago (purchase.do). */
    val paymentPageUrl: String,
    /** URL pública de este backend que recibe los DMN: https://<host>/api/v1/payments/webhooks/nuvei */
    val notifyUrl: String,
    val defaultCountry: String,
    val fallbackEmail: String?,
    val hash: NuveiHash,
    val checksumIncludesItemName: Boolean,
)
