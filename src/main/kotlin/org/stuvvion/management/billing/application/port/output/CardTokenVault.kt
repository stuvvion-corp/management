package org.stuvvion.management.billing.application.port.output

import java.util.UUID

/** Cifra el token de la tarjeta. Cada texto cifrado queda atado a su suscripción: no sirve copiado en otra fila. */
interface CardTokenVault {
    val keyId: String
    fun seal(token: String, subscriptionId: UUID): String
    fun open(cipher: String, keyId: String, subscriptionId: UUID): String
}
