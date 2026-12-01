package org.stuvvion.management.adminauth.application.command

data class CreateAdminCommand(val email: String, val displayName: String, val roles: Set<String>)
