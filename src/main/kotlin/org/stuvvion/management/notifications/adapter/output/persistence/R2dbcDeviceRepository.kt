package org.stuvvion.management.notifications.adapter.output.persistence

import io.r2dbc.spi.Readable
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.flow.toList
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitOneOrNull
import org.springframework.r2dbc.core.awaitRowsUpdated
import org.springframework.r2dbc.core.awaitSingle
import org.springframework.r2dbc.core.flow
import org.stuvvion.management.notifications.application.port.output.DeviceRepository
import org.stuvvion.management.notifications.domain.model.DevicePlatform
import org.stuvvion.management.notifications.domain.model.PushDevice

class R2dbcDeviceRepository(private val db: DatabaseClient) : DeviceRepository {

    override suspend fun upsertByToken(device: PushDevice): PushDevice {
        var spec = db.sql(UPSERT)
            .bind("id", device.id).bind("user", device.userId).bind("platform", device.platform.name).bind("token", device.token)
            .bind("sev", device.minSeverity).bind("now", device.createdAt.atOffset(ZoneOffset.UTC))
        spec = device.label?.let { spec.bind("label", it) } ?: spec.bindNull("label", String::class.java)
        return spec.map { row, _ -> row.toDevice() }.awaitSingle()
    }

    override suspend fun listByUser(userId: String): List<PushDevice> =
        db.sql("SELECT $COLUMNS FROM notifications.device WHERE user_id = :user ORDER BY created_at DESC, id DESC")
            .bind("user", userId).map { row, _ -> row.toDevice() }.flow().toList()

    override suspend fun countByUser(userId: String): Int =
        db.sql("SELECT count(*) AS n FROM notifications.device WHERE user_id = :user").bind("user", userId)
            .map { row -> (row.get("n", Long::class.javaObjectType) ?: 0L).toInt() }.awaitSingle()

    override suspend fun deleteOwned(id: UUID, userId: String): Boolean =
        db.sql("DELETE FROM notifications.device WHERE id = :id AND user_id = :user").bind("id", id).bind("user", userId)
            .fetch().awaitRowsUpdated() > 0

    override suspend fun disable(id: UUID) {
        db.sql("UPDATE notifications.device SET enabled = false, updated_at = now() WHERE id = :id").bind("id", id).fetch().awaitRowsUpdated()
    }

    private fun Readable.toDevice() = PushDevice(
        id = get("id", UUID::class.java)!!,
        userId = get("user_id", String::class.java)!!,
        platform = DevicePlatform.valueOf(get("platform", String::class.java)!!),
        token = get("token", String::class.java)!!,
        label = get("label", String::class.java),
        minSeverity = (get("min_severity", Int::class.javaObjectType) ?: 2),
        enabled = get("enabled", Boolean::class.javaObjectType) ?: true,
        createdAt = get("created_at", OffsetDateTime::class.java)!!.toInstant(),
        updatedAt = get("updated_at", OffsetDateTime::class.java)!!.toInstant(),
        lastSeenAt = get("last_seen_at", OffsetDateTime::class.java)!!.toInstant(),
    )

    private companion object {
        const val COLUMNS = "id, user_id, platform, token, label, min_severity, enabled, created_at, updated_at, last_seen_at"
        const val UPSERT = "INSERT INTO notifications.device (id, user_id, platform, token, label, min_severity, enabled, created_at, updated_at, last_seen_at) " +
            "VALUES (:id, :user, :platform, :token, :label, CAST(:sev AS smallint), true, :now, :now, :now) " +
            "ON CONFLICT (token) DO UPDATE SET user_id = EXCLUDED.user_id, platform = EXCLUDED.platform, label = EXCLUDED.label, " +
            "min_severity = EXCLUDED.min_severity, enabled = true, updated_at = EXCLUDED.updated_at, last_seen_at = EXCLUDED.last_seen_at " +
            "RETURNING $COLUMNS"
    }
}
