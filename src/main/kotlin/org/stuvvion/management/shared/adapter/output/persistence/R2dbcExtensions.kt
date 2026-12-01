package org.stuvvion.management.shared.adapter.output.persistence

import org.springframework.r2dbc.core.DatabaseClient

fun <T : Any> DatabaseClient.GenericExecuteSpec.bindNullable(
    name: String,
    value: T?,
    type: Class<T>,
): DatabaseClient.GenericExecuteSpec =
    if (value == null) {
        bindNull(name, type)
    } else {
        bind(name, value)
    }