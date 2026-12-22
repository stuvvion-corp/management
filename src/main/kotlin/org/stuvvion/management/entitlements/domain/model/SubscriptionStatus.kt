package org.stuvvion.management.entitlements.domain.model

enum class SubscriptionStatus {
    TRIAL,
    ACTIVE,
    PAST_DUE,
    SUSPENDED,
    CANCELED,
    /** Contratada sin período de prueba y aún sin el primer pago: no da acceso, no se factura y no es operable hasta que se cobre. */
    PENDING_PAYMENT;

    val isLive: Boolean get() = this != CANCELED

    val isOperable: Boolean get() = this == TRIAL || this == ACTIVE || this == PAST_DUE
}