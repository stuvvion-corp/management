package org.stuvvion.management.catalog.adapter.output.persistence

import java.util.UUID
import kotlinx.coroutines.flow.toList
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.flow
import org.stuvvion.management.catalog.application.port.output.ApplicationCatalogReader
import org.stuvvion.management.catalog.domain.model.ApplicationKind
import org.stuvvion.management.catalog.domain.model.ApplicationStatus
import org.stuvvion.management.catalog.domain.model.CatalogApplication

class R2dbcApplicationCatalogReader(private val db: DatabaseClient) : ApplicationCatalogReader {

    override suspend fun findAll(): List<CatalogApplication> =
        db.sql(FIND_ALL)
            .map { row, _ ->
                CatalogApplication(
                    id = row.get("id", UUID::class.java)!!,
                    key = row.get("app_key", String::class.java)!!,
                    name = row.get("name", String::class.java)!!,
                    kind = ApplicationKind.valueOf(row.get("kind", String::class.java)!!),
                    status = ApplicationStatus.valueOf(row.get("status", String::class.java)!!),
                )
            }
            .flow()
            .toList()

    private companion object {
        const val FIND_ALL = """
            SELECT id, app_key, name, kind, status
            FROM catalog.application
            ORDER BY app_key
        """
    }
}