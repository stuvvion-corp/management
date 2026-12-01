package org.stuvvion.management.plans.adapter.output.persistence

import java.util.UUID
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitOneOrNull
import org.stuvvion.management.plans.api.PlanCatalogApi
import org.stuvvion.management.plans.api.PlanPricingApi
import org.stuvvion.management.plans.api.model.PlanPrice

class R2dbcPlanPricing(
    private val db: DatabaseClient,
    private val catalog: PlanCatalogApi,
) : PlanPricingApi {

    override suspend fun price(planVersionId: UUID): PlanPrice? {
        val row = db.sql(FIND_PRICE)
            .bind("id", planVersionId)
            .map { r, _ ->
                PlanPriceRow(
                    currency = r.get("currency", String::class.java)!!,
                    amountMinor = r.get("amount_minor", Long::class.javaObjectType)!!,
                    chargeType = r.get("charge_type", String::class.java)!!,
                    period = r.get("period", String::class.java),
                )
            }
            .awaitOneOrNull() ?: return null

        val includedByEntitlement = catalog.snapshot(planVersionId)?.grants.orEmpty()
            .mapNotNull { grant -> grant.intValue?.let { grant.key to it } }
            .toMap()

        return PlanPrice(
            planVersionId = planVersionId,
            currency = row.currency,
            amountMinor = row.amountMinor,
            chargeType = row.chargeType,
            period = row.period,
            includedByEntitlement = includedByEntitlement,
        )
    }

    private data class PlanPriceRow(
        val currency: String,
        val amountMinor: Long,
        val chargeType: String,
        val period: String?,
    )

    private companion object {
        const val FIND_PRICE = """
            SELECT currency, amount_minor, charge_type, period
            FROM plans.plan_version
            WHERE id = :id
        """
    }
}