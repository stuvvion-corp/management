package org.stuvvion.management.tenantauth.application.command

data class RegisterTenantCommand(
    val organizationName: String,
    val displayName: String,
    val email: String,
    val password: String,
    val acceptTerms: Boolean,
)
