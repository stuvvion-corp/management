package org.stuvvion.management.integrations.adapter.input.web.dto.response

data class InstallEventPageResponse(val items: List<InstallEventResponse>, val nextCursor: String?)
