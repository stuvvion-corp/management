package org.stuvvion.management.impersonation.application.result

import org.stuvvion.management.impersonation.application.query.ImpersonationCursor
import org.stuvvion.management.impersonation.domain.model.ImpersonationSession

data class ImpersonationPage(val items: List<ImpersonationSession>, val next: ImpersonationCursor?)
