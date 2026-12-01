package org.stuvvion.management.plans.domain.model

import org.stuvvion.management.shared.domain.exception.InvalidInputException

class EntitlementCatalog(definitions: List<EntitlementDefinition>) {
    private val byKey = definitions.associateBy { it.key }

    fun resolve(raw: List<RawGrant>): List<EntitlementGrant> {
        if (raw.size > MAX_GRANTS) throw InvalidInputException("too many entitlements (max $MAX_GRANTS)")
        if (raw.map { it.key }.toSet().size != raw.size) throw InvalidInputException("duplicate entitlement key")
        return raw.map { grant ->
            val definition = byKey[grant.key]
                ?: throw InvalidInputException("unknown entitlement key '${grant.key.value}'")
            when (definition.type) {
                EntitlementType.INT_LIMIT, EntitlementType.QUOTA_PERIOD -> {
                    val v = grant.value as? GrantValue.IntValue
                        ?: throw InvalidInputException("'${grant.key.value}' requires an integer value")
                    if (v.value < 0) throw InvalidInputException("'${grant.key.value}' must be >= 0")
                }
                EntitlementType.BOOLEAN ->
                    if (grant.value !is GrantValue.BoolValue) {
                        throw InvalidInputException("'${grant.key.value}' requires a boolean value")
                    }
            }
            EntitlementGrant(grant.key, definition.type, grant.value)
        }
    }

    private companion object {
        const val MAX_GRANTS = 100
    }
}