package org.stuvvion.management.adminauth.adapter.output.security

import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPrivateCrtKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.RSAPublicKeySpec
import java.util.Base64

/** Par RSA con el que Management firma los tokens de administrador. El `kid` permite rotar claves. */
class JwtKeys(val kid: String, val privateKey: RSAPrivateCrtKey, val publicKey: RSAPublicKey) {
    companion object {
        fun fromPkcs8Pem(kid: String, pem: String): JwtKeys {
            val der = Base64.getMimeDecoder().decode(pem.replace("-----BEGIN PRIVATE KEY-----", "").replace("-----END PRIVATE KEY-----", "").replace("\\n", "").trim())
            val kf = KeyFactory.getInstance("RSA")
            val priv = kf.generatePrivate(PKCS8EncodedKeySpec(der)) as RSAPrivateCrtKey
            return JwtKeys(kid, priv, kf.generatePublic(RSAPublicKeySpec(priv.modulus, priv.publicExponent)) as RSAPublicKey)
        }

        /** Solo desarrollo: clave efímera (los tokens dejan de valer al reiniciar y no sirve con varias instancias). */
        fun ephemeral(): JwtKeys {
            val kp = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
            return JwtKeys("ephemeral", kp.private as RSAPrivateCrtKey, kp.public as RSAPublicKey)
        }
    }
}
