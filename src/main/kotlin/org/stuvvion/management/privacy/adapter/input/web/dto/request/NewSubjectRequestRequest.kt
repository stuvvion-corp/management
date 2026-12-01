package org.stuvvion.management.privacy.adapter.input.web.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.util.UUID
import org.stuvvion.management.privacy.domain.model.RequestType

data class NewSubjectRequestRequest(
    val type: RequestType,
    @field:NotBlank @field:Size(min = 3, max = 254) val subjectContact: String,
    val organizationId: UUID? = null,
    @field:NotBlank @field:Size(max = 2000) val description: String,
)
