package org.stuvvion.management.privacy.adapter.input.web.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.Size
import org.stuvvion.management.privacy.domain.model.LegalBasis

data class ProcessingActivityRequest(
    @field:NotBlank @field:Size(max = 150) val name: String,
    @field:NotBlank @field:Size(max = 500) val purpose: String,
    val legalBasis: LegalBasis,
    @field:NotEmpty val dataCategories: List<@Size(max = 100) String>,
    @field:NotEmpty val dataSubjects: List<@Size(max = 100) String>,
    val recipients: List<@Size(max = 150) String> = emptyList(),
    val processors: List<@Size(max = 150) String> = emptyList(),
    @field:NotBlank @field:Size(max = 200) val retentionPeriod: String,
    @field:Size(max = 500) val internationalTransfers: String? = null,
    val securityMeasures: List<@Size(max = 200) String> = emptyList(),
    @field:NotBlank @field:Size(max = 100) val owner: String,
    val active: Boolean = true,
)
