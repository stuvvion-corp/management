package org.stuvvion.management.privacy.adapter.output.persistence

import io.r2dbc.spi.Readable
import java.util.UUID
import kotlinx.coroutines.flow.toList
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitOneOrNull
import org.springframework.r2dbc.core.awaitRowsUpdated
import org.springframework.r2dbc.core.flow
import org.stuvvion.management.privacy.application.port.output.ProcessingActivityRepository
import org.stuvvion.management.privacy.domain.model.LegalBasis
import org.stuvvion.management.privacy.domain.model.ProcessingActivity

class R2dbcProcessingActivityRepository(private val db: DatabaseClient) : ProcessingActivityRepository {

    override suspend fun insert(item: ProcessingActivity) {
        db.sql(
            "INSERT INTO privacy.processing_activity (id, name, purpose, legal_basis, data_categories, data_subjects, recipients, processors, retention_period, " +
                "international_transfers, security_measures, owner, active, created_at, updated_at) VALUES (:id, :name, :purpose, :basis, :cats, :subs, :rec, :proc, :ret, :intl, :sec, :owner, :active, :cat, :uat)",
        ).bindAll(item).fetch().awaitRowsUpdated()
    }

    override suspend fun update(item: ProcessingActivity) {
        db.sql(
            "UPDATE privacy.processing_activity SET name = :name, purpose = :purpose, legal_basis = :basis, data_categories = :cats, data_subjects = :subs, " +
                "recipients = :rec, processors = :proc, retention_period = :ret, international_transfers = :intl, security_measures = :sec, owner = :owner, " +
                "active = :active, updated_at = :uat WHERE id = :id",
        ).bindAll(item).fetch().awaitRowsUpdated()
    }

    override suspend fun findById(id: UUID): ProcessingActivity? =
        db.sql("SELECT $COLUMNS FROM privacy.processing_activity WHERE id = :id")
            .bind("id", id)
            .map { r, _ -> r.toItem() }.awaitOneOrNull()

    override suspend fun list(onlyActive: Boolean): List<ProcessingActivity> =
        db.sql("SELECT $COLUMNS FROM privacy.processing_activity WHERE (NOT :onlyActive OR active) ORDER BY lower(name)")
            .bind("onlyActive", onlyActive)
            .map { r, _ -> r.toItem() }.flow().toList()

    private fun DatabaseClient.GenericExecuteSpec.bindAll(i: ProcessingActivity): DatabaseClient.GenericExecuteSpec =
        bind("id", i.id)
            .bind("name", i.name)
            .bind("purpose", i.purpose)
            .bind("basis", i.legalBasis.name)
            .bind("cats", i.dataCategories.toTypedArray())
            .bind("subs", i.dataSubjects.toTypedArray())
            .bind("rec", i.recipients.toTypedArray())
            .bind("proc", i.processors.toTypedArray())
            .bind("ret", i.retentionPeriod)
            .bindOrNull("intl", i.internationalTransfers, String::class.java)
            .bind("sec", i.securityMeasures.toTypedArray())
            .bind("owner", i.owner)
            .bind("active", i.active)
            .bind("cat", i.createdAt.utc())
            .bind("uat", i.updatedAt.utc())

    private fun Readable.toItem() = ProcessingActivity(
        get("id", UUID::class.java)!!,
        get("name", String::class.java)!!,
        get("purpose", String::class.java)!!,
        LegalBasis.valueOf(get("legal_basis", String::class.java)!!),
        get("data_categories", Array<String>::class.java)!!.toList(),
        get("data_subjects", Array<String>::class.java)!!.toList(),
        get("recipients", Array<String>::class.java)!!.toList(),
        get("processors", Array<String>::class.java)!!.toList(),
        get("retention_period", String::class.java)!!,
        get("international_transfers", String::class.java),
        get("security_measures", Array<String>::class.java)!!.toList(),
        get("owner", String::class.java)!!,
        get("active", Boolean::class.javaObjectType)!!,
        instant("created_at")!!,
        instant("updated_at")!!,
    )

    private companion object {
        const val COLUMNS = "id, name, purpose, legal_basis, data_categories, data_subjects, recipients, processors, retention_period, international_transfers, " +
            "security_measures, owner, active, created_at, updated_at"
    }
}
