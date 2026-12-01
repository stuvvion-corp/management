package org.stuvvion.management.privacy.adapter.output.persistence

import io.r2dbc.spi.Readable
import java.time.OffsetDateTime
import java.util.UUID
import kotlinx.coroutines.flow.toList
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitOneOrNull
import org.springframework.r2dbc.core.awaitRowsUpdated
import org.springframework.r2dbc.core.flow
import org.stuvvion.management.privacy.application.port.output.BreachIncidentRepository
import org.stuvvion.management.privacy.domain.model.BreachIncident
import org.stuvvion.management.privacy.domain.model.BreachSeverity
import org.stuvvion.management.privacy.domain.model.BreachStatus

class R2dbcBreachIncidentRepository(private val db: DatabaseClient) : BreachIncidentRepository {

    override suspend fun insert(item: BreachIncident) {
        db.sql(
            "INSERT INTO privacy.breach (id, title, description, severity, status, detected_at, data_categories, affected_subjects_estimate, authority_notification_due_at, " +
                "authority_notified_at, subjects_notified_at, containment, root_cause, reported_by, updated_at) VALUES (:id, :title, :desc, :sev, :status, :det, :cats, :est, :due, :an, :sn, :cont, :root, :by, :uat)",
        ).bind("id", item.id).bind("title", item.title).bind("desc", item.description).bind("sev", item.severity.name).bind("status", item.status.name)
            .bind("det", item.detectedAt.utc())
            .bind("cats", item.dataCategories.toTypedArray())
            .bindOrNull("est", item.affectedSubjectsEstimate, Int::class.javaObjectType)
            .bind("due", item.authorityNotificationDueAt.utc())
            .bindOrNull("an", item.authorityNotifiedAt?.utc(), OffsetDateTime::class.java)
            .bindOrNull("sn", item.subjectsNotifiedAt?.utc(), OffsetDateTime::class.java)
            .bindOrNull("cont", item.containment, String::class.java)
            .bindOrNull("root", item.rootCause, String::class.java)
            .bind("by", item.reportedBy)
            .bind("uat", item.updatedAt.utc()).fetch().awaitRowsUpdated()
    }

    override suspend fun update(item: BreachIncident) {
        db.sql("UPDATE privacy.breach SET status = :status, authority_notified_at = :an, subjects_notified_at = :sn, containment = :cont, root_cause = :root, updated_at = :uat WHERE id = :id")
            .bind("id", item.id)
            .bind("status", item.status.name)
            .bindOrNull("an", item.authorityNotifiedAt?.utc(), OffsetDateTime::class.java)
            .bindOrNull("sn", item.subjectsNotifiedAt?.utc(), OffsetDateTime::class.java)
            .bindOrNull("cont", item.containment, String::class.java)
            .bindOrNull("root", item.rootCause, String::class.java)
            .bind("uat", item.updatedAt.utc()).fetch().awaitRowsUpdated()
    }

    override suspend fun findById(id: UUID): BreachIncident? =
        db.sql("SELECT $COLUMNS FROM privacy.breach WHERE id = :id").bind("id", id).map { r, _ -> r.toItem() }.awaitOneOrNull()

    override suspend fun list(limit: Int): List<BreachIncident> =
        db.sql("SELECT $COLUMNS FROM privacy.breach ORDER BY detected_at DESC, id DESC LIMIT :limit").bind("limit", limit).map { r, _ -> r.toItem() }.flow().toList()

    private fun Readable.toItem() = BreachIncident(
        get("id", UUID::class.java)!!,
        get("title", String::class.java)!!,
        get("description", String::class.java)!!,
        BreachSeverity.valueOf(get("severity", String::class.java)!!),
        BreachStatus.valueOf(get("status", String::class.java)!!),
        instant("detected_at")!!,
        get("data_categories", Array<String>::class.java)!!.toList(),
        get("affected_subjects_estimate", Int::class.javaObjectType),
        instant("authority_notification_due_at")!!,
        instant("authority_notified_at"),
        instant("subjects_notified_at"),
        get("containment", String::class.java),
        get("root_cause", String::class.java),
        get("reported_by", String::class.java)!!,
        instant("updated_at")!!,
    )

    private companion object {
        const val COLUMNS = "id, title, description, severity, status, detected_at, data_categories, affected_subjects_estimate, authority_notification_due_at, " +
            "authority_notified_at, subjects_notified_at, containment, root_cause, reported_by, updated_at"
    }
}
