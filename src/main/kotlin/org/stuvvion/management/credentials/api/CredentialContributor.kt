package org.stuvvion.management.credentials.api

/** Implemented by every integration that keeps its configuration in the credentials area (one bean per integration or provider). */
interface CredentialContributor {
    fun definitions(): List<CredentialDefinition>
}
