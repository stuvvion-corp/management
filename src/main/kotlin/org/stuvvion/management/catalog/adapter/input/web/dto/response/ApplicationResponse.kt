package org.stuvvion.management.catalog.adapter.input.web.dto.response

import java.util.UUID

data class ApplicationResponse(
    val id: UUID,
    val key: String,
    val name: String,
    val kind: String,
    val status: String
)