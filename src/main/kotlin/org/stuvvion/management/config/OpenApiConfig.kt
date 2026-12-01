package org.stuvvion.management.config

import io.swagger.v3.oas.models.Components
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.info.Contact
import io.swagger.v3.oas.models.info.Info
import io.swagger.v3.oas.models.security.SecurityRequirement
import io.swagger.v3.oas.models.security.SecurityScheme
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class OpenApiConfig {

    @Bean
    fun managementOpenApi(
        @Value("\${management.api-docs.version:1.0.0}") version: String,
    ): OpenAPI {
        val bearer = SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")
            .description("Paste an access token (aud=stuvvion-management).")
        return OpenAPI()
            .info(
                Info().title("STUVVION Management API").version(version)
                    .description("Control plane: organizations, catalog, plans, subscriptions, entitlements, usage, billing and audit.")
                    .contact(Contact().name("STUVVION Platform")),
            )
            .components(Components().addSecuritySchemes("bearer", bearer))
            .addSecurityItem(SecurityRequirement().addList("bearer"))
    }
}
