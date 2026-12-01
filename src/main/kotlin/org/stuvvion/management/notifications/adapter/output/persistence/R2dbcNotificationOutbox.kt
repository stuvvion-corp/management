package org.stuvvion.management.notifications.adapter.output.persistence

import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.flow.toList
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitRowsUpdated
import org.springframework.r2dbc.core.flow
import org.stuvvion.management.notifications.application.port.output.NotificationOutbox
import org.stuvvion.management.notifications.domain.model.DevicePlatform
import org.stuvvion.management.notifications.domain.model.PendingNotification

class R2dbcNotificationOutbox(private val db: DatabaseClient) : NotificationOutbox {

    private val mapSerializer = MapSerializer(String.serializer(), String.serializer())

    override suspend fun enqueueForSeverity(severity: Int, title: String, body: String, data: Map<String, String>, now: Instant): Long =
        db.sql(ENQUEUE)
            .bind("title", title).bind("body", body).bind("data", Json.encodeToString(mapSerializer, data))
            .bind("sev", severity).bind("now", now.atOffset(ZoneOffset.UTC))
            .fetch().awaitRowsUpdated()

    override suspend fun claimDue(now: Instant, limit: Int, leaseUntil: Instant): List<PendingNotification> =
        db.sql(CLAIM).bind("now", now.atOffset(ZoneOffset.UTC)).bind("limit", limit).bind("lease", leaseUntil.atOffset(ZoneOffset.UTC))
            .map { row, _ ->
                PendingNotification(
                    id = row.get("id", UUID::class.java)!!,
                    deviceId = row.get("device_id", UUID::class.java)!!,
                    platform = DevicePlatform.valueOf(row.get("platform", String::class.java)!!),
                    token = row.get("token", String::class.java)!!,
                    title = row.get("title", String::class.java)!!,
                    body = row.get("body", String::class.java)!!,
                    data = Json.decodeFromString(mapSerializer, row.get("data", String::class.java)!!),
                    attempts = row.get("attempts", Int::class.javaObjectType) ?: 1,
                )
            }.flow().toList()

    override suspend fun markSent(id: UUID, now: Instant) {
        db.sql("UPDATE notifications.outbox SET status = 'SENT', sent_at = :now, last_error = NULL WHERE id = :id")
            .bind("id", id).bind("now", now.atOffset(ZoneOffset.UTC)).fetch().awaitRowsUpdated()
    }

    override suspend fun markRetry(id: UUID, nextAttemptAt: Instant, error: String) {
        db.sql("UPDATE notifications.outbox SET status = 'PENDING', next_attempt_at = :next, last_error = :err WHERE id = :id")
            .bind("id", id).bind("next", nextAttemptAt.atOffset(ZoneOffset.UTC)).bind("err", error).fetch().awaitRowsUpdated()
    }

    override suspend fun markDead(id: UUID, error: String) {
        db.sql("UPDATE notifications.outbox SET status = 'DEAD', last_error = :err WHERE id = :id").bind("id", id).bind("err", error)
            .fetch().awaitRowsUpdated()
    }

    override suspend fun purge(sentBefore: Instant, deadBefore: Instant): Long =
        db.sql("DELETE FROM notifications.outbox WHERE (status = 'SENT' AND created_at < :sent) OR (status = 'DEAD' AND created_at < :dead)")
            .bind("sent", sentBefore.atOffset(ZoneOffset.UTC)).bind("dead", deadBefore.atOffset(ZoneOffset.UTC)).fetch().awaitRowsUpdated()

    private companion object {
        const val ENQUEUE = "INSERT INTO notifications.outbox (id, device_id, title, body, data, severity, status, attempts, next_attempt_at, created_at) " +
            "SELECT gen_random_uuid(), d.id, :title, :body, CAST(:data AS jsonb), CAST(:sev AS smallint), 'PENDING', 0, :now, :now " +
            "FROM notifications.device d WHERE d.enabled AND d.min_severity >= CAST(:sev AS smallint)"
        const val CLAIM = "UPDATE notifications.outbox o SET status = 'SENDING', attempts = o.attempts + 1, next_attempt_at = :lease " +
            "FROM (SELECT id FROM notifications.outbox WHERE status IN ('PENDING','SENDING') AND next_attempt_at <= :now " +
            "ORDER BY next_attempt_at LIMIT :limit FOR UPDATE SKIP LOCKED) due, notifications.device d " +
            "WHERE o.id = due.id AND d.id = o.device_id " +
            "RETURNING o.id, o.device_id, o.title, o.body, o.data::text AS data, o.attempts, d.token, d.platform"
    }
}
