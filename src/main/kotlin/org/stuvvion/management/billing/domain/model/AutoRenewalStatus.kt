package org.stuvvion.management.billing.domain.model

/** PENDING: aceptada, falta que se apruebe el primer cobro autenticado. FAILED: no se cobra más hasta que el cliente vuelva a aceptar con una tarjeta. */
enum class AutoRenewalStatus { PENDING, ACTIVE, FAILED, CANCELLED }
