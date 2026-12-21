package org.stuvvion.management.payments.adapter.input.web.controller

import org.springframework.beans.factory.annotation.Value
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController
import org.stuvvion.management.shared.domain.exception.NotFoundException

/**
 * Configuración que el navegador necesita para tokenizar tarjetas con el SDK de Paymentez. Solo expone las credenciales CLIENT
 * (públicas por diseño); las SERVER (`app-key`) no salen nunca de Management. 404 si el pago con tarjeta no está configurado.
 */
@RestController
class NuveiClientConfigController(
    @Value("\${management.payments.nuvei.enabled:false}") private val enabled: Boolean,
    @Value("\${management.payments.nuvei.js-env:stg}") private val env: String,
    @Value("\${management.payments.nuvei.client-app-code:}") private val code: String,
    @Value("\${management.payments.nuvei.client-app-key:}") private val key: String,
) {
    data class ClientConfig(val env: String, val code: String, val key: String)

    @GetMapping("/api/v1/payments/nuvei/client-config")
    fun config(): ClientConfig {
        if (!enabled || code.isBlank() || key.isBlank()) throw NotFoundException("card payments")
        return ClientConfig(if (env == "prod") "prod" else "stg", code, key)
    }
}
