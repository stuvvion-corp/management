package org.stuvvion.management.tenantauth.application.port.input

import java.util.UUID
import org.stuvvion.management.tenantauth.application.command.TenantClientInfo
import org.stuvvion.management.tenantauth.application.result.TenantTokens

interface AuthenticateTenant {
    /** null = credenciales inválidas, cuenta bloqueada/deshabilitada u organización suspendida (no se distingue). */
    suspend fun login(email: String, password: String, client: TenantClientInfo): TenantTokens?
    suspend fun refresh(refreshToken: String, client: TenantClientInfo): TenantTokens?
    suspend fun logout(userId: UUID, sessionId: UUID, client: TenantClientInfo)

    /**
     * Shared sign-in across the apps' subdomains. The browser holds ONE long-lived SSO token (HttpOnly cookie) that belongs to its own
     * session and is never rotated; each app trades it for a session of its own. Apps therefore never share a refresh token, so one
     * app rotating its token cannot trip the reuse detection of another.
     * Returns the raw SSO token, or null when the caller's session is no longer active.
     */
    suspend fun openSso(userId: UUID, sessionId: UUID, client: TenantClientInfo): String?

    /** Fresh session for the calling app from an SSO token. null = unknown, expired or revoked token, or a disabled user/organization. */
    suspend fun exchangeSso(ssoToken: String, client: TenantClientInfo): TenantTokens?

    /** Ends the SSO session (sign out of every app that relies on it). Unknown tokens are ignored. */
    suspend fun closeSso(ssoToken: String, client: TenantClientInfo)
}
