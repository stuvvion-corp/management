package org.stuvvion.management.organizations.adapter.output.cache

import java.time.Instant
import java.util.UUID
import kotlinx.serialization.json.long
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.stuvvion.management.organizations.domain.model.Organization
import org.stuvvion.management.organizations.domain.model.OrganizationStatus
import org.stuvvion.management.organizations.domain.model.Slug
import org.stuvvion.management.shared.adapter.cache.CacheCodec
import org.stuvvion.management.shared.adapter.cache.JsonCodecSupport
import org.stuvvion.management.shared.adapter.cache.JsonCodecSupport.str

object OrganizationCacheCodec : CacheCodec<Organization> {
    override fun encode(value: Organization): String = JsonCodecSupport.envelope {
        put("id", value.id.toString())
        put("slug", value.slug.value)
        put("name", value.name)
        put("status", value.status.name)
        put("createdAt", value.createdAt.toString())
        put("updatedAt", value.updatedAt.toString())
        put("version", value.version)
    }

    override fun decode(raw: String): Organization {
        val o = JsonCodecSupport.open(raw)
        return Organization(
            id = UUID.fromString(o.str("id")),
            slug = Slug.fromTrusted(o.str("slug")),
            name = o.str("name"),
            status = OrganizationStatus.valueOf(o.str("status")),
            createdAt = Instant.parse(o.str("createdAt")),
            updatedAt = Instant.parse(o.str("updatedAt")),
            version = o.getValue("version").jsonPrimitive.long,
        )
    }
}