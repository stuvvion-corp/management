> **Nota 2026-11-26 (ADR-006):** ya no existe Keycloak ni ningún otro proveedor de identidad externo; lo que este documento diga sobre él es histórico. Las cuentas de servicio las emite Management (`SERVICE_ACCOUNTS.md`).

# Arquitectura — STUVVION Management (backend)

Plano de control de STUVVION: organizaciones, catálogo de aplicaciones, planes versionados (públicos y privados Enterprise), suscripciones, entitlements, consumo, facturación y auditoría. **Kotlin 2.3 · Spring Boot 4.1 · WebFlux + corrutinas · R2DBC · PostgreSQL 17 · Redis 7 · Keycloak 26 (IdP) · JDK 25.**
Management es **recurso protegido** (valida JWT); la identidad la emite el propio Management (ADR-006). CMS/Ecommerce/Owner son clientes de esta API.

```mermaid
flowchart LR
  Owner[STUVVION Owner KMP] -->|login propio + JWT| Caddy
  Apps[StuvGraph / StuvCommerce / ...] -->|client_credentials + JWT| Caddy
  Caddy[Caddy TLS] --> API[Management API<br/>Spring Boot WebFlux]
  API -->|R2DBC| PG[(PostgreSQL)]
  API -->|cache + rate limit<br/>fail-open| Redis[(Redis)]
  API -.->|JWKS| KC[JWKS propio]
  Caddy --> KC
  Prom[Prometheus] -->|/actuator/prometheus| API
  Prom --> PGX[postgres-exporter] --> PG
  Prom --> RX[redis-exporter] --> Redis
  Graf[Grafana] --> Prom
```

## Estilo: hexagonal por contexto (monolito modular)
Contextos: `organizations`, `catalog`, `audit`, `plans`, `entitlements`, `usage`, `billing`, más `shared` (núcleo compartido) y `config` (único lugar de cableado). ArchUnit hace cumplir las reglas en cada build (`ArchitectureTest`, `UsageBillingArchitectureTest`, `HexagonalStructureArchitectureTest`).

### Dónde vive cada tipo (un tipo por archivo)
```
<contexto>/
  domain/
    model/            entidades, value objects, enums, sealed
    service/          reglas de dominio puras (*Rules)
  application/
    port/input/       casos de uso (SOLO interfaces)
    port/output/      puertos de salida (SOLO interfaces)
    command/          entradas de casos de uso que cambian estado (*Command, *Input)
    query/            consultas y cursores (*Query, *Cursor)
    result/           salidas de casos de uso (*Page, *Result)
    service/          implementación de los casos de uso (*Service)
    support/          utilidades internas de aplicación
  api/                contrato PÚBLICO hacia otros contextos (interfaces)
    model/            vistas de ese contrato
  adapter/
    input/web/
      controller/     @RestController (solo HTTP; sin lógica)
      dto/request/    *Request (validación Bean Validation)
      dto/response/   *Response
      mapper/         extensiones dominio → Response
    input/scheduler/  tareas programadas (audit)
    output/persistence/  R2DBC (SQL explícito)
    output/cache/     decoradores de lectura + códec de Redis
    output/access/    adaptadores hacia otras APIs de contexto
shared/               Actor, excepciones, Uuid7, PlatformRoleScopes, TransactionRunner,
                      ReactiveCache (Caffeine/Redis), RateLimit, ApiExceptionHandler, CursorCodec
config/               Wiring*, Security, Cache, Operations, OpenApi
```

### Reglas verificadas por ArchUnit
1. `domain` sin Spring/Jakarta/R2DBC ni capas externas; `application` sin framework ni adaptadores.
2. Adaptadores de entrada no tocan adaptadores ni puertos de salida; los de salida no tocan los de entrada.
3. Entre contextos solo se usa `*.api` (ej.: `plans` no importa `entitlements.domain`).
4. `port.input`/`port.output` solo contienen interfaces; los `@RestController` solo viven en `controller`; los DTO no dependen de controladores ni puertos; ninguna clase termina en `Dto`.

## Flujo de una petición
`Caddy → RateLimitWebFilter (tras autenticación) → Security (JWT, audiencia, scopes) → Controller → caso de uso (port.input) → Service → puerto de salida → R2DBC/Redis`. Errores: `ApiExceptionHandler` (RFC 7807 `application/problem+json`). Transacciones: `TransactionRunner` (nunca `@Transactional` en aplicación).

## Fuentes autoritativas
| Dato | Dueño |
|---|---|
| Organizaciones, catálogo, planes/versiones, suscripciones, entitlements, consumo, tarifas, facturas, auditoría | Management (este backend) |
| Contenido CMS / productos Ecommerce | Cada producto |
| Identidad y credenciales | Management (ADR-006) |

## Decisiones
ADR-001 Spring Boot vs Ktor · ADR-002 hexagonal/WebFlux/R2DBC · ADR-003 (histórico, sustituido por ADR-006) · ADR-004 Redis y rate limit · ADR-005 observabilidad y despliegue.
