package org.stuvvion.management.notifications.adapter.output.push

import java.nio.file.Files
import java.nio.file.Path
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.time.Clock
import java.time.Instant
import java.util.Base64
import kotlinx.coroutines.reactor.awaitSingle
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.springframework.http.MediaType
import org.springframework.web.reactive.function.BodyInserters
import org.springframework.web.reactive.function.client.WebClient

/**
 * OAuth2 de servicio para FCM HTTP v1: firma un JWT RS256 con la cuenta de servicio de Google y lo cambia por un access token (1 h).
 * `[VERIFICAR]` contra un proyecto Firebase real: no se pudo ejecutar aquí. La cuenta de servicio se monta como secreto de archivo.
 */
class FcmAccessTokenProvider(serviceAccountFile: Path, private val clock: Clock, private val web: WebClient) {
    private val account: JsonObject = Json.parseToJsonElement(Files.readString(serviceAccountFile)).jsonObject
    val projectId: String = account.getValue("project_id").jsonPrimitive.content
    private val clientEmail = account.getValue("client_email").jsonPrimitive.content
    private val tokenUri = account["token_uri"]?.jsonPrimitive?.content ?: "https://oauth2.googleapis.com/token"
    private val privateKey = account.getValue("private_key").jsonPrimitive.content
        .replace("-----BEGIN PRIVATE KEY-----", "").replace("-----END PRIVATE KEY-----", "").replace(Regex("\\s"), "")
        .let { KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(it))) }

    private val mutex = Mutex()
    private var cached: String? = null
    private var validUntil: Instant = Instant.EPOCH

    suspend fun token(): String = mutex.withLock {
        val now = clock.instant()
        cached?.takeIf { now.isBefore(validUntil.minusSeconds(120)) } ?: refresh(now)
    }

    private suspend fun refresh(now: Instant): String {
        val response = web.post().uri(tokenUri).contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .body(BodyInserters.fromFormData("grant_type", "urn:ietf:params:oauth:grant-type:jwt-bearer").with("assertion", assertion(now)))
            .retrieve().bodyToMono(String::class.java).awaitSingle()
        val json = Json.parseToJsonElement(response).jsonObject
        val token = json.getValue("access_token").jsonPrimitive.content
        cached = token
        validUntil = now.plusSeconds(json["expires_in"]?.jsonPrimitive?.content?.toLongOrNull() ?: 3600)
        return token
    }

    private fun assertion(now: Instant): String {
        val enc = Base64.getUrlEncoder().withoutPadding()
        val header = enc.encodeToString("""{"alg":"RS256","typ":"JWT"}""".toByteArray())
        val claims = buildJsonObject {
            put("iss", clientEmail)
            put("scope", "https://www.googleapis.com/auth/firebase.messaging")
            put("aud", tokenUri)
            put("iat", now.epochSecond)
            put("exp", now.epochSecond + 3600)
        }
        val signingInput = header + "." + enc.encodeToString(claims.toString().toByteArray())
        val signature = Signature.getInstance("SHA256withRSA").apply { initSign(privateKey); update(signingInput.toByteArray()) }.sign()
        return signingInput + "." + enc.encodeToString(signature)
    }
}
