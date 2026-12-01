package org.stuvvion.management.organizations.adapter.output.persistence

import io.r2dbc.spi.Readable
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.flow.toList
import org.springframework.dao.DuplicateKeyException
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitOneOrNull
import org.springframework.r2dbc.core.awaitRowsUpdated
import org.springframework.r2dbc.core.flow
import org.stuvvion.management.organizations.application.port.output.OrganizationReader
import org.stuvvion.management.organizations.application.port.output.OrganizationRepository
import org.stuvvion.management.organizations.application.query.ListOrganizationsQuery
import org.stuvvion.management.organizations.domain.model.Organization
import org.stuvvion.management.organizations.domain.model.OrganizationStatus
import org.stuvvion.management.organizations.domain.model.Slug
import org.stuvvion.management.shared.domain.exception.ConflictException

class R2dbcOrganizationRepository(private val db: DatabaseClient) : OrganizationRepository, OrganizationReader {

    override suspend fun findById(id: UUID): Organization? =
        db.sql(FIND_BY_ID)
            .bind("id", id)
            .map { row, _ -> row.toOrganization() }
            .awaitOneOrNull()

    override suspend fun insert(organization: Organization): Organization {
        try {
            db.sql(INSERT)
                .bind("id", organization.id)
                .bind("slug", organization.slug.value)
                .bind("name", organization.name)
                .bind("status", organization.status.name)
                .bind("createdAt", organization.createdAt.atOffset(ZoneOffset.UTC))
                .bind("updatedAt", organization.updatedAt.atOffset(ZoneOffset.UTC))
                .fetch()
                .awaitRowsUpdated()
        } catch (e: DuplicateKeyException) {
            throw ConflictException("slug already in use")
        }
        return organization
    }

    override suspend fun updateStatus(
        id: UUID,
        status: OrganizationStatus,
        expectedVersion: Long,
        now: Instant,
    ): Organization? =
        db.sql(UPDATE_STATUS)
            .bind("id", id)
            .bind("status", status.name)
            .bind("now", now.atOffset(ZoneOffset.UTC))
            .bind("expected", expectedVersion)
            .map { row, _ -> row.toOrganization() }
            .awaitOneOrNull()

    override suspend fun list(query: ListOrganizationsQuery): List<Organization> {
        val spec = when {
            query.status != null && query.cursor != null ->
                db.sql(LIST_STATUS_AFTER)
                    .bind("status", query.status.name)
                    .bind("at", query.cursor.createdAt.atOffset(ZoneOffset.UTC))
                    .bind("cid", query.cursor.id)

            query.status != null ->
                db.sql(LIST_STATUS_FIRST)
                    .bind("status", query.status.name)

            query.cursor != null ->
                db.sql(LIST_AFTER)
                    .bind("at", query.cursor.createdAt.atOffset(ZoneOffset.UTC))
                    .bind("cid", query.cursor.id)

            else -> db.sql(LIST_FIRST)
        }

        return spec.bind("limit", query.limit)
            .map { row, _ -> row.toOrganization() }
            .flow()
            .toList()
    }

    override suspend fun evict(id: UUID) = Unit

    private fun Readable.toOrganization() = Organization(
        id = get("id", UUID::class.java)!!,
        slug = Slug.fromTrusted(get("slug", String::class.java)!!),
        name = get("name", String::class.java)!!,
        status = OrganizationStatus.valueOf(get("status", String::class.java)!!),
        createdAt = get("created_at", OffsetDateTime::class.java)!!.toInstant(),
        updatedAt = get("updated_at", OffsetDateTime::class.java)!!.toInstant(),
        version = get("version", Long::class.javaObjectType)!!,
    )

    private companion object {
        const val COLUMNS = """
            id, slug, name, status, created_at, updated_at, version
        """

        const val FIND_BY_ID = """
            SELECT $COLUMNS
            FROM organizations.organization
            WHERE id = :id
        """

        const val INSERT = """
            INSERT INTO organizations.organization (
                id, slug, name, status, created_at, updated_at
            )
            VALUES (
                :id, :slug, :name, :status, :createdAt, :updatedAt
            )
        """

        const val UPDATE_STATUS = """
            UPDATE organizations.organization
            SET status = :status,
                updated_at = :now,
                version = version + 1
            WHERE id = :id AND version = :expected
            RETURNING $COLUMNS
        """

        const val LIST_FIRST = """
            SELECT $COLUMNS
            FROM organizations.organization
            ORDER BY created_at DESC, id DESC
            LIMIT :limit
        """

        const val LIST_AFTER = """
            SELECT $COLUMNS
            FROM organizations.organization
            WHERE (created_at, id) < (:at, :cid)
            ORDER BY created_at DESC, id DESC
            LIMIT :limit
        """

        const val LIST_STATUS_FIRST = """
            SELECT $COLUMNS
            FROM organizations.organization
            WHERE status = :status
            ORDER BY created_at DESC, id DESC
            LIMIT :limit
        """

        const val LIST_STATUS_AFTER = """
            SELECT $COLUMNS
            FROM organizations.organization
            WHERE status = :status
              AND (created_at, id) < (:at, :cid)
            ORDER BY created_at DESC, id DESC
            LIMIT :limit
        """
    }
}