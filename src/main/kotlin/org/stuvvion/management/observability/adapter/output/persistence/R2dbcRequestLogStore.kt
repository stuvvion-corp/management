package org.stuvvion.management.observability.adapter.output.persistence

import io.r2dbc.spi.Readable
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.flow.toList
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.r2dbc.core.awaitOne
import org.springframework.r2dbc.core.awaitRowsUpdated
import org.springframework.r2dbc.core.flow
import org.stuvvion.management.observability.application.port.output.RequestLogStore
import org.stuvvion.management.observability.domain.model.ApiHealth
import org.stuvvion.management.observability.domain.model.ApiPoint
import org.stuvvion.management.observability.domain.model.Caller
import org.stuvvion.management.observability.domain.model.CallerStats
import org.stuvvion.management.observability.domain.model.RecordedRequest
import org.stuvvion.management.observability.domain.model.RequestLog
import org.stuvvion.management.observability.domain.model.RouteStats
import org.stuvvion.management.observability.domain.model.StatusRange

class R2dbcRequestLogStore(private val db: DatabaseClient) : RequestLogStore {

    /** Una sola sentencia por lote: cada columna viaja como un array. */
    override suspend fun insert(logs: List<RequestLog>) {
        db.sql(
            "INSERT INTO observability.request_log (request_id, caller, client, organization_id, method, route, status, duration_ms, error, created_at) " +
                "SELECT * FROM unnest(CAST(:rid AS uuid[]), CAST(:caller AS text[]), CAST(:client AS text[]), CAST(:org AS uuid[]), CAST(:m AS text[]), CAST(:r AS text[]), " +
                "CAST(:st AS int[]), CAST(:d AS int[]), CAST(:e AS text[]), CAST(:at AS timestamptz[]))",
        ).bind("rid", Array(logs.size) { logs[it].requestId }).bind("caller", Array(logs.size) { logs[it].caller.name }).bind("client", Array(logs.size) { logs[it].client })
            .bind("org", Array(logs.size) { logs[it].organizationId }).bind("m", Array(logs.size) { logs[it].method }).bind("r", Array(logs.size) { logs[it].route })
            .bind("st", Array(logs.size) { logs[it].status }).bind("d", Array(logs.size) { logs[it].durationMs }).bind("e", Array(logs.size) { logs[it].error })
            .bind("at", Array<OffsetDateTime>(logs.size) { logs[it].createdAt.utc() }).fetch().awaitRowsUpdated()
    }

    override suspend fun health(from: Instant, to: Instant, bucket: String, top: Int): ApiHealth {
        val routes = db.sql(
            "SELECT method, route, count(*) AS n, count(*) FILTER (WHERE status >= 400) AS errors, $P95 AS p95 $IN_PERIOD GROUP BY method, route ORDER BY n DESC, route LIMIT :top",
        ).bind("from", from.utc()).bind("to", to.utc()).bind("top", top)
            .map { r, _ -> RouteStats(r.text("method")!!, r.text("route")!!, r.count("n"), r.count("errors"), r.count("p95")) }.flow().toList()
        val callers = db.sql(
            "SELECT caller, client, count(*) AS n, count(*) FILTER (WHERE status >= 400) AS errors $IN_PERIOD GROUP BY caller, client ORDER BY n DESC, caller, client LIMIT :top",
        ).bind("from", from.utc()).bind("to", to.utc()).bind("top", top)
            .map { r, _ -> CallerStats(Caller.valueOf(r.text("caller")!!), r.text("client"), r.count("n"), r.count("errors")) }.flow().toList()
        // Incluye los tramos sin peticiones.
        val series = db.sql(
            "WITH hits AS (SELECT date_trunc(:bucket, created_at, 'America/Guayaquil') AS t, count(*) AS n, count(*) FILTER (WHERE status >= 500) AS e5 $IN_PERIOD GROUP BY 1) " +
                "SELECT g.t, h.n, h.e5 FROM generate_series(date_trunc(:bucket, CAST(:from AS timestamptz), 'America/Guayaquil'), CAST(:to AS timestamptz), " +
                "CAST('1 ' || :bucket AS interval)) AS g(t) LEFT JOIN hits h ON h.t = g.t ORDER BY g.t",
        ).bind("bucket", bucket).bind("from", from.utc()).bind("to", to.utc()).map { r, _ -> ApiPoint(r.instant("t"), r.count("n"), r.count("e5")) }.flow().toList()
        return db.sql(
            "SELECT count(*) AS n, count(*) FILTER (WHERE status BETWEEN 400 AND 499) AS e4, count(*) FILTER (WHERE status >= 500) AS e5, $P50 AS p50, $P95 AS p95 $IN_PERIOD",
        ).bind("from", from.utc()).bind("to", to.utc())
            .map { r, _ -> ApiHealth(r.count("n"), r.count("e4"), r.count("e5"), r.count("p50"), r.count("p95"), series, routes, callers) }.awaitOne()
    }

    override suspend fun list(from: Instant, status: StatusRange?, before: Long?, limit: Int): List<RecordedRequest> =
        db.sql("SELECT * FROM observability.request_log WHERE created_at >= :from AND status BETWEEN :min AND :max AND id < :before ORDER BY id DESC LIMIT :limit")
            .bind("from", from.utc()).bind("min", status?.from ?: 0).bind("max", status?.to ?: 999).bind("before", before ?: Long.MAX_VALUE).bind("limit", limit)
            .map { r, _ ->
                RecordedRequest(
                    r.count("id"),
                    RequestLog(
                        r.get("request_id", UUID::class.java)!!, Caller.valueOf(r.text("caller")!!), r.text("client"), r.get("organization_id", UUID::class.java), r.text("method")!!,
                        r.text("route")!!, r.count("status").toInt(), r.count("duration_ms").toInt(), r.text("error"), r.instant("created_at"),
                    ),
                )
            }.flow().toList()

    override suspend fun prune(before: Instant) {
        do {
            val n = db.sql("DELETE FROM observability.request_log WHERE id IN (SELECT id FROM observability.request_log WHERE created_at < :before LIMIT $BATCH)")
                .bind("before", before.utc()).fetch().awaitRowsUpdated()
        } while (n == BATCH)
    }

    private fun Instant.utc(): OffsetDateTime = atOffset(ZoneOffset.UTC)
    private fun Readable.count(name: String): Long = get(name, Long::class.javaObjectType) ?: 0
    private fun Readable.text(name: String): String? = get(name, String::class.java)
    private fun Readable.instant(name: String): Instant = get(name, OffsetDateTime::class.java)!!.toInstant()

    private companion object {
        const val BATCH = 10_000L
        const val IN_PERIOD = "FROM observability.request_log WHERE created_at >= :from AND created_at < :to"
        const val P50 = "CAST(percentile_cont(0.5) WITHIN GROUP (ORDER BY duration_ms) AS bigint)"
        const val P95 = "CAST(percentile_cont(0.95) WITHIN GROUP (ORDER BY duration_ms) AS bigint)"
    }
}
