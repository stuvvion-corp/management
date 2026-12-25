package org.stuvvion.management.tenantauth.adapter.output.persistence

import io.r2dbc.spi.Readable
import java.time.Instant
import java.time.OffsetDateTime
import java.util.UUID
import kotlinx.coroutines.flow.toList
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitOneOrNull
import org.springframework.r2dbc.core.awaitRowsUpdated
import org.springframework.r2dbc.core.flow
import org.stuvvion.management.tenantauth.application.port.output.TenantUserRepository
import org.stuvvion.management.tenantauth.domain.model.TenantRole
import org.stuvvion.management.tenantauth.domain.model.TenantUser

class R2dbcTenantUserRepository(private val db: DatabaseClient) : TenantUserRepository {

    override suspend fun findByEmail(email: String): TenantUser? =
        db.sql("SELECT $COLUMNS FROM tenantauth.tenant_user WHERE email = :email")
            .bind("email", email)
            .map { r, _ -> r.toUser() }.awaitOneOrNull()

    override suspend fun findById(id: UUID): TenantUser? =
        db.sql("SELECT $COLUMNS FROM tenantauth.tenant_user WHERE id = :id")
            .bind("id", id)
            .map { r, _ -> r.toUser() }.awaitOneOrNull()

    override suspend fun insert(user: TenantUser) {
        db.sql(
            "INSERT INTO tenantauth.tenant_user (id, organization_id, email, display_name, password_hash, role, enabled, email_verified_at, " +
                    "terms_accepted_at, password_changed_at, created_at, updated_at) " +
                    "VALUES (:id, :org, :email, :name, :ph, :role, :enabled, :ev, :terms, :pca, :cat, :uat)",
        )
            .bind("id", user.id)
            .bind("org", user.organizationId)
            .bind("email", user.email)
            .bind("name", user.displayName)
            .bindOrNull("ph", user.passwordHash, String::class.java)
            .bind("role", user.role.name)
            .bind("enabled", user.enabled)
            .bindOrNull("ev", user.emailVerifiedAt?.utc(), OffsetDateTime::class.java)
            .bindOrNull("terms", user.termsAcceptedAt?.utc(), OffsetDateTime::class.java)
            .bindOrNull("pca", user.passwordChangedAt?.utc(), OffsetDateTime::class.java)
            .bind("cat", user.createdAt.utc()).bind("uat", user.updatedAt.utc())
            .fetch().awaitRowsUpdated()
    }

    override suspend fun update(user: TenantUser) {
        db.sql(
            "UPDATE tenantauth.tenant_user SET email = :email, display_name = :name, password_hash = :ph, role = :role, enabled = :enabled, " +
                    "email_verified_at = :ev, failed_attempts = :fa, locked_until = :lock, password_changed_at = :pca, last_login_at = :ll, " +
                    "updated_at = :uat WHERE id = :id",
        )
            .bind("id", user.id)
            .bind("name", user.displayName)
            .bind("email", user.email)
            .bindOrNull("ph", user.passwordHash, String::class.java)
            .bind("role", user.role.name).bind("enabled", user.enabled)
            .bindOrNull("ev", user.emailVerifiedAt?.utc(), OffsetDateTime::class.java)
            .bind("fa", user.failedAttempts)
            .bindOrNull("lock", user.lockedUntil?.utc(), OffsetDateTime::class.java)
            .bindOrNull("pca", user.passwordChangedAt?.utc(), OffsetDateTime::class.java)
            .bindOrNull("ll", user.lastLoginAt?.utc(), OffsetDateTime::class.java)
            .bind("uat", user.updatedAt.utc())
            .fetch().awaitRowsUpdated()
    }

    override suspend fun listByOrganization(organizationId: UUID, limit: Int): List<TenantUser> =
        db.sql("SELECT $COLUMNS FROM tenantauth.tenant_user WHERE organization_id = :org ORDER BY created_at, id LIMIT :limit")
            .bind("org", organizationId)
            .bind("limit", limit)
            .map { r, _ -> r.toUser() }.flow().toList()

    override suspend fun registerFailedLogin(id: UUID, maxAttempts: Int, lockedUntil: Instant, now: Instant) {
        // One atomic statement: concurrent attempts cannot overwrite each other's increment.
        db.sql(
            "UPDATE tenantauth.tenant_user SET " +
                    "locked_until = CASE WHEN failed_attempts + 1 >= :max THEN :until ELSE locked_until END, " +
                    "failed_attempts = CASE WHEN failed_attempts + 1 >= :max THEN 0 ELSE failed_attempts + 1 END, " +
                    "updated_at = :now WHERE id = :id",
        )
            .bind("max", maxAttempts)
            .bind("until", lockedUntil.utc())
            .bind("now", now.utc())
            .bind("id", id)
            .fetch().awaitRowsUpdated()
    }

    override suspend fun registerSuccessfulLogin(id: UUID, now: Instant) {
        db.sql(
            "UPDATE tenantauth.tenant_user SET failed_attempts = 0, locked_until = NULL, " +
                    "last_login_at = :now, updated_at = :now WHERE id = :id",
        )
            .bind("now", now.utc())
            .bind("id", id)
            .fetch().awaitRowsUpdated()
    }

    private fun Readable.toUser() = TenantUser(
        id = get("id", UUID::class.java)!!,
        organizationId = get("organization_id", UUID::class.java)!!,
        email = get("email", String::class.java)!!,
        displayName = get("display_name", String::class.java)!!,
        passwordHash = get("password_hash", String::class.java),
        role = TenantRole.valueOf(get("role", String::class.java)!!),
        enabled = get("enabled", Boolean::class.javaObjectType)!!,
        emailVerifiedAt = instant("email_verified_at"),
        termsAcceptedAt = instant("terms_accepted_at"),
        failedAttempts = get("failed_attempts", Int::class.javaObjectType)!!,
        lockedUntil = instant("locked_until"),
        passwordChangedAt = instant("password_changed_at"),
        lastLoginAt = instant("last_login_at"),
        createdAt = instant("created_at")!!,
        updatedAt = instant("updated_at")!!,
    )

    private companion object {
        const val COLUMNS = "id, organization_id, email, display_name, password_hash, role, enabled, email_verified_at, terms_accepted_at, " +
                "failed_attempts, locked_until, password_changed_at, last_login_at, created_at, updated_at"
    }
}
