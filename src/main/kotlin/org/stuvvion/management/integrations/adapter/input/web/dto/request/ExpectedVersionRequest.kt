package org.stuvvion.management.integrations.adapter.input.web.dto.request

import jakarta.validation.constraints.NotNull

data class ExpectedVersionRequest(@field:NotNull val expectedVersion: Long?)
