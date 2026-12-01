package org.stuvvion.management.shared.application

interface DistributedLock {
    /**
     * Ejecuta [block] solo si esta instancia obtiene el candado [name] (arrendamiento de [leaseSeconds]).
     * Devuelve null si otra instancia lo tiene. Con N réplicas, la tarea corre en una sola por ciclo.
     * El arrendamiento vence solo si la instancia muere: debe ser mayor que la duración máxima esperada de la tarea.
     */
    suspend fun <T : Any> runExclusive(name: String, leaseSeconds: Long, block: suspend () -> T): T?
}
