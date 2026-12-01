package org.stuvvion.management.shared.domain.model

data class Actor(val id: String, val type: ActorType) {
    init {
        require(id.isNotBlank() && id.length <= 200) { "invalid actor id" }
    }
}