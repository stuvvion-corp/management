package org.stuvvion.management.tenantauth.application.port.output

interface TenantMailer {
    suspend fun sendEmailVerification(email: String, name: String, token: String)
    suspend fun sendPasswordReset(email: String, name: String, token: String)
    suspend fun sendInvitation(email: String, name: String, organizationName: String, inviterName: String, token: String)
}
