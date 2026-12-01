package org.stuvvion.management.shared

import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import org.stuvvion.management.catalog.adapter.output.cache.CatalogApplicationsCacheCodec
import org.stuvvion.management.catalog.domain.model.ApplicationKind
import org.stuvvion.management.catalog.domain.model.ApplicationStatus
import org.stuvvion.management.catalog.domain.model.CatalogApplication
import org.stuvvion.management.entitlements.adapter.output.cache.EntitlementsCacheCodec
import org.stuvvion.management.entitlements.domain.model.EffectiveEntitlements
import org.stuvvion.management.entitlements.domain.model.EffectiveGrant
import org.stuvvion.management.entitlements.domain.model.SubscriptionStatus
import org.stuvvion.management.organizations.adapter.output.cache.OrganizationCacheCodec
import org.stuvvion.management.organizations.domain.model.Organization
import org.stuvvion.management.organizations.domain.model.OrganizationStatus
import org.stuvvion.management.organizations.domain.model.Slug
import org.stuvvion.management.usage.adapter.output.cache.MetricCatalogCacheCodec
import org.stuvvion.management.usage.domain.model.MetricDefinition

class CacheCodecTest {
    private val now = Instant.parse("2026-11-13T10:00:00Z")

    @Test
    fun `organization round trip keeps special characters`() {
        val o = Organization(UUID.randomUUID(), Slug.of("acme-corp"), "Acme \"Corp\" ñ", OrganizationStatus.SUSPENDED, now, now.plusSeconds(5), 7)
        assertEquals(o, OrganizationCacheCodec.decode(OrganizationCacheCodec.encode(o)))
    }

    @Test
    fun `catalog round trip includes every application kind`() {
        val apps = ApplicationKind.entries.map { CatalogApplication(UUID.randomUUID(), "k-${it.name.lowercase()}", "n", it, ApplicationStatus.ACTIVE) }
        assertEquals(apps, CatalogApplicationsCacheCodec.decode(CatalogApplicationsCacheCodec.encode(apps)))
    }

    @Test
    fun `metrics round trip with and without entitlement key`() {
        val m = mapOf("a" to MetricDefinition("a", "u", "x.y"), "b" to MetricDefinition("b", "u", null))
        assertEquals(m, MetricCatalogCacheCodec.decode(MetricCatalogCacheCodec.encode(m)))
    }

    @Test
    fun `entitlements round trip with int and bool grants`() {
        val e = EffectiveEntitlements(
            UUID.randomUUID(), "stuvgraph", UUID.randomUUID(), UUID.randomUUID(), "pro", 3, SubscriptionStatus.ACTIVE,
            now.plusSeconds(100), null, true,
            listOf(EffectiveGrant("cms.entries.max", "INT", 1000L, null), EffectiveGrant("x.enabled", "BOOL", null, true)),
            "abc", now, now.plusSeconds(120),
        )
        assertEquals(e, EntitlementsCacheCodec.decode(EntitlementsCacheCodec.encode(e)))
    }

    @Test
    fun `unknown schema version or corrupt json is rejected`() {
        assertFailsWith<Exception> { OrganizationCacheCodec.decode("""{"v":99}""") }
        assertFailsWith<Exception> { OrganizationCacheCodec.decode("not json") }
    }
}
