package org.stuvvion.management.privacy.adapter.output.persistence

import io.r2dbc.spi.Readable
import java.time.OffsetDateTime
import java.util.UUID
import kotlinx.coroutines.flow.toList
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitOneOrNull
import org.springframework.r2dbc.core.awaitRowsUpdated
import org.springframework.r2dbc.core.flow
import org.stuvvion.management.privacy.application.port.output.DataSubjectRequestRepository
import org.stuvvion.management.privacy.domain.model.DataSubjectRequest
import org.stuvvion.management.privacy.domain.model.RequestStatus
import org.stuvvion.management.privacy.domain.model.RequestType

class R2dbcDataSubjectRequestRepository(private val db: DatabaseClient) : DataSubjectRequestRepository {

    override suspend fun insert(item: DataSubjectRequest) {
        db.sql(
            "INSERT INTO privacy.subject_request (id, type, status, subject_contact, organization_id, description, received_at, due_at, completed_at, resolution, handled_by, updated_at) " +
                "VALUES (:id, :type, :status, :contact, :org, :desc, :rat, :due, :cat, :res, :by, :uat)",
        ).bindAll(item).fetch().awaitRowsUpdated()
    }

    override suspend fun update(item: DataSubjectRequest) {
        db.sql("UPDATE privacy.subject_request SET status = :status, completed_at = :cat, resolution = :res, handled_by = :by, updated_at = :uat WHERE id = :id")
            .bind("id", item.id).bind("status", item.status.name)
            .bindOrNull("cat", item.completedAt?.utc(), OffsetDateTime::class.java).bindOrNull("res", item.resolution, String::class.java)
            .bindOrNull("by", item.handledBy, String::class.java).bind("uat", item.updatedAt.utc()).fetch().awaitRowsUpdated()
    }

    override suspend fun findById(id: UUID): DataSubjectRequest? =
        db.sql("SELECT $COLUMNS FROM privacy.subject_request WHERE id = :id").bind("id", id).map { r, _ -> r.toItem() }.awaitOneOrNull()

    override suspend fun list(status: RequestStatus?, limit: Int): List<DataSubjectRequest> =
        db.sql("SELECT $COLUMNS FROM privacy.subject_request WHERE (CAST(:status AS text) IS NULL OR status = CAST(:status AS text)) ORDER BY received_at DESC, id DESC LIMIT :limit")
            .bindOrNull("status", status?.name, String::class.java).bind("limit", limit).map { r, _ -> r.toItem() }.flow().toList()

    private fun DatabaseClient.GenericExecuteSpec.bindAll(i: DataSubjectRequest): DatabaseClient.GenericExecuteSpec =
        bind("id", i.id).bind("type", i.type.name).bind("status", i.status.name).bind("contact", i.subjectContact)
            .bindOrNull("org", i.organizationId, UUID::class.java).bind("desc", i.description).bind("rat", i.receivedAt.utc()).bind("due", i.dueAt.utc())
            .bindOrNull("cat", i.completedAt?.utc(), OffsetDateTime::class.java).bindOrNull("res", i.resolution, String::class.java)
            .bindOrNull("by", i.handledBy, String::class.java).bind("uat", i.updatedAt.utc())

    private fun Readable.toItem() = DataSubjectRequest(
        get("id", UUID::class.java)!!, RequestType.valueOf(get("type", String::class.java)!!), RequestStatus.valueOf(get("status", String::class.java)!!),
        get("subject_contact", String::class.java)!!, get("organization_id", UUID::class.java), get("description", String::class.java)!!,
        instant("received_at")!!, instant("due_at")!!, instant("completed_at"), get("resolution", String::class.java), get("handled_by", String::class.java), instant("updated_at")!!,
    )

    private companion object {
        const val COLUMNS = "id, type, status, subject_contact, organization_id, description, received_at, due_at, completed_at, resolution, handled_by, updated_at"
    }
}
