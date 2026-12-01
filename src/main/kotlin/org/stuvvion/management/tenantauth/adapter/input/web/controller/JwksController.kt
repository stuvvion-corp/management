package org.stuvvion.management.tenantauth.adapter.input.web.controller

import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController
import org.stuvvion.management.tenantauth.application.port.input.TokenKeyDirectory

/** Pública: solo contiene claves públicas. Las apps (StuvCommerce…) validan aquí los tokens de clientes (`iss` tenant). */
@RestController
class JwksController(private val directory: TokenKeyDirectory) {
    @GetMapping("/.well-known/jwks.json")
    fun jwks(): Map<String, Any> = directory.jwks()
}
