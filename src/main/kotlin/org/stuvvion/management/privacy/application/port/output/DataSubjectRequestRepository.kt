package org.stuvvion.management.privacy.application.port.output

import java.util.UUID
import org.stuvvion.management.privacy.domain.model.DataSubjectRequest

interface DataSubjectRequestRepository {
    suspend fun insert(item: DataSubjectRequest)
    suspend fun findById(id: UUID): DataSubjectRequest?
    suspend fun update(item: DataSubjectRequest)
    suspend fun list(status: org.stuvvion.management.privacy.domain.model.RequestStatus?, limit: Int): List<DataSubjectRequest>
}
