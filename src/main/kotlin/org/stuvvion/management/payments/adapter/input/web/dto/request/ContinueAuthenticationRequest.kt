package org.stuvvion.management.payments.adapter.input.web.dto.request

import jakarta.validation.constraints.Size
import org.stuvvion.management.payments.api.model.ThreeDsStep

/** [cres]: respuesta del banco al reto, solo con step=CHALLENGE. */
data class ContinueAuthenticationRequest(val step: ThreeDsStep, @field:Size(max = 20000) val cres: String? = null)
