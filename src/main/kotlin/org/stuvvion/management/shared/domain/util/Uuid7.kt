package org.stuvvion.management.shared.domain.util

import java.security.SecureRandom
import java.time.Instant
import java.util.UUID

object Uuid7 {
    private val random = SecureRandom()

    fun next(now: Instant = Instant.now()): UUID {
        val millis = now.toEpochMilli()
        val randA = random.nextInt(1 shl 12).toLong()
        val msb = (millis shl 16) or (0x7L shl 12) or randA
        val lsb = (random.nextLong() and 0x3FFFFFFFFFFFFFFFL) or (0x2L shl 62)
        return UUID(msb, lsb)
    }
}