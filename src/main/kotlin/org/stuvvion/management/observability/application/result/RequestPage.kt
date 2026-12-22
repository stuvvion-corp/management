package org.stuvvion.management.observability.application.result

import org.stuvvion.management.observability.domain.model.RecordedRequest

data class RequestPage(val items: List<RecordedRequest>, val nextBefore: Long?)
