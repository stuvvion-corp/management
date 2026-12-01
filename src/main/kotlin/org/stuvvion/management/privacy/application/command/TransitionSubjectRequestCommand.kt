package org.stuvvion.management.privacy.application.command

import org.stuvvion.management.privacy.domain.model.RequestStatus

data class TransitionSubjectRequestCommand(val next: RequestStatus, val resolution: String?)
