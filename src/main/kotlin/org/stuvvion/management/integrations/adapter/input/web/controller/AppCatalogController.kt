package org.stuvvion.management.integrations.adapter.input.web.controller

import java.util.UUID
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.stuvvion.management.integrations.adapter.input.web.dto.response.CatalogEntryResponse
import org.stuvvion.management.integrations.adapter.input.web.mapper.toResponse
import org.stuvvion.management.integrations.application.port.input.BrowseCatalog
import org.stuvvion.management.shared.adapter.input.web.RequestContext
import org.stuvvion.management.shared.adapter.input.web.TokenClaims
import org.stuvvion.management.shared.domain.model.ActorType

/**
 * Catálogo que cada producto muestra en su propio módulo Integraciones. Lo pide el servidor del producto con su cuenta de servicio:
 * la aplicación sale del token y la configuración (credenciales) se queda en el producto, aquí no llega.
 */
@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/integrations")
class AppCatalogController(private val browseCatalog: BrowseCatalog) {
    @GetMapping
    suspend fun catalog(@PathVariable organizationId: UUID, @AuthenticationPrincipal jwt: Jwt): List<CatalogEntryResponse> {
        if (RequestContext.actor(jwt).type != ActorType.SERVICE) throw TokenClaims.forbidden()
        return browseCatalog.browse(organizationId, TokenClaims.appKey(jwt)).map { it.toResponse() }
    }
}
