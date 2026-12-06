package org.stuvvion.management.adminauth.application.service

import java.time.Clock
import org.stuvvion.management.audit.api.model.AuditOutcome
import org.stuvvion.management.shared.application.port.output.TransactionRunner
import org.stuvvion.management.shared.domain.util.Uuid7
import org.stuvvion.management.adminauth.application.command.ClientInfo
import org.stuvvion.management.adminauth.application.port.output.AdminUserRepository
import org.stuvvion.management.adminauth.application.port.output.PasswordHasher
import org.stuvvion.management.adminauth.domain.model.AdminRoles
import org.stuvvion.management.adminauth.domain.model.AdminUser
import org.stuvvion.management.adminauth.domain.service.PasswordPolicy

/** Crea el primer platform-admin SOLO si no existe ningún administrador (arranque inicial). Después, las altas son por invitación. */
class FirstAdminProvisioner(
    private val users: AdminUserRepository,
    private val hasher: PasswordHasher,
    private val audit: AuthAudit,
    private val tx: TransactionRunner,
    private val clock: Clock,
) {
    /** @return true si creó la cuenta */
    suspend fun ensure(email: String, password: String): Boolean = tx.inTransaction {
        if (users.count() > 0) return@inTransaction false
        val normalized = email.trim().lowercase()
        PasswordPolicy.validate(password, normalized)
        val now = clock.instant()
        val id = Uuid7.next(now)
        users.insert(AdminUser(id, normalized, "Platform Admin", hasher.hash(password), true, AdminRoles.ALL, null, null, null, 0, null, now, null, now, now))
        audit.record("system", "admin.bootstrap", id.toString(), AuditOutcome.SUCCESS, ClientInfo(null, null, null))
        true
    }

    /** Promotes an existing active administrator to super admin (for deployments created before the role existed). Idempotent. */
    suspend fun promoteToSuperAdmin(email: String): Boolean = tx.inTransaction {
        val user = users.findByEmail(email.trim().lowercase()) ?: return@inTransaction false
        if (AdminRoles.SUPERADMIN in user.roles) return@inTransaction false
        users.update(user.copy(roles = user.roles + AdminRoles.SUPERADMIN, updatedAt = clock.instant()))
        audit.record("system", "admin.superadmin.promoted", user.id.toString(), AuditOutcome.SUCCESS, ClientInfo(null, null, null))
        true
    }
}
