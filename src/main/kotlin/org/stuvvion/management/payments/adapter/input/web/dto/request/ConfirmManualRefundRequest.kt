package org.stuvvion.management.payments.adapter.input.web.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

data class ConfirmManualRefundRequest(@field:NotBlank @field:Size(min = 3, max = 200) val reference: String? = null)
