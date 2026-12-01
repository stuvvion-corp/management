package org.stuvvion.management.integrations.adapter.output.persistence

import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.flow.toList
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitRowsUpdated
import org.springframework.r2dbc.core.flow
import org.stuvvion.management.integrations.application.port.output.InstallEventStore
import org.stuvvion.management.integrations.domain.model.InstallEvent
import org.stuvvion.management.integrations.domain.model.InstallEventType

class R2dbcInstallEventStore(private val db: DatabaseClient) : InstallEventStore {

    override suspend fun append(id: UUID, installId: UUID, type: InstallEventType, now: Instant) {
        db.sql("INSERT INTO integrations.install_event (id, install_id, organization_id, app_key, integration_key, type, created_at) " +
            "SELECT :id, i.id, i.organization_id, i.app_key, g.integration_key, :type, :now FROM integrations.integration_install i " +
            "JOIN integrations.integration g ON g.id = i.integration_id WHERE i.id = :iid")
            .bind("id", id).bind("iid", installId).bind("type", type.name).bind("now", now.atOffset(ZoneOffset.UTC))
            .fetch().awaitRowsUpdated()
    }

    override suspend fun listForApp(appKey: String, after: Instant?, afterId: UUID?, limit: Int): List<InstallEvent> {
        val sql = SELECT + (if (after != null && afterId != null) " AND (created_at, id) > (:at, :cid)" else "") + " ORDER BY created_at, id LIMIT :limit"
        var spec = db.sql(sql).bind("app", appKey)
        if (after != null && afterId != null) spec = spec.bind("at", after.atOffset(ZoneOffset.UTC)).bind("cid", afterId)
        return spec.bind("limit", limit).map { row, _ ->
            InstallEvent(
                row.get("id", UUID::class.java)!!, row.get("install_id", UUID::class.java)!!, row.get("organization_id", UUID::class.java)!!,
                row.get("app_key", String::class.java)!!, row.get("integration_key", String::class.java)!!,
                InstallEventType.valueOf(row.get("type", String::class.java)!!), row.get("created_at", OffsetDateTime::class.java)!!.toInstant(),
            )
        }.flow().toList()
    }

    private companion object {
        const val SELECT = "SELECT id, install_id, organization_id, app_key, integration_key, type, created_at FROM integrations.install_event WHERE app_key = :app"
    }
}
