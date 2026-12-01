package org.stuvvion.management.entitlements.adapter.input.web.dto.request

import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.PositiveOrZero

data class SubscriptionActionRequest(
    @field:NotNull @field:PositiveOrZero val expectedVersion: Long?
)