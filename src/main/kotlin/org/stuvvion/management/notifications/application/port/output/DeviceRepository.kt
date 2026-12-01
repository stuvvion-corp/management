package org.stuvvion.management.notifications.application.port.output

import java.util.UUID
import org.stuvvion.management.notifications.domain.model.PushDevice

interface DeviceRepository {
    /** Alta o re-registro por token (un token pertenece a un solo usuario: el último que lo registra). */
    suspend fun upsertByToken(device: PushDevice): PushDevice
    suspend fun listByUser(userId: String): List<PushDevice>
    suspend fun countByUser(userId: String): Int
    suspend fun deleteOwned(id: UUID, userId: String): Boolean
    suspend fun disable(id: UUID)
}
