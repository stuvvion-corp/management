package org.stuvvion.management.entitlements.domain.model

import java.security.MessageDigest
import java.time.Duration
import java.time.Instant
import java.util.UUID

data class EffectiveEntitlements(
    val organizationId: UUID,
    val appKey: String,
    val subscriptionId: UUID,
    val planVersionId: UUID,
    val planKey: String,
    val planVersionNumber: Int,
    val status: SubscriptionStatus,
    val periodEnd: Instant?,
    val trialEnd: Instant?,
    val cancelAtPeriodEnd: Boolean,
    val grants: List<EffectiveGrant>,
    val version: String,
    val computedAt: Instant,
    val validUntil: Instant,
) {
    val etag: String get() = "\"$version\""

    companion object {
        private const val SCHEMA = "v1"

        fun compute(
            subscription: Subscription,
            planKey: String,
            planVersionNumber: Int,
            grants: List<EffectiveGrant>,
            now: Instant,
            validity: Duration,
        ): EffectiveEntitlements {
            val status = subscription.effectiveStatus(now)
            val effective = if (status == SubscriptionStatus.CANCELED || status == SubscriptionStatus.PENDING_PAYMENT) emptyList() else grants.sortedBy { it.key } // sin pago confirmado no hay concesiones
            val bounds = listOfNotNull(now.plus(validity), subscription.periodEnd?.takeIf { it.isAfter(now) }, subscription.trialEnd?.takeIf { it.isAfter(now) })
            return EffectiveEntitlements(
                organizationId = subscription.organizationId, appKey = subscription.appKey,
                subscriptionId = subscription.id, planVersionId = subscription.planVersionId,
                planKey = planKey, planVersionNumber = planVersionNumber, status = status,
                periodEnd = subscription.periodEnd, trialEnd = subscription.trialEnd,
                cancelAtPeriodEnd = subscription.cancelAtPeriodEnd, grants = effective,
                version = fingerprint(subscription, status, effective),
                computedAt = now, validUntil = bounds.min(),
            )
        }

        internal fun fingerprint(subscription: Subscription, status: SubscriptionStatus, grants: List<EffectiveGrant>): String {
            val canonical = buildString {
                append(SCHEMA).append('|').append(subscription.organizationId).append('|').append(subscription.appKey)
                append('|').append(subscription.id).append('|').append(subscription.planVersionId)
                append('|').append(status).append('|').append(subscription.periodEnd ?: "-")
                append('|').append(subscription.trialEnd ?: "-").append('|').append(subscription.cancelAtPeriodEnd)
                grants.sortedBy { it.key }.forEach {
                    append('|').append(it.key).append('=').append(it.type).append(':').append(it.intValue ?: it.boolValue)
                }
            }
            val digest = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
            return digest.take(16).joinToString("") { "%02x".format(it) }
        }
    }
}