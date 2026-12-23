package org.stuvvion.management.shared.domain.exception

/** El proveedor de pagos no respondió o rechazó la solicitud (HTTP 502). El mensaje nunca incluye datos del proveedor. */
open class PaymentProviderException(message: String) : DomainException(message)
