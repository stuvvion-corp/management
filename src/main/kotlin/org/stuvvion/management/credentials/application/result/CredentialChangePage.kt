package org.stuvvion.management.credentials.application.result

import java.time.Instant
import java.util.UUID
import org.stuvvion.management.credentials.domain.model.CredentialChange

data class CredentialChangePage(val items: List<CredentialChange>, val next: Cursor?) {
    data class Cursor(val occurredAt: Instant, val id: UUID)
}
