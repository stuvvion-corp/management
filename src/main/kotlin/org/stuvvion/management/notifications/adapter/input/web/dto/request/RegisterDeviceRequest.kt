package org.stuvvion.management.notifications.adapter.input.web.dto.request

import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size
import org.stuvvion.management.notifications.domain.model.DevicePlatform

data class RegisterDeviceRequest(
    @field:NotNull val platform: DevicePlatform?,
    @field:NotBlank @field:Size(min = 20, max = 4096) val token: String?,
    @field:Size(max = 80) val label: String?,
    @field:Min(1) @field:Max(4) val minSeverity: Int?,
)
