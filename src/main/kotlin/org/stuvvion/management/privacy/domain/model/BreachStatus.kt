package org.stuvvion.management.privacy.domain.model

enum class BreachStatus {
    DETECTED, CONTAINED, NOTIFIED, CLOSED;

    fun canMoveTo(next: BreachStatus): Boolean = next.ordinal > ordinal
}
