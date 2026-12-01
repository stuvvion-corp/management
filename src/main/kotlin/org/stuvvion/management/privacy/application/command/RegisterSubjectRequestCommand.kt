package org.stuvvion.management.privacy.application.command

import java.util.UUID
import org.stuvvion.management.privacy.domain.model.RequestType

data class RegisterSubjectRequestCommand(val type: RequestType, val subjectContact: String, val organizationId: UUID?, val description: String)
