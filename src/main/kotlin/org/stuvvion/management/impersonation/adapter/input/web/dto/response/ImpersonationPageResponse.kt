package org.stuvvion.management.impersonation.adapter.input.web.dto.response

data class ImpersonationPageResponse(val items: List<ImpersonationSessionResponse>, val nextCursor: String?)
