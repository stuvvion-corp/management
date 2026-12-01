package org.stuvvion.management.support

import org.stuvvion.management.audit.api.AuditRecorder
import org.stuvvion.management.audit.api.model.AuditRecord

internal class RecordingAudit : AuditRecorder {
    val records = mutableListOf<AuditRecord>()
    override suspend fun record(record: AuditRecord) { records += record }
}
