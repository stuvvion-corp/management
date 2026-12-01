package org.stuvvion.management.shared.adapter.cache

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

object JsonCodecSupport {
    const val SCHEMA_VERSION = 1

    fun envelope(body: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit): String =
        buildJsonObject {
            put("v", SCHEMA_VERSION)
            body()
        }.toString()

    fun open(raw: String): JsonObject {
        val obj = Json.parseToJsonElement(raw).jsonObject
        require(obj.getValue("v").jsonPrimitive.int == SCHEMA_VERSION) { "unsupported cache schema version" }
        return obj
    }

    fun JsonObject.str(name: String): String = getValue(name).jsonPrimitive.content

    fun JsonObject.strOrNull(name: String): String? =
        (this[name] as? JsonPrimitive)?.takeIf { it !is kotlinx.serialization.json.JsonNull }?.content

    fun JsonElement.asObject(): JsonObject = jsonObject
}