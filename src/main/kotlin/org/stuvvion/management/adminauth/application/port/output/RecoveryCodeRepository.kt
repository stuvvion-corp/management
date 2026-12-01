package org.stuvvion.management.adminauth.application.port.output

import java.util.UUID

interface RecoveryCodeRepository {
    suspend fun replaceAll(userId: UUID, hashes: List<String>)
    /** Marca como usado de forma atómica; false si no existe o ya fue usado. */
    suspend fun consume(userId: UUID, hash: String): Boolean
    suspend fun remaining(userId: UUID): Int
    suspend fun deleteAll(userId: UUID)
}
