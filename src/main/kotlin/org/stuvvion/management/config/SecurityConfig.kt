package org.stuvvion.management.config

import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock
import java.util.UUID
import org.springframework.core.annotation.Order
import org.springframework.http.HttpMethod
import org.springframework.security.authentication.UserDetailsRepositoryReactiveAuthenticationManager
import org.springframework.security.core.userdetails.MapReactiveUserDetailsService
import org.springframework.security.core.userdetails.User
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import org.springframework.security.web.server.util.matcher.ServerWebExchangeMatchers
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity
import org.springframework.security.config.web.server.ServerHttpSecurity
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.oauth2.jwt.BadJwtException
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverterAdapter
import org.springframework.security.web.server.SecurityWebFilterChain
import org.springframework.web.cors.CorsConfiguration
import org.springframework.web.cors.reactive.CorsConfigurationSource
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource
import org.stuvvion.management.adminauth.adapter.output.security.AdminJwtDecoder
import org.stuvvion.management.adminauth.adapter.output.security.JwtKeys
import org.stuvvion.management.serviceauth.adapter.output.security.ServiceJwtDecoder
import reactor.core.publisher.Mono
import org.stuvvion.management.adminauth.application.port.output.AdminSessionRepository
import org.stuvvion.management.tenantauth.adapter.output.security.TenantJwtDecoder
import org.stuvvion.management.tenantauth.application.port.output.TenantSessionRepository
import org.stuvvion.management.shared.adapter.input.web.TokenClaims
import org.stuvvion.management.shared.domain.service.PlatformRoleScopes

@Configuration
@EnableWebFluxSecurity
class SecurityConfig {

    @Bean
    @Order(0)
    fun metricsFilterChain(
        http: ServerHttpSecurity,
        @Value("\${management.metrics.scrape.username:prometheus}") username: String,
        @Value("\${management.metrics.scrape.password:}") password: String,
    ): SecurityWebFilterChain {
        val encoder = BCryptPasswordEncoder()
        val users = MapReactiveUserDetailsService(
            User.withUsername(username).password(encoder.encode(password.ifBlank { UUID.randomUUID().toString() })).roles("METRICS").build(),
        )
        val manager = UserDetailsRepositoryReactiveAuthenticationManager(users).apply { setPasswordEncoder(encoder) }
        return http
            .securityMatcher(ServerWebExchangeMatchers.pathMatchers("/actuator/prometheus"))
            .csrf { it.disable() }
            .formLogin { it.disable() }
            .logout { it.disable() }
            .authenticationManager(manager)
            .httpBasic { }
            .authorizeExchange { it.anyExchange().hasRole("METRICS") }
            .build()
    }

    @Bean
    @Order(1)
    fun securityFilterChain(
        http: ServerHttpSecurity,
        @Value("\${management.security.permit-openapi:false}") permitOpenapi: Boolean,
    ): SecurityWebFilterChain =
        http
            .csrf { it.disable() }
            .httpBasic { it.disable() }
            .formLogin { it.disable() }
            .logout { it.disable() }
            .cors { }
            .authorizeExchange { ex ->
                ex.pathMatchers("/actuator/health", "/actuator/health/**").permitAll()
                ex.pathMatchers(HttpMethod.GET, "/.well-known/jwks.json").permitAll() // solo claves públicas
                // Webhooks de Stripe/Nuvei: sin JWT; se autentican por firma/checksum dentro del caso de uso.
                // Autenticación propia de administradores (tipo Fortify). Públicas; las respuestas son genéricas y hay bloqueo por cuenta.
                ex.pathMatchers(HttpMethod.GET, "/api/v1/auth/config").permitAll()
                ex.pathMatchers(HttpMethod.POST, "/api/v1/auth/login", "/api/v1/auth/two-factor-challenge", "/api/v1/auth/refresh",
                    "/api/v1/auth/forgot-password", "/api/v1/auth/reset-password").permitAll()
                ex.pathMatchers(HttpMethod.POST, "/api/v1/auth/logout").authenticated()
                // Autenticación de CLIENTES (quienes contratan). Públicas salvo logout; respuestas genéricas y bloqueo por cuenta.
                ex.pathMatchers(HttpMethod.POST, "/api/v1/tenant/auth/register", "/api/v1/tenant/auth/verify-email", "/api/v1/tenant/auth/resend-verification",
                    "/api/v1/tenant/auth/login", "/api/v1/tenant/auth/refresh", "/api/v1/tenant/auth/forgot-password", "/api/v1/tenant/auth/reset-password").permitAll()
                // Shared sign-in across the apps' subdomains: /session and /sso-logout are authorised by the HttpOnly cookie plus an allowed Origin.
                ex.pathMatchers(HttpMethod.POST, "/api/v1/tenant/auth/session", "/api/v1/tenant/auth/sso-logout").permitAll()
                ex.pathMatchers(HttpMethod.POST, "/api/v1/tenant/auth/sso-cookie").hasAuthority("SCOPE_tenant:profile")
                ex.pathMatchers(HttpMethod.POST, "/api/v1/tenant/auth/logout").hasAuthority("SCOPE_tenant:profile")
                ex.pathMatchers("/api/v1/tenant/me", "/api/v1/tenant/me/**").hasAuthority("SCOPE_tenant:profile")
                ex.pathMatchers("/api/v1/tenant/members", "/api/v1/tenant/members/**").hasAuthority("SCOPE_tenant:members:manage")
                ex.pathMatchers(HttpMethod.GET, "/api/v1/tenant/apps").hasAuthority("SCOPE_tenant:profile")
                ex.pathMatchers(HttpMethod.POST, "/api/v1/tenant/apps/*/subscribe").hasAuthority("SCOPE_tenant:subscribe")
                ex.pathMatchers(HttpMethod.POST, "/api/v1/tenant/apps/*/change-plan").hasAuthority("SCOPE_tenant:subscribe")
                ex.pathMatchers(HttpMethod.POST, "/api/v1/tenant/apps/*/launch").hasAuthority("SCOPE_tenant:launch")
                // Token endpoint for first-party service accounts (client_credentials). Public by design; limited per client and per IP.
                ex.pathMatchers(HttpMethod.POST, "/api/v1/oauth/token").permitAll()
                // Short organization token for a first-party app that works without a signed-in person.
                ex.pathMatchers(HttpMethod.POST, "/api/v1/service/organization-tokens").hasAuthority("SCOPE_organization-tokens:issue")
                // Administration of service accounts: platform-admin only.
                ex.pathMatchers("/api/v1/platform/service-accounts", "/api/v1/platform/service-accounts/**").hasAuthority("SCOPE_users:security")
                // Canje del código SSO: solo cuentas de servicio de las apps (emisor propio, serviceauth).
                ex.pathMatchers(HttpMethod.POST, "/api/v1/tenant/sso/validate").hasAuthority("SCOPE_tenant:sso:validate")
                ex.pathMatchers(HttpMethod.POST, "/api/v1/payments/webhooks/stripe").permitAll()
                ex.pathMatchers(HttpMethod.POST, "/api/v1/payments/webhooks/nuvei").permitAll()
                // Reto 3DS: marco y retorno del banco. No leen ni cambian datos.
                ex.pathMatchers(HttpMethod.GET, "/api/v1/payments/nuvei/3ds-frame").permitAll()
                ex.pathMatchers(HttpMethod.POST, "/api/v1/payments/nuvei/3ds-return").permitAll()
                // Más específico primero (gana la primera regla que coincide). El filtrado fino (tenant/servicio/plataforma)
                // lo hace EntitlementService con el contexto del token; aquí solo se exige un scope válido.
                ex.pathMatchers(HttpMethod.GET, "/api/v1/organizations/*/entitlements")
                    .hasAnyAuthority("SCOPE_entitlements:read", "SCOPE_entitlements:read:platform")
                // Catálogo de conectores que un producto muestra a su cliente (solo cuentas de servicio; lo comprueba el controlador).
                ex.pathMatchers(HttpMethod.GET, "/api/v1/organizations/*/integrations").hasAuthority("SCOPE_entitlements:read")
                ex.pathMatchers(HttpMethod.GET, "/api/v1/entitlement-definitions")
                    .hasAnyAuthority("SCOPE_entitlements:read", "SCOPE_entitlements:read:platform", "SCOPE_plans:read")
                ex.pathMatchers(HttpMethod.GET, "/api/v1/plans", "/api/v1/plans/**")
                    .hasAuthority("SCOPE_plans:read:tenant")
                ex.pathMatchers(HttpMethod.POST, "/api/v1/platform/plans/*/versions/*/publish", "/api/v1/platform/plans/*/versions/*/retire")
                    .hasAuthority("SCOPE_plans:publish")
                ex.pathMatchers(HttpMethod.GET, "/api/v1/platform/plans", "/api/v1/platform/plans/**")
                    .hasAuthority("SCOPE_plans:read")
                ex.pathMatchers("/api/v1/platform/plans", "/api/v1/platform/plans/**")
                    .hasAuthority("SCOPE_plans:write")
                // Customer accounts of an organization (invite its owner when it was created by hand in Manager).
                ex.pathMatchers(HttpMethod.GET, "/api/v1/platform/organizations/*/members").hasAuthority("SCOPE_organizations:read")
                ex.pathMatchers(HttpMethod.POST, "/api/v1/platform/organizations/*/members").hasAuthority("SCOPE_organizations:write")
                ex.pathMatchers(HttpMethod.PUT, "/api/v1/platform/organizations/*/members/*/email").hasAuthority("SCOPE_organizations:write")
                ex.pathMatchers(HttpMethod.GET, "/api/v1/platform/organizations/*/subscriptions", "/api/v1/platform/organizations/*/subscriptions/**")
                    .hasAuthority("SCOPE_subscriptions:read")
                ex.pathMatchers("/api/v1/platform/organizations/*/subscriptions", "/api/v1/platform/organizations/*/subscriptions/**")
                    .hasAuthority("SCOPE_subscriptions:write")
                ex.pathMatchers(HttpMethod.POST, "/api/v1/usage/events")
                    .hasAuthority("SCOPE_usage:write")
                ex.pathMatchers(HttpMethod.GET, "/api/v1/platform/usage/reconciliation")
                    .hasAuthority("SCOPE_usage:read:platform")
                ex.pathMatchers(HttpMethod.GET, "/api/v1/organizations/*/usage")
                    .hasAnyAuthority("SCOPE_usage:read", "SCOPE_usage:read:platform")
                // Cuenta propia del administrador (contraseña, 2FA, sesiones): solo tokens de administradores de Management.
                ex.pathMatchers("/api/v1/me/account", "/api/v1/me/account/**").hasAuthority("SCOPE_account:manage")
                // Alta y gestión de administradores: solo platform-admin.
                ex.pathMatchers("/api/v1/platform/admins", "/api/v1/platform/admins/**").hasAuthority("SCOPE_users:security")
                // Read-only role catalogue (Roles y permisos, and the role pickers): every platform administrator, no tenant or service token.
                ex.pathMatchers(HttpMethod.GET, "/api/v1/platform/admin-roles").hasAuthority("SCOPE_account:manage")
                ex.pathMatchers(HttpMethod.GET, "/api/v1/platform/privacy/**").hasAuthority("SCOPE_privacy:read")
                ex.pathMatchers("/api/v1/platform/privacy/**").hasAuthority("SCOPE_privacy:write")
                ex.pathMatchers(HttpMethod.POST, "/api/v1/platform/payments/settlement-reconciliations")
                    .hasAuthority("SCOPE_payments:reconcile")
                ex.pathMatchers(HttpMethod.GET, "/api/v1/platform/payments", "/api/v1/platform/payments/**")
                    .hasAuthority("SCOPE_payments:read")
                ex.pathMatchers(HttpMethod.POST, "/api/v1/platform/payments/**")
                    .hasAuthority("SCOPE_payments:refund")
                ex.pathMatchers(HttpMethod.GET, "/api/v1/payments/nuvei/client-config", "/api/v1/organizations/*/invoices/*/auto-renewal",
                    "/api/v1/organizations/*/apps/*/auto-renewal").hasAuthority("SCOPE_invoices:pay")
                ex.pathMatchers(HttpMethod.POST, "/api/v1/organizations/*/invoices/*/checkout", "/api/v1/organizations/*/invoices/*/pay-card",
                    "/api/v1/organizations/*/invoices/*/checkout-modal", "/api/v1/organizations/*/invoices/*/auto-renewal",
                    "/api/v1/organizations/*/payments/*/confirm", "/api/v1/organizations/*/payments/*/3ds", "/api/v1/organizations/*/apps/*/auto-renewal/cancel",
                    "/api/v1/organizations/*/apps/*/first-payment-invoice")
                    .hasAuthority("SCOPE_invoices:pay")
                ex.pathMatchers(HttpMethod.GET, "/api/v1/organizations/*/invoices", "/api/v1/organizations/*/invoices/*")
                    .hasAnyAuthority("SCOPE_invoices:read", "SCOPE_invoices:read:platform")
                // Datos fiscales y facturas electrónicas del cliente: los guarda quien puede pagar.
                ex.pathMatchers(HttpMethod.PUT, "/api/v1/organizations/*/billing-profile").hasAuthority("SCOPE_invoices:pay")
                ex.pathMatchers(HttpMethod.GET, "/api/v1/organizations/*/billing-profile", "/api/v1/organizations/*/tax-documents",
                    "/api/v1/organizations/*/tax-documents/*/pdf")
                    .hasAnyAuthority("SCOPE_invoices:read", "SCOPE_invoices:read:platform")
                // Dashboard summary: any section scope opens the door; the controller returns only the sections the token may see.
                ex.pathMatchers(HttpMethod.GET, "/api/v1/platform/metrics/summary")
                    .hasAnyAuthority("SCOPE_organizations:read", "SCOPE_subscriptions:read", "SCOPE_billing:read", "SCOPE_usage:read:platform")
                // Reportes de plataforma: llevan contacto del cliente, así que exigen el permiso de su sección.
                ex.pathMatchers(HttpMethod.GET, "/api/v1/platform/metrics/usage").hasAuthority("SCOPE_usage:read:platform")
                ex.pathMatchers(HttpMethod.GET, "/api/v1/platform/metrics/billing").hasAuthority("SCOPE_billing:read")
                ex.pathMatchers(HttpMethod.GET, "/api/v1/platform/metrics/payment-contexts").hasAuthority("SCOPE_payments:read")
                ex.pathMatchers(HttpMethod.GET, "/api/v1/platform/billing/**")
                    .hasAuthority("SCOPE_billing:read")
                ex.pathMatchers("/api/v1/platform/billing/**")
                    .hasAuthority("SCOPE_billing:write")
                ex.pathMatchers(HttpMethod.GET, "/api/v1/organizations", "/api/v1/organizations/**")
                    .hasAuthority("SCOPE_organizations:read")
                ex.pathMatchers("/api/v1/organizations", "/api/v1/organizations/**")
                    .hasAuthority("SCOPE_organizations:write")
                ex.pathMatchers(HttpMethod.GET, "/api/v1/applications", "/api/v1/applications/**")
                    .hasAuthority("SCOPE_applications:read")
                // --- aprobaciones, impersonación, incidentes, dispositivos, integraciones (V10-V14) ---
                ex.pathMatchers(HttpMethod.POST, "/api/v1/platform/approvals/*/approve", "/api/v1/platform/approvals/*/reject")
                    .hasAuthority("SCOPE_approvals:decide")
                ex.pathMatchers(HttpMethod.GET, "/api/v1/platform/approvals", "/api/v1/platform/approvals/**")
                    .hasAuthority("SCOPE_approvals:read")
                ex.pathMatchers("/api/v1/platform/approvals", "/api/v1/platform/approvals/**")
                    .hasAuthority("SCOPE_approvals:request")
                ex.pathMatchers(HttpMethod.POST, "/api/v1/impersonations/validate")
                    .hasAuthority("SCOPE_impersonation:validate")
                ex.pathMatchers(HttpMethod.POST, "/api/v1/platform/impersonations/*/end")
                    .hasAnyAuthority("SCOPE_impersonation:start", "SCOPE_impersonation:revoke")
                ex.pathMatchers(HttpMethod.GET, "/api/v1/platform/impersonations", "/api/v1/platform/impersonations/**")
                    .hasAuthority("SCOPE_impersonation:read")
                ex.pathMatchers(HttpMethod.POST, "/api/v1/platform/impersonations")
                    .hasAuthority("SCOPE_impersonation:start")
                ex.pathMatchers(HttpMethod.POST, "/api/v1/incidents/alerts")
                    .hasAuthority("SCOPE_incidents:ingest")
                ex.pathMatchers(HttpMethod.GET, "/api/v1/platform/incidents", "/api/v1/platform/incidents/**")
                    .hasAuthority("SCOPE_incidents:read")
                ex.pathMatchers("/api/v1/platform/incidents", "/api/v1/platform/incidents/**")
                    .hasAuthority("SCOPE_incidents:write")
                ex.pathMatchers("/api/v1/me/devices", "/api/v1/me/devices/**")
                    .hasAuthority("SCOPE_devices:manage")
                ex.pathMatchers(HttpMethod.GET, "/api/v1/integrations/events")
                    .hasAuthority("SCOPE_integrations:events:read")
                ex.pathMatchers(HttpMethod.GET, "/api/v1/integrations", "/api/v1/integrations/**")
                    .hasAuthority("SCOPE_integrations:read:tenant")
                ex.pathMatchers("/api/v1/integrations", "/api/v1/integrations/**")
                    .hasAuthority("SCOPE_integrations:install:tenant")
                ex.pathMatchers(HttpMethod.POST, "/api/v1/platform/integration-installs/*/confirm-payment", "/api/v1/platform/integration-installs/*/reject")
                    .hasAuthority("SCOPE_billing:write")
                ex.pathMatchers(HttpMethod.GET, "/api/v1/platform/integrations", "/api/v1/platform/integrations/**", "/api/v1/platform/integration-installs")
                    .hasAuthority("SCOPE_integrations:read")
                ex.pathMatchers("/api/v1/platform/integrations", "/api/v1/platform/integrations/**", "/api/v1/platform/integration-installs/**")
                    .hasAuthority("SCOPE_integrations:write")
                // Credentials area (Manager): masked read for platform admins; changes and test emails only for the super admin.
                ex.pathMatchers(HttpMethod.GET, "/api/v1/platform/credentials", "/api/v1/platform/credentials/**")
                    .hasAuthority("SCOPE_credentials:read")
                ex.pathMatchers("/api/v1/platform/credentials", "/api/v1/platform/credentials/**", "/api/v1/platform/mail/**")
                    .hasAuthority("SCOPE_credentials:write")
                ex.pathMatchers(HttpMethod.GET, "/api/v1/audit-events", "/api/v1/audit-events/**")
                    .hasAuthority("SCOPE_audit:read")
                ex.pathMatchers("/actuator/**").hasAuthority("SCOPE_platform:operate")
                if (permitOpenapi) {
                    ex.pathMatchers("/v3/api-docs/**", "/swagger-ui.html", "/swagger-ui/**", "/webjars/**").permitAll()
                }
                ex.anyExchange().denyAll()
            }
            .oauth2ResourceServer { it.jwt { jwt -> jwt.jwtAuthenticationConverter(authoritiesConverter()) } }
            .build()

    @Bean
    fun jwtDecoder(
        @Value("\${management.security.jwt.audience}") audience: String,
        @Value("\${management.adminauth.issuer:stuvvion-management-admin}") adminIssuer: String,
        @Value("\${management.tenantauth.issuer:stuvvion-management-tenant}") tenantIssuer: String,
        @Value("\${management.serviceauth.issuer:stuvvion-management-service}") serviceIssuer: String,
        keys: JwtKeys,
        sessions: AdminSessionRepository,
        tenantSessions: TenantSessionRepository,
        clock: Clock,
    ): ReactiveJwtDecoder {
        // Every token is issued by Management itself (distinct `iss` per audience of people/apps, one signing key).
        // A token from any other issuer is rejected: there is no fallback decoder.
        val admin = AdminJwtDecoder(keys.publicKey, adminIssuer, audience, sessions, clock)
        val tenant = TenantJwtDecoder(keys.publicKey, tenantIssuer, audience, tenantSessions, clock)
        val service = ServiceJwtDecoder(keys.publicKey, serviceIssuer, audience)
        val reject = ReactiveJwtDecoder { Mono.error<Jwt>(BadJwtException("untrusted issuer")) }
        return IssuerRoutingJwtDecoder(
            listOf(admin::issuedByUs to admin, tenant::issuedByUs to tenant, service::issuedByUs to service), reject,
        )
    }

    private fun authoritiesConverter(): ReactiveJwtAuthenticationConverterAdapter {
        val c = JwtAuthenticationConverter()
        c.setJwtGrantedAuthoritiesConverter { jwt ->
            val scopes = TokenClaims.scopes(jwt).map { SimpleGrantedAuthority("SCOPE_$it") }
            val roleNames = ((jwt.getClaim<Map<String, Any>>("realm_access")?.get("roles") as? Collection<*>) ?: emptyList<Any>())
                .filterIsInstance<String>()
            val roles = roleNames.map { SimpleGrantedAuthority("ROLE_$it") }
            val fromRoles = PlatformRoleScopes.scopesFor(roleNames).map { SimpleGrantedAuthority("SCOPE_$it") }
            (scopes + roles + fromRoles).distinct()
        }
        return ReactiveJwtAuthenticationConverterAdapter(c)
    }

    @Bean
    fun corsConfigurationSource(
        @Value("\${management.cors.allowed-origins:}") origins: List<String>,
    ): CorsConfigurationSource {
        val config = CorsConfiguration().apply {
            allowedOrigins = origins.filter { it.isNotBlank() }
            allowedMethods = listOf("GET", "POST", "PUT", "PATCH", "OPTIONS")
            allowedHeaders = listOf("Authorization", "Content-Type", "X-Correlation-Id")
            allowCredentials = origins.none { it.trim() == "*" } // the shared-session cookie travels cross-origin; never together with a wildcard
            maxAge = 600
        }
        // El banco envía este formulario desde su propio dominio. Sin credenciales, y la respuesta solo la lee el portal.
        val bankReturn = CorsConfiguration().apply { allowedOrigins = listOf("*"); allowedMethods = listOf("POST"); allowCredentials = false }
        return UrlBasedCorsConfigurationSource().apply {
            registerCorsConfiguration("/api/v1/payments/nuvei/3ds-return", bankReturn)
            registerCorsConfiguration("/api/**", config)
        }
    }
}