package org.stuvvion.management.tenantauth.application.service

import org.stuvvion.management.tenantauth.application.port.input.TokenKeyDirectory
import org.stuvvion.management.tenantauth.application.port.output.PublicKeySource

class TokenKeyDirectoryService(private val source: PublicKeySource) : TokenKeyDirectory {
    override fun jwks(): Map<String, Any> = mapOf("keys" to source.publicJwks())
}
