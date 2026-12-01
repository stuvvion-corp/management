package org.stuvvion.management.incidents.domain.model

import org.stuvvion.management.shared.domain.exception.InvalidInputException

enum class Severity(val level: Int) {
    SEV1(1), SEV2(2), SEV3(3), SEV4(4);

    /** SEV1/SEV2 disparan notificación push. */
    val pages: Boolean get() = level <= 2

    companion object {
        fun ofLevel(level: Int): Severity = entries.firstOrNull { it.level == level } ?: throw InvalidInputException("invalid severity")
    }
}
