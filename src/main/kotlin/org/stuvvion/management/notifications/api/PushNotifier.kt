package org.stuvvion.management.notifications.api

import java.util.UUID

/**
 * Contrato público de `notifications`. El contenido lo fija este contexto y es GENÉRICO: quien notifica solo aporta tipo, severidad y
 * referencia. Nunca se envían nombres de clientes, datos de incidentes ni secretos por push.
 */
interface PushNotifier {
    suspend fun notifyAlert(kind: String, severity: Int, referenceId: UUID): Long
}
