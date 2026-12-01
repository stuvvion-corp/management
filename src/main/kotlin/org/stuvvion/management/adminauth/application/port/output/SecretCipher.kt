package org.stuvvion.management.adminauth.application.port.output

interface SecretCipher {
    fun encrypt(plain: String): String
    fun decrypt(cipher: String): String
}
