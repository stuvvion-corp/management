package org.stuvvion.management.usage.domain.model

enum class RejectionCode {
    INVALID_EVENT,
    UNSUPPORTED_SCHEMA,
    UNKNOWN_SCOPE,
    UNKNOWN_METRIC,
    UNIT_MISMATCH,
    INVALID_QUANTITY,
    OUT_OF_WINDOW,
    PERIOD_CLOSED,
    UNKNOWN_CORRECTION_TARGET,
}