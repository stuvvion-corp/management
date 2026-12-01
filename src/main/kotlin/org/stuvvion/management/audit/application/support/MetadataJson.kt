package org.stuvvion.management.audit.application.support

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal object MetadataJson {
    private const val MAX_ENTRIES = 20
    private const val MAX_VALUE = 500

    fun of(metadata: Map<String, String>): String =
        JsonObject(
            metadata.entries.take(MAX_ENTRIES).associate { (k, v) -> k.take(60) to JsonPrimitive(v.take(MAX_VALUE)) },
        ).toString()
}