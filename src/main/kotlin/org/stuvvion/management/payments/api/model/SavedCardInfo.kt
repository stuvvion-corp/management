package org.stuvvion.management.payments.api.model

/** Lo que se puede mostrar de una tarjeta guardada en el procesador; nunca el número completo. */
data class SavedCardInfo(val brand: String?, val last4: String?, val expiry: String?)
