package org.stuvvion.management.tenantauth.application.port.input

import java.util.UUID
import org.stuvvion.management.tenantauth.application.command.TenantClientInfo
import org.stuvvion.management.tenantauth.application.result.LaunchGrant
import org.stuvvion.management.tenantauth.application.result.SsoIdentity
import org.stuvvion.management.tenantauth.application.result.TenantAppView

interface TenantAppAccess {
    suspend fun apps(userId: UUID): List<TenantAppView>
    suspend fun subscribe(userId: UUID, appKey: String, planVersionId: UUID, client: TenantClientInfo): TenantAppView
    /** Solo el propietario con correo verificado. [immediately] false = al final del período vigente. */
    suspend fun changePlan(userId: UUID, appKey: String, planVersionId: UUID, immediately: Boolean, client: TenantClientInfo): TenantAppView
    /** [state]: valor opaco que la app generó al iniciar el login (anti login-CSRF); se devuelve tal cual en la URL. */
    suspend fun launch(userId: UUID, appKey: String, client: TenantClientInfo, state: String? = null): LaunchGrant
    /** Canje del código SSO por una app (cuenta de servicio con `app_key` = [appKey]). null = código inválido, vencido o de otra app. */
    suspend fun validateLaunch(appKey: String, code: String, client: TenantClientInfo): SsoIdentity?
}
