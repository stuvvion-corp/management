package org.stuvvion.management.shared.domain.exception

/** No hubo conexión con el proveedor: la petición no salió y es seguro repetirla. */
class PaymentNotSentException(message: String) : PaymentProviderException(message)
