package org.stuvvion.management.adminauth.application.port.output

interface AuthMailer {
    suspend fun sendPasswordReset(email: String, name: String, token: String)
    suspend fun sendInvitation(email: String, name: String, token: String)
}
