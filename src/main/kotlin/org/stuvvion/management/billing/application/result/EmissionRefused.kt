package org.stuvvion.management.billing.application.result

/** No se creó ningún comprobante. [invalidData]: los datos de la solicitud no son válidos y repetirla no sirve. */
class EmissionRefused(val code: String, val invalidData: Boolean) : RuntimeException(code)
