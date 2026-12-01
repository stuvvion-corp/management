package org.stuvvion.management.tenantauth.application.port.input

interface TokenKeyDirectory {
    /** Conjunto JWKS (`{"keys":[…]}`) con las claves públicas de firma. */
    fun jwks(): Map<String, Any>
}
