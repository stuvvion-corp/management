package org.stuvvion.management.integrations.application.result

import org.stuvvion.management.integrations.application.query.InstallEventCursor
import org.stuvvion.management.integrations.domain.model.InstallEvent

data class InstallEventPage(val items: List<InstallEvent>, val next: InstallEventCursor?)
