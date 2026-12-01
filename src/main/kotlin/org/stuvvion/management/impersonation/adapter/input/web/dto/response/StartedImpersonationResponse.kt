package org.stuvvion.management.impersonation.adapter.input.web.dto.response

data class StartedImpersonationResponse(val session: ImpersonationSessionResponse, val grantToken: String)
