package org.stuvvion.management.payments.domain.model

/** PENDING es el único estado abierto. SUCCEEDED, EXPIRED y CANCELLED son finales. */
enum class PaymentStatus { PENDING, SUCCEEDED, EXPIRED, CANCELLED }
