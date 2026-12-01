package org.stuvvion.management.privacy.application.command

import org.stuvvion.management.privacy.domain.model.BreachStatus

data class UpdateBreachCommand(
    val status: BreachStatus?, val containment: String?, val rootCause: String?, val authorityNotified: Boolean, val subjectsNotified: Boolean,
)
