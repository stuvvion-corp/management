package org.stuvvion.management.audit.api

import org.stuvvion.management.audit.api.model.AuditRecord

interface AuditRecorder {
    suspend fun record(record: AuditRecord)
}