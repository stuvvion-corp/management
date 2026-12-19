package org.stuvvion.management.tenantauth.adapter.input.web.dto.request

import jakarta.validation.constraints.NotNull
import java.util.UUID

/** [immediately] false (por defecto) = el cambio se programa para el final del período vigente. */
data class TenantChangePlanRequest(@field:NotNull val planVersionId: UUID, val immediately: Boolean = false)
