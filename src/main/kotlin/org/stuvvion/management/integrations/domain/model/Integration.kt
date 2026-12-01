package org.stuvvion.management.integrations.domain.model

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.shared.domain.exception.InvalidInputException

data class Integration(
    val id: UUID,
    val key: String,
    val name: String,
    val description: String?,
    val appKeys: Set<String>,
    val terms: CommercialTerms,
    val entitlementKey: String?,
    val status: IntegrationStatus,
    val createdAt: Instant,
    val updatedAt: Instant,
    val version: Long,
) {
    fun isCompatibleWith(appKey: String): Boolean = appKey in appKeys
    fun isInstallable(): Boolean = status == IntegrationStatus.ACTIVE

    companion object {
        private val KEY = Regex("^[a-z][a-z0-9-]{2,59}$")
        private val APP = Regex("^[a-z][a-z0-9-]{1,39}$")
        private val CURRENCY = Regex("^[A-Z]{3}$")

        fun create(
            id: UUID, key: String, name: String, description: String?, appKeys: Set<String>, terms: CommercialTerms,
            entitlementKey: String?, now: Instant,
        ): Integration {
            if (!KEY.matches(key)) throw InvalidInputException("invalid integration key")
            if (name.isBlank() || name.length > 120) throw InvalidInputException("invalid name")
            if (appKeys.isEmpty() || appKeys.any { !APP.matches(it) }) throw InvalidInputException("invalid compatible applications")
            if (!CURRENCY.matches(terms.currency)) throw InvalidInputException("invalid currency")
            if (listOf(terms.activationFeeMinor, terms.recurringFeeMinor, terms.usagePriceMinor, terms.includedUnits).any { it < 0 }) {
                throw InvalidInputException("amounts cannot be negative")
            }
            if (terms.pricingModel == PricingModel.FREE &&
                (terms.activationFeeMinor != 0L || terms.recurringFeeMinor != 0L || terms.usagePriceMinor != 0L)
            ) throw InvalidInputException("a FREE integration cannot have fees")
            if (terms.pricingModel == PricingModel.USAGE && terms.usageUnit.isNullOrBlank()) throw InvalidInputException("usageUnit is required for USAGE pricing")
            return Integration(id, key, name.trim(), description?.trim()?.take(1000), appKeys, terms, entitlementKey, IntegrationStatus.ACTIVE, now, now, 0)
        }
    }
}
