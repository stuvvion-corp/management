package org.stuvvion.management.billing.domain.model

/** Tarjeta guardada: token de Nuvei cifrado y los datos para reconocerla. Nunca el número completo. */
data class RenewalCard(val tokenCipher: String?, val tokenKeyId: String?, val brand: String?, val last4: String?, val expiry: String?)
