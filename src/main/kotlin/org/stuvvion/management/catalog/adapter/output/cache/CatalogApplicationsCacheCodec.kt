package org.stuvvion.management.catalog.adapter.output.cache

import java.util.UUID
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.stuvvion.management.catalog.domain.model.ApplicationKind
import org.stuvvion.management.catalog.domain.model.ApplicationStatus
import org.stuvvion.management.catalog.domain.model.CatalogApplication
import org.stuvvion.management.shared.adapter.cache.CacheCodec
import org.stuvvion.management.shared.adapter.cache.JsonCodecSupport
import org.stuvvion.management.shared.adapter.cache.JsonCodecSupport.str

object CatalogApplicationsCacheCodec : CacheCodec<List<CatalogApplication>> {
    override fun encode(value: List<CatalogApplication>): String = JsonCodecSupport.envelope {
        put("items", buildJsonArray {
            value.forEach { a ->
                add(buildJsonObject {
                    put("id", a.id.toString()); put("key", a.key); put("name", a.name)
                    put("kind", a.kind.name); put("status", a.status.name)
                })
            }
        })
    }

    override fun decode(raw: String): List<CatalogApplication> =
        JsonCodecSupport.open(raw).getValue("items").jsonArray.map {
            val o = it.jsonObject
            CatalogApplication(
                id = UUID.fromString(o.str("id")), key = o.str("key"), name = o.str("name"),
                kind = ApplicationKind.valueOf(o.str("kind")), status = ApplicationStatus.valueOf(o.str("status")),
            )
        }
}