package org.stuvvion.management.tenantauth.application.service

import java.time.Clock
import java.util.UUID
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.catalog.api.ApplicationDirectory
import org.stuvvion.management.entitlements.api.TenantSubscriptionsApi
import org.stuvvion.management.organizations.api.OrganizationProvisioner
import org.stuvvion.management.shared.application.port.output.TransactionRunner
import org.stuvvion.management.shared.domain.exception.ForbiddenOperationException
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.shared.domain.exception.NotFoundException
import org.stuvvion.management.tenantauth.application.command.TenantClientInfo
import org.stuvvion.management.tenantauth.application.port.input.TenantAppAccess
import org.stuvvion.management.tenantauth.application.port.output.TenantTokenRepository
import org.stuvvion.management.tenantauth.application.port.output.TenantUserRepository
import org.stuvvion.management.tenantauth.application.result.LaunchGrant
import org.stuvvion.management.tenantauth.application.result.SsoIdentity
import org.stuvvion.management.tenantauth.application.result.TenantAppView
import org.stuvvion.management.tenantauth.domain.model.TenantRole
import org.stuvvion.management.tenantauth.domain.model.TenantTokenPurpose
import org.stuvvion.management.tenantauth.domain.model.TenantUser
import org.stuvvion.management.tenantauth.domain.service.TenantOpaqueTokens

/**
 * Panel del cliente → apps. Cada aplicación (StuvGraph, StuvCommerce…) se contrata y se abre POR SEPARADO: una suscripción por
 * (organización, appKey) y un código SSO ligado a UNA app. Management es la única autoridad de identidad, plan y pago.
 */
class TenantAppAccessService(
    private val users: TenantUserRepository,
    private val tokens: TenantTokenRepository,
    private val applications: ApplicationDirectory,
    private val subscriptions: TenantSubscriptionsApi,
    private val organizations: OrganizationProvisioner,
    private val audit: TenantAuditor,
    private val tx: TransactionRunner,
    private val clock: Clock,
    private val settings: TenantAuthSettings,
) : TenantAppAccess {

    override suspend fun apps(userId: UUID): List<TenantAppView> {
        val user = activeUser(userId)
        val live = subscriptions.listLive(user.organizationId).associateBy { it.appKey }
        return applications.listActive().map { app ->
            val sub = live[app.appKey]
            TenantAppView(app.appKey, app.name, app.kind, sub, launchable = user.emailVerified && sub?.grantsAccess == true && app.appKey in settings.appLaunchUrls)
        }
    }

    override suspend fun subscribe(userId: UUID, appKey: String, planVersionId: UUID, client: TenantClientInfo): TenantAppView {
        val user = activeUser(userId)
        if (user.role != TenantRole.OWNER) throw ForbiddenOperationException("only the owner can subscribe")
        if (!user.emailVerified) throw ForbiddenOperationException("verify your email first")
        val app = applications.listActive().firstOrNull { it.appKey == appKey } ?: throw NotFoundException("application")
        val sub = subscriptions.subscribe(
            user.organizationId, appKey, planVersionId, settings.selfServiceTrialDays, "tenant-user:${user.id}", client.correlationId,
        )
        audit.record(user.id, user.organizationId, "tenant.subscribe", AuditOutcome.SUCCESS, client, mapOf("appKey" to appKey, "planVersionId" to planVersionId.toString()))
        return TenantAppView(app.appKey, app.name, app.kind, sub, launchable = sub.grantsAccess && appKey in settings.appLaunchUrls)
    }

    override suspend fun changePlan(userId: UUID, appKey: String, planVersionId: UUID, immediately: Boolean, client: TenantClientInfo): TenantAppView {
        val user = activeUser(userId)
        if (user.role != TenantRole.OWNER) throw ForbiddenOperationException("only the owner can change the plan")
        if (!user.emailVerified) throw ForbiddenOperationException("verify your email first")
        val app = applications.listActive().firstOrNull { it.appKey == appKey } ?: throw NotFoundException("application")
        val sub = subscriptions.changePlan(user.organizationId, appKey, planVersionId, immediately, "tenant-user:${user.id}", client.correlationId)
        audit.record(user.id, user.organizationId, "tenant.change_plan", AuditOutcome.SUCCESS, client, mapOf("appKey" to appKey, "planVersionId" to planVersionId.toString(), "immediately" to immediately.toString()))
        return TenantAppView(app.appKey, app.name, app.kind, sub, launchable = sub.grantsAccess && appKey in settings.appLaunchUrls)
    }

    override suspend fun launch(userId: UUID, appKey: String, client: TenantClientInfo, state: String?): LaunchGrant {
        if (state != null && !STATE.matches(state)) throw InvalidInputException("invalid state")
        val user = activeUser(userId)
        if (!user.emailVerified) throw ForbiddenOperationException("verify your email first")
        val baseUrl = settings.appLaunchUrls[appKey] ?: throw NotFoundException("application")
        val sub = subscriptions.findLive(user.organizationId, appKey)
        if (sub == null || !sub.grantsAccess) throw ForbiddenOperationException("no active subscription for that application")
        val now = clock.instant()
        val code = TenantOpaqueTokens.newToken()
        tx.inTransaction {
            tokens.invalidateAll(user.id, TenantTokenPurpose.APP_LAUNCH)
            tokens.insert(user.id, TenantTokenPurpose.APP_LAUNCH, appKey, TenantOpaqueTokens.hash(code), now.plus(settings.launchCodeTtl), now)
            audit.record(user.id, user.organizationId, "tenant.sso.launch", AuditOutcome.SUCCESS, client, mapOf("appKey" to appKey))
        }
        val separator = if (baseUrl.contains('?')) '&' else '?'
        return LaunchGrant("$baseUrl${separator}code=$code" + (state?.let { "&state=$it" } ?: ""), settings.launchCodeTtl.seconds)
    }

    override suspend fun validateLaunch(appKey: String, code: String, client: TenantClientInfo): SsoIdentity? = tx.inTransaction {
        val now = clock.instant()
        val (userId, tokenApp) = tokens.consumeLaunch(TenantOpaqueTokens.hash(code), now) ?: return@inTransaction null
        if (tokenApp != appKey) {
            audit.record(userId, null, "tenant.sso.validate", AuditOutcome.DENIED, client, mapOf("reason" to "wrong_app", "appKey" to appKey))
            return@inTransaction null
        }
        val user = users.findById(userId)?.takeIf { it.enabled && it.emailVerified } ?: return@inTransaction null
        val org = organizations.find(user.organizationId)?.takeIf { it.active } ?: return@inTransaction null
        val sub = subscriptions.findLive(org.id, appKey)?.takeIf { it.grantsAccess } ?: return@inTransaction null
        audit.record(user.id, org.id, "tenant.sso.validate", AuditOutcome.SUCCESS, client, mapOf("appKey" to appKey))
        SsoIdentity(user.id, user.email, user.displayName, user.role.name, user.emailVerified, org.id, org.slug, org.name, appKey, sub.status, sub.planVersionId)
    }

    private suspend fun activeUser(userId: UUID): TenantUser =
        users.findById(userId)?.takeIf { it.enabled } ?: throw NotFoundException("user")

    private companion object {
        val STATE = Regex("^[A-Za-z0-9_-]{8,128}$")
    }
}
