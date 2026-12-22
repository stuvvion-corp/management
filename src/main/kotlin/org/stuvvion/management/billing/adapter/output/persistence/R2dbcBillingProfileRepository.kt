package org.stuvvion.management.billing.adapter.output.persistence

import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitOneOrNull
import org.springframework.r2dbc.core.awaitRowsUpdated
import org.stuvvion.management.billing.application.port.output.BillingProfileRepository
import org.stuvvion.management.billing.domain.model.BillingProfile
import org.stuvvion.management.billing.domain.model.TaxBuyer
import org.stuvvion.management.billing.domain.model.TaxIdType

class R2dbcBillingProfileRepository(private val db: DatabaseClient) : BillingProfileRepository {
    override suspend fun find(organizationId: UUID): BillingProfile? = db.sql(FIND).bind("org", organizationId).map { r, _ ->
        BillingProfile(
            r.get("organization_id", UUID::class.java)!!,
            TaxBuyer(TaxIdType.valueOf(r.get("id_type", String::class.java)!!), r.get("id_number", String::class.java)!!,
                r.get("legal_name", String::class.java)!!, r.get("address", String::class.java)!!, r.get("email", String::class.java)!!),
            r.get("updated_by", String::class.java)!!,
            r.get("updated_at", OffsetDateTime::class.java)!!.toInstant(),
        )
    }.awaitOneOrNull()

    override suspend fun save(profile: BillingProfile) {
        db.sql(UPSERT)
            .bind("org", profile.organizationId).bind("type", profile.buyer.idType.name).bind("number", profile.buyer.idNumber)
            .bind("name", profile.buyer.legalName).bind("address", profile.buyer.address).bind("email", profile.buyer.email)
            .bind("by", profile.updatedBy).bind("now", profile.updatedAt.atOffset(ZoneOffset.UTC))
            .fetch().awaitRowsUpdated()
    }

    private companion object {
        const val FIND = "SELECT organization_id, id_type, id_number, legal_name, address, email, updated_by, updated_at FROM billing.customer_profile WHERE organization_id = :org"
        const val UPSERT = """
        INSERT INTO billing.customer_profile (organization_id, id_type, id_number, legal_name, address, email, updated_by, updated_at)
        VALUES (:org, :type, :number, :name, :address, :email, :by, :now)
        ON CONFLICT (organization_id) DO UPDATE
        SET id_type = EXCLUDED.id_type, id_number = EXCLUDED.id_number, legal_name = EXCLUDED.legal_name, address = EXCLUDED.address,
            email = EXCLUDED.email, updated_by = EXCLUDED.updated_by, updated_at = EXCLUDED.updated_at
    """
    }
}
