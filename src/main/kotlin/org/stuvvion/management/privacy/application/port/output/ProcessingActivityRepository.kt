package org.stuvvion.management.privacy.application.port.output

import java.util.UUID
import org.stuvvion.management.privacy.domain.model.ProcessingActivity

interface ProcessingActivityRepository {
    suspend fun insert(item: ProcessingActivity)
    suspend fun findById(id: UUID): ProcessingActivity?
    suspend fun update(item: ProcessingActivity)
    suspend fun list(onlyActive: Boolean): List<ProcessingActivity>
}
