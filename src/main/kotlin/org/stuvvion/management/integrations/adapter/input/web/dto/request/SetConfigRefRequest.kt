package org.stuvvion.management.integrations.adapter.input.web.dto.request

import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size

/** `configRef` es una REFERENCIA opaca al secreto guardado por la aplicación; jamás el secreto. */
data class SetConfigRefRequest(
    @field:Size(max = 300) val configRef: String?,
    @field:NotNull val expectedVersion: Long?,
)
