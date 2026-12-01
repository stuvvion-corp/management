package org.stuvvion.management.integrations.application.result

import org.stuvvion.management.integrations.application.query.InstallCursor
import org.stuvvion.management.integrations.domain.model.IntegrationInstall

data class InstallPage(val items: List<IntegrationInstall>, val next: InstallCursor?)
