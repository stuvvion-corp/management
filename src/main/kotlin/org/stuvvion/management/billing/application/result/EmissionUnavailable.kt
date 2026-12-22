package org.stuvvion.management.billing.application.result

/** Sin respuesta o respuesta incierta: el comprobante pudo crearse. */
class EmissionUnavailable(val code: String) : RuntimeException(code)
