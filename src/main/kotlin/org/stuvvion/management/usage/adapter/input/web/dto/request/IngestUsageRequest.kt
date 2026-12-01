package org.stuvvion.management.usage.adapter.input.web.dto.request

import jakarta.validation.Valid
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.Size
import org.stuvvion.management.usage.domain.service.UsageRules

data class IngestUsageRequest(
    @field:NotEmpty @field:Size(max = UsageRules.MAX_BATCH) val events: List<@Valid UsageEventRequest>
)