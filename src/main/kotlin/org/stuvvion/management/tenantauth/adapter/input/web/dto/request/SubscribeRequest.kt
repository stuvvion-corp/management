package org.stuvvion.management.tenantauth.adapter.input.web.dto.request

import jakarta.validation.constraints.NotNull
import java.util.UUID

data class SubscribeRequest(@field:NotNull val planVersionId: UUID)
