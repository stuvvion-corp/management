package org.stuvvion.management.privacy.application.command

import org.stuvvion.management.privacy.domain.model.LegalBasis

data class SaveProcessingActivityCommand(
    val name: String, val purpose: String, val legalBasis: LegalBasis, val dataCategories: List<String>, val dataSubjects: List<String>,
    val recipients: List<String>, val processors: List<String>, val retentionPeriod: String, val internationalTransfers: String?,
    val securityMeasures: List<String>, val owner: String, val active: Boolean,
)
