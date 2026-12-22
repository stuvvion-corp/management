package org.stuvvion.management.billing.adapter.input.web.dto.response

import java.time.Instant

/** [required]: no se puede pagar sin datos fiscales. [profile] es null si aún no se registran. */
data class BillingProfileResponse(val required: Boolean, val profile: Profile?) {
    data class Profile(val idType: String, val idNumber: String, val legalName: String, val address: String, val email: String, val updatedAt: Instant)
}
