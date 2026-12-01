package org.stuvvion.management.privacy.adapter.input.web.dto.request

import jakarta.validation.constraints.Size
import org.stuvvion.management.privacy.domain.model.RequestStatus

data class SubjectRequestTransitionRequest(val status: RequestStatus, @field:Size(max = 2000) val resolution: String? = null)
