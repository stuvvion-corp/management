package org.stuvvion.management.billing.adapter.output.security

import java.util.UUID
import org.stuvvion.management.billing.application.port.output.CardTokenVault
import org.stuvvion.management.credentials.application.port.output.CredentialCipher

/** Reutiliza el cifrado del área de credenciales (misma clave y rotación). */
class EncryptedCardTokenVault(private val cipher: CredentialCipher) : CardTokenVault {
    override val keyId: String get() = cipher.keyId
    override fun seal(token: String, subscriptionId: UUID): String = cipher.encrypt(token, aad(subscriptionId))
    override fun open(cipher: String, keyId: String, subscriptionId: UUID): String = this.cipher.decrypt(cipher, keyId, aad(subscriptionId))
    private fun aad(subscriptionId: UUID) = "billing.auto_renewal:$subscriptionId"
}
