package org.stuvvion.management.adminauth.adapter.output.persistence

import io.r2dbc.spi.Readable
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.flow.toList
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitOne
import org.springframework.r2dbc.core.awaitOneOrNull
import org.springframework.r2dbc.core.awaitRowsUpdated
import org.springframework.r2dbc.core.flow
import org.stuvvion.management.adminauth.application.port.output.AdminUserRepository
import org.stuvvion.management.adminauth.domain.model.AdminUser

class R2dbcAdminUserRepository(private val db: DatabaseClient) : AdminUserRepository {

    override suspend fun findByEmail(email: String): AdminUser? =
        db.sql("SELECT $COLUMNS FROM adminauth.admin_user WHERE email = :email").bind("email", email).map { r, _ -> r.toUser() }.awaitOneOrNull()

    override suspend fun findById(id: UUID): AdminUser? =
        db.sql("SELECT $COLUMNS FROM adminauth.admin_user WHERE id = :id").bind("id", id).map { r, _ -> r.toUser() }.awaitOneOrNull()

    override suspend fun insert(user: AdminUser) {
        db.sql(
            "INSERT INTO adminauth.admin_user (id, email, display_name, password_hash, enabled, roles, created_at, updated_at) " +
                    "VALUES (:id, :email, :name, :ph, :enabled, :roles, :cat, :uat)",
        )
            .bind("id", user.id).bind("email", user.email).bind("name", user.displayName)
            .bindOrNull("ph", user.passwordHash, String::class.java)
            .bind("enabled", user.enabled).bind("roles", user.roles.toTypedArray())
            .bind("cat", user.createdAt.utc()).bind("uat", user.updatedAt.utc())
            .fetch().awaitRowsUpdated()
    }

    override suspend fun update(user: AdminUser) {
        db.sql(
            "UPDATE adminauth.admin_user SET display_name = :name, password_hash = :ph, enabled = :enabled, roles = :roles, " +
                    "mfa_secret_enc = :mfa, mfa_confirmed_at = :mfac, mfa_last_step = :step, failed_attempts = :fa, locked_until = :lock, " +
                    "password_changed_at = :pca, last_login_at = :ll, updated_at = :uat WHERE id = :id",
        )
            .bind("id", user.id).bind("name", user.displayName).bindOrNull("ph", user.passwordHash, String::class.java)
            .bind("enabled", user.enabled).bind("roles", user.roles.toTypedArray())
            .bindOrNull("mfa", user.mfaSecretEnc, String::class.java)
            .bindOrNull("mfac", user.mfaConfirmedAt?.utc(), java.time.OffsetDateTime::class.java)
            .bindOrNull("step", user.mfaLastStep, Long::class.javaObjectType)
            .bind("fa", user.failedAttempts)
            .bindOrNull("lock", user.lockedUntil?.utc(), java.time.OffsetDateTime::class.java)
            .bindOrNull("pca", user.passwordChangedAt?.utc(), java.time.OffsetDateTime::class.java)
            .bindOrNull("ll", user.lastLoginAt?.utc(), java.time.OffsetDateTime::class.java)
            .bind("uat", user.updatedAt.utc())
            .fetch().awaitRowsUpdated()
    }

    override suspend fun list(limit: Int): List<AdminUser> =
        db.sql("SELECT $COLUMNS FROM adminauth.admin_user ORDER BY created_at, id LIMIT :limit").bind("limit", limit)
            .map { r, _ -> r.toUser() }.flow().toList()

    override suspend fun count(): Long =
        db.sql("SELECT count(*) AS n FROM adminauth.admin_user")
            .map { r, _ -> r.get("n", Long::class.javaObjectType)!! }
            .awaitOne()

    override suspend fun countActiveWithRole(role: String): Long =
        db.sql("SELECT count(*) AS n FROM adminauth.admin_user WHERE enabled AND :role = ANY(roles)")
            .bind("role", role)
            .map { r, _ -> r.get("n", Long::class.javaObjectType)!! }
            .awaitOne()

    override suspend fun registerFailedLogin(id: UUID, maxAttempts: Int, lockedUntil: Instant, now: Instant) {
        // One atomic statement: concurrent attempts cannot overwrite each other's increment.
        db.sql(
            "UPDATE adminauth.admin_user SET " +
                    "locked_until = CASE WHEN failed_attempts + 1 >= :max THEN :until ELSE locked_until END, " +
                    "failed_attempts = CASE WHEN failed_attempts + 1 >= :max THEN 0 ELSE failed_attempts + 1 END, " +
                    "updated_at = :now WHERE id = :id",
        ).bind("max", maxAttempts).bind("until", lockedUntil.atOffset(java.time.ZoneOffset.UTC)).bind("now", now.atOffset(java.time.ZoneOffset.UTC)).bind("id", id)
            .fetch().awaitRowsUpdated()
    }

    override suspend fun registerSuccessfulLogin(id: UUID, now: Instant) {
        db.sql("UPDATE adminauth.admin_user SET failed_attempts = 0, locked_until = NULL, last_login_at = :now, updated_at = :now WHERE id = :id")
            .bind("now", now.atOffset(java.time.ZoneOffset.UTC)).bind("id", id).fetch().awaitRowsUpdated()
    }

    private fun Readable.toUser() = AdminUser(
        id = get("id", UUID::class.java)!!,
        email = get("email", String::class.java)!!,
        displayName = get("display_name", String::class.java)!!,
        passwordHash = get("password_hash", String::class.java),
        enabled = get("enabled", Boolean::class.javaObjectType)!!,
        roles = get("roles", Array<String>::class.java)!!.toSet(),
        mfaSecretEnc = get("mfa_secret_enc", String::class.java),
        mfaConfirmedAt = instant("mfa_confirmed_at"),
        mfaLastStep = get("mfa_last_step", Long::class.javaObjectType),
        failedAttempts = get("failed_attempts", Int::class.javaObjectType)!!,
        lockedUntil = instant("locked_until"),
        passwordChangedAt = instant("password_changed_at"),
        lastLoginAt = instant("last_login_at"),
        createdAt = instant("created_at")!!,
        updatedAt = instant("updated_at")!!,
    )

    private companion object {
        const val COLUMNS = "id, email, display_name, password_hash, enabled, roles, mfa_secret_enc, mfa_confirmed_at, mfa_last_step, " +
                "failed_attempts, locked_until, password_changed_at, last_login_at, created_at, updated_at"
    }
}
