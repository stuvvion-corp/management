package org.stuvvion.management.tenantauth.domain.service

import org.stuvvion.management.tenantauth.domain.model.TenantRole

/**
 * Scopes que lleva el token de un cliente. Un correo sin verificar solo puede verse a sí mismo (y verificarlo): no contrata,
 * no paga y no abre apps. Los scopes de `organizations:*`, `plans:write`, `billing:*`… NUNCA se otorgan a clientes.
 */
object TenantScopes {
    const val PROFILE = "tenant:profile"
    const val SUBSCRIBE = "tenant:subscribe"
    const val LAUNCH = "tenant:launch"
    const val MEMBERS = "tenant:members:manage"
    const val SSO_VALIDATE = "tenant:sso:validate" // solo cuentas de servicio de las apps (serviceauth), nunca clientes

    private val VERIFIED_MEMBER = setOf(PROFILE, LAUNCH, "plans:read:tenant", "entitlements:read", "usage:read", "invoices:read")
    private val VERIFIED_OWNER = VERIFIED_MEMBER + setOf(SUBSCRIBE, MEMBERS, "invoices:pay")

    fun forUser(role: TenantRole, emailVerified: Boolean): Set<String> = when {
        !emailVerified -> setOf(PROFILE)
        role == TenantRole.OWNER -> VERIFIED_OWNER
        else -> VERIFIED_MEMBER
    }
}
