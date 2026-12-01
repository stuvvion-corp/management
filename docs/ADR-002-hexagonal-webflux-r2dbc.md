# ADR-002 — Hexagonal + WebFlux + R2DBC (Management)

Estado: aceptado · Complementa ADR-001 (Spring Boot, no Ktor).

## Decisiones
1. **Hexagonal por contexto** (`organizations`, `catalog`, `audit`): `domain` y `application` sin framework; adaptadores `input`/`output`; el cableado vive solo en `config/WiringConfig`. Se hace cumplir con ArchUnit en CI.
2. **WebFlux de extremo a extremo.** Controladores con corrutinas Kotlin sobre Reactor; prohibido añadir `spring-boot-starter-web`, JPA o JDBC en runtime. Flyway es la única excepción JDBC (solo migra al arranque).
3. **R2DBC con `DatabaseClient`** (sin ORM): SQL explícito y revisable, sin N+1 ni cargas perezosas.
4. **Consultas**: texto SQL constante + `bind`; keyset `(created_at, id)` con índice que coincide con el `ORDER BY`; sin `OFFSET`; límite de página acotado; índices justificados en las migraciones.
5. **Caché**: decorador en el adaptador de salida (lectura), con TTL y tamaño máximo; la escritura nunca pasa por la caché y evicta.
6. **Auditoría** como contexto propio con API mínima (`audit.api`); `organizations` solo depende de esa API.
7. **Una BD, un esquema por contexto**; ningún contexto lee tablas de otro. Roles separados para migrar y para operar.

## Consecuencias
- Más código de mapeo manual que con JPA; a cambio, rendimiento predecible y auditabilidad del SQL.
- Transacciones reactivas: usar `TransactionRunner`, nunca `@Transactional` en la capa de aplicación.
- Cambiar de caché (Caffeine↔Redis, ver ADR-004) o añadir un contexto nuevo no toca dominio ni aplicación.
- Nombres: `input`/`output` (no `in`/`out`, palabras reservadas de Kotlin). Un tipo por archivo; ver docs/ARCHITECTURE.md para la carpeta de cada tipo.

## Pendiente de validar
Primer `./gradlew build` y `./gradlew integrationTest` en la máquina del equipo (ver docs/TESTING.md).
