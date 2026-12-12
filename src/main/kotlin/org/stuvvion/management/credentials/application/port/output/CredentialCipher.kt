package org.stuvvion.management.credentials.application.port.output

/** Encrypts secrets at rest. [associatedData] binds the ciphertext to its credential key, so rows cannot be swapped. */
interface CredentialCipher {
    /** Identifier of the key used by [encrypt] (stored next to the ciphertext to allow key rotation). */
    val keyId: String
    fun encrypt(plain: String, associatedData: String): String
    fun decrypt(cipher: String, keyId: String, associatedData: String): String
}
