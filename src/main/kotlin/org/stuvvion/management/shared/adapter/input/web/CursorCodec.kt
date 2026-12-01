package org.stuvvion.management.shared.adapter.input.web

import java.nio.charset.StandardCharsets
import java.time.Instant
import java.util.Base64
import java.util.UUID
import org.stuvvion.management.shared.domain.exception.InvalidInputException

object CursorCodec {
    fun encode(at: Instant, id: UUID): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString("$at|$id".toByteArray(StandardCharsets.UTF_8))

    fun decode(raw: String): Pair<Instant, UUID> = try {
        val text = String(Base64.getUrlDecoder().decode(raw), StandardCharsets.UTF_8)
        val (at, id) = text.split('|', limit = 2)
        Instant.parse(at) to UUID.fromString(id)
    } catch (e: Exception) {
        throw InvalidInputException("invalid cursor")
    }
}