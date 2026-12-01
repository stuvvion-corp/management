package org.stuvvion.management.tenantauth.application.port.output

/** Clave(s) PÚBLICA(S) con las que Management firma los tokens de clientes; permite a las apps validarlos sin compartir secretos. */
interface PublicKeySource {
    /** Cada JWK como mapa (kty, kid, use, alg, n, e). */
    fun publicJwks(): List<Map<String, String>>
}
