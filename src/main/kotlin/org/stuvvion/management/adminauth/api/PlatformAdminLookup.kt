package org.stuvvion.management.adminauth.api

/** Published API of the adminauth context: lets other contexts ask whether a subject id is a platform administrator. */
interface PlatformAdminLookup {
    suspend fun isPlatformAdmin(subjectId: String): Boolean
}
