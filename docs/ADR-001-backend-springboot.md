> **Nota 2026-11-26 (ADR-006):** ya no existe Keycloak ni ningún otro proveedor de identidad externo; lo que este documento diga sobre él es histórico. Las cuentas de servicio las emite Management (`SERVICE_ACCOUNTS.md`).

# ADR-001 — Backend de STUVVION Management: Spring Boot (no Ktor)

> **Actualización (ADR-003):** el IdP es Keycloak (Spring Authorization Server no soporta WebFlux); Management es solo servidor de recursos. El resto de la decisión sigue vigente.

Estado: propuesto, listo para aprobación · Fecha: 2026-11-07

## Decisión
Backend de Management = **Kotlin + Spring Boot 4.1.x** (monolito modular), **JDK 25 LTS** (mínimo 21), **PostgreSQL**, Gradle Kotlin DSL.
Ktor queda descartado para este backend. Puede reevaluarse para servicios pequeños y aislados si algún día hay una justificación medible.

## Por qué Spring Boot y no Ktor
| Criterio | Spring Boot | Ktor | Peso en Management |
|---|---|---|---|
| Servidor OIDC/OAuth2 propio (identidad central) | **Spring Authorization Server** oficial | No hay equivalente; habría que escribirlo o integrar Keycloak | Crítico |
| Seguridad (RBAC, method security, CSRF, MFA hooks) | Spring Security, auditada y estándar | Plugins de auth básicos; el resto es a mano | Crítico |
| Límites de módulo verificables | Spring Modulith | No existe | Alto |
| Migraciones, validación, OpenAPI, Micrometer/OTel, Actuator | Integrados o con starters oficiales | Se ensamblan una a una | Alto |
| Pruebas multi-tenant con BD real | Testcontainers + `@ServiceConnection` | Posible, más manual | Alto |
| Rendimiento | Hilos virtuales (JDK 21+) y WebFlux; suficiente | Algo menor arranque/memoria | Bajo: es un plano de control limitado por BD e I/O |
| Estabilidad / soporte | Ciclo de soporte publicado y larga trayectoria | Estable, ecosistema más pequeño | Alto |

Conclusión: la ventaja de Ktor (arranque y memoria) no compensa tener que construir identidad, seguridad y auditoría, que son el núcleo de Management. El requisito de rendimiento se cubre con hilos virtuales, pool de conexiones bien dimensionado y caché; se validará con pruebas de carga en Fase 4 **[P]**.

## Versiones (verificadas por búsqueda, 2026-11-07; confirmar el parche al generar el proyecto)
- Spring Boot 4.1.0 (10-jun-2026), OSS hasta jul-2027 (estimado). 4.0.x termina OSS el 31-dic-2026, por eso se elige 4.1.
- 4.1 soporta Java 17–26 y añade soporte de Kotlin 2.3.
- Spring Boot 3.5 llegó a fin de soporte OSS el 30-jun-2026: no usar.
- Fuente: https://www.herodevs.com/blog-posts/spring-boot-versions-eol-dates-and-latest-releases-april-2026
- **[P]** Elegir el último parche 4.1.x en el generador; comprobar que Gradle, Kotlin y el JDK elegido sean compatibles.

## Estructura inicial (monolito modular, paquete base a definir)
```
stuvvion-management/
  app/                      # arranque, configuración, seguridad transversal
  modules/
    identity/               # usuarios globales, sesiones, OIDC, MFA
    organizations/          # organizaciones, tenants, membresías
    applications/           # catálogo de aplicaciones STUVVION
    plans/  subscriptions/  entitlements/
    usage/                  # ingesta idempotente de consumo
    billing/
    integrations/           # catálogo y activación
    audit/  approvals/  incidents/
    platform-admin/         # Super Admin, impersonación
  contracts/                # OpenAPI y esquemas de eventos versionados
```
Reglas: un módulo solo depende de otro por su API pública; Spring Modulith verifica los límites en CI. Se parte con `identity`, `organizations`, `applications`, `audit`; el resto se agrega por fases.

## Consecuencias
- Un solo backend autoritativo para identidad, planes, entitlements, consumo y auditoría; Laravel pasa a ser cliente.
- Costo: equipo con experiencia PHP necesita ramp-up en JVM/Kotlin.
- Hashes de contraseña de Laravel (bcrypt/argon2) requieren un verificador de migración transitorio con fecha de retiro.

## Retiro / reversibilidad
Si Spring Boot resultara inviable, los contratos OpenAPI y de eventos son independientes del framework; se reemplaza la implementación sin tocar a los clientes.
