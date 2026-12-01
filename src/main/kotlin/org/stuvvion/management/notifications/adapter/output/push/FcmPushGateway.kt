package org.stuvvion.management.notifications.adapter.output.push

import kotlinx.coroutines.reactor.awaitSingle
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.springframework.http.MediaType
import org.springframework.web.reactive.function.client.WebClient
import org.stuvvion.management.notifications.application.port.output.PushGateway
import org.stuvvion.management.notifications.domain.model.PendingNotification
import org.stuvvion.management.notifications.domain.model.PushOutcome

/** FCM HTTP v1. iOS se entrega por FCM→APNs (se sube la clave APNs al proyecto Firebase). `[VERIFICAR]` en un proyecto real. */
class FcmPushGateway(private val tokens: FcmAccessTokenProvider, private val web: WebClient) : PushGateway {

    override suspend fun send(notification: PendingNotification): PushOutcome {
        val body: JsonObject = buildJsonObject {
            put("message", buildJsonObject {
                put("token", notification.token)
                put("notification", buildJsonObject { put("title", notification.title); put("body", notification.body) })
                put("data", buildJsonObject { notification.data.forEach { (k, v) -> put(k, v) } })
                put("android", buildJsonObject { put("priority", "HIGH") })
                put("apns", buildJsonObject { put("headers", buildJsonObject { put("apns-priority", "10") }) })
            })
        }
        val (status, text) = withTimeout(TIMEOUT_MS) {
            web.post().uri("/v1/projects/${tokens.projectId}/messages:send")
                .header("Authorization", "Bearer " + tokens.token())
                .contentType(MediaType.APPLICATION_JSON).bodyValue(body.toString())
                .exchangeToMono { r -> r.bodyToMono(String::class.java).defaultIfEmpty("").map { r.statusCode().value() to it } }
                .awaitSingle()
        }
        return when {
            status in 200..299 -> PushOutcome.Delivered
            status == 404 || (status == 400 && text.contains("INVALID_ARGUMENT")) || text.contains("UNREGISTERED") -> PushOutcome.InvalidToken
            else -> PushOutcome.Retry("fcm_http_$status")
        }
    }

    private companion object { const val TIMEOUT_MS = 10_000L }
}
