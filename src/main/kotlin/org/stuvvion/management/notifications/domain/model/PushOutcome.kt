package org.stuvvion.management.notifications.domain.model

sealed interface PushOutcome {
    data object Delivered : PushOutcome
    /** Fallo transitorio (red, 429, 5xx): se reintenta con backoff. */
    data class Retry(val reason: String) : PushOutcome
    /** El proveedor dice que el token ya no es válido: se deshabilita el dispositivo. */
    data object InvalidToken : PushOutcome
}
