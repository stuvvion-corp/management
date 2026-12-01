package org.stuvvion.management.privacy.domain.model

enum class RequestStatus {
    RECEIVED, IN_PROGRESS, COMPLETED, REJECTED;

    fun canMoveTo(next: RequestStatus): Boolean = when (this) {
        RECEIVED -> next == IN_PROGRESS || next == REJECTED
        IN_PROGRESS -> next == COMPLETED || next == REJECTED
        COMPLETED, REJECTED -> false
    }

    val terminal: Boolean get() = this == COMPLETED || this == REJECTED
}
