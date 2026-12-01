package org.stuvvion.management.notifications.application.command

import org.stuvvion.management.notifications.domain.model.DevicePlatform

data class RegisterDeviceCommand(val platform: DevicePlatform, val token: String, val label: String?, val minSeverity: Int?)
