package org.stuvvion.management.notifications.application.port.input

interface DispatchNotifications {
    /** Procesa un lote de la outbox; devuelve cuántas se intentaron. */
    suspend fun dispatch(): Int
}
