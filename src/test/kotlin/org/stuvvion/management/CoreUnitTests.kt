package org.stuvvion.management

import java.time.Instant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.stuvvion.management.audit.application.support.MetadataJson
import org.stuvvion.management.organizations.domain.model.Slug
import org.stuvvion.management.shared.adapter.input.web.CursorCodec
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.shared.domain.util.Uuid7

class CoreUnitTests {

    @Test
    fun `uuid7 tiene version 7, variante RFC y orden temporal`() {
        val a = Uuid7.next(Instant.parse("2026-01-01T00:00:00Z"))
        val b = Uuid7.next(Instant.parse("2026-01-01T00:00:01Z"))
        assertEquals(7, a.version())
        assertEquals(2, a.variant())
        assertTrue(a.toString() < b.toString())
    }

    @Test
    fun `slug rechaza payloads de inyeccion y formatos invalidos`() {
        listOf("x'; DROP TABLE organizations;--", "-abc", "abc-", "A B", "", "a".repeat(64), "../etc").forEach {
            assertThrows(InvalidInputException::class.java) { Slug.of(it) }
        }
        assertEquals("mi-empresa-1", Slug.of("  Mi-Empresa-1 ").value)
    }

    @Test
    fun `cursor es ida y vuelta y rechaza basura`() {
        val at = Instant.parse("2026-11-07T11:00:00.123456Z")
        val id = Uuid7.next(at)
        assertEquals(at to id, CursorCodec.decode(CursorCodec.encode(at, id)))
        listOf("%%%", "YWJj", "").forEach {
            assertThrows(InvalidInputException::class.java) { CursorCodec.decode(it) }
        }
    }

    @Test
    fun `metadata json escapa comillas y saltos de linea`() {
        val json = MetadataJson.of(mapOf("k" to "va\"lor\n</script>"))
        assertEquals("""{"k":"va\"lor\n</script>"}""", json)
    }
}
