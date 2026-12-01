package org.stuvvion.management.payments.domain.model

/** PENDING = solicitado/en curso en el proveedor; MANUAL_REQUIRED = el proveedor no lo automatiza: se hace en su portal y se confirma aquí. */
enum class RefundStatus { PENDING, SUCCEEDED, FAILED, MANUAL_REQUIRED }
