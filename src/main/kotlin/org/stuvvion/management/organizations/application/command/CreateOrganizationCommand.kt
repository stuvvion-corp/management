package org.stuvvion.management.organizations.application.command

data class CreateOrganizationCommand(
    val slug: String,
    val name: String
)