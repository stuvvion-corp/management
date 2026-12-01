# Pruebas

| Comando | Qué ejecuta | Requiere |
|---|---|---|
| `./gradlew test` | unitarias + ArchUnit (estructura hexagonal) + contratos de servicios | JDK 25 |
| `./gradlew integrationTest` | PostgreSQL real (migraciones, triggers, permisos, SQL) y Redis real (caché, rate limit, fail-open) con Testcontainers | Docker |
| `./gradlew build` | compila + `test` | JDK 25 |

Cobertura actual: servicios de organizaciones/planes/entitlements/consumo/facturación, códecs de caché, caché Caffeine, rate limiter, mapa de roles, particiones de auditoría, reglas ArchUnit (aislamiento entre contextos y estructura), vigilancia de SQL sin concatenación, integración Postgres y Redis.
**Estado de verificación:** el código se generó sin acceso a Maven/Docker; lo comprobado fuera de Gradle fue (a) que no queden referencias rotas a tipos del proyecto y (b) el ida y vuelta de los códecs con un compilador local. **El primer `./gradlew build` en tu máquina es la validación real**; envía los primeros errores si aparecen.
Pendiente: pruebas de carga, pruebas de aislamiento HTTP extremo a extremo (tenant A/B) con `WebTestClient`, pruebas de contrato OpenAPI.
