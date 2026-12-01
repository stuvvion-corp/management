package org.stuvvion.management.tenantauth.adapter.output.persistence

import io.r2dbc.spi.Readable
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import org.springframework.r2dbc.core.DatabaseClient

internal fun Instant.utc(): OffsetDateTime = atOffset(ZoneOffset.UTC)

internal fun Readable.instant(name: String): Instant? = get(name, OffsetDateTime::class.java)?.toInstant()

/** Bind nulo-seguro: R2DBC exige el tipo al enlazar NULL. */
internal fun <T : Any> DatabaseClient.GenericExecuteSpec.bindOrNull(name: String, value: T?, type: Class<T>): DatabaseClient.GenericExecuteSpec =
    if (value == null) bindNull(name, type) else bind(name, value)
