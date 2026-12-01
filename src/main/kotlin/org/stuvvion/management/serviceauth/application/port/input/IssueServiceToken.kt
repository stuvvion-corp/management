package org.stuvvion.management.serviceauth.application.port.input

import org.stuvvion.management.serviceauth.application.result.ServiceToken

interface IssueServiceToken {
    /** Returns null for any failure (unknown client, bad secret, disabled, locked): the caller must not distinguish them. */
    suspend fun clientCredentials(clientId: String, clientSecret: String, requestedScopes: Set<String>?): ServiceToken?
}
