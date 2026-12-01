# PRODUCTION_READINESS — STUVVION (actualizado 2026-11-30)

Procedimiento de salida: [GO_LIVE.md](GO_LIVE.md).

Estados: **CUMPLE** (con evidencia) · **NO CUMPLE** · **NO VERIFICADO** (con motivo y cómo comprobarlo).
Evidencia disponible: lectura estática, `tree-sitter` (sintaxis Kotlin), `php -l`, y los resultados que el propietario ejecutó (186 unit + 25 integración antes de esta rama). **Nada de lo cambiado en esta rama se ha compilado ni probado.**

| # | Criterio | Estado | Evidencia / cómo verificar |
|---|---|---|---|
| 1 | Un único servicio de identidad, sin marca de terceros | **CUMPLE (código)** / NO VERIFICADO (ejecución) | ADR-006; sin referencias a Keycloak en código/compose/ops de Management (grep). Verificar: `./gradlew test integrationTest`, arrancar y llamar `/api/v1/oauth/token` |
| 2 | Atomicidad de intentos fallidos (admin, cliente, servicio) | NO VERIFICADO | `FailedLoginAtomicityIntegrationTest` (Testcontainers) — ejecutar |
| 3 | Límite BCrypt 72 bytes en alta/cambio/reset | NO VERIFICADO | `PasswordByteLimitTest` — ejecutar |
| 4 | Impersonación exige aprobación en prod (y protege a todo admin) | **CUMPLE (config)** / NO VERIFICADO | `application.properties` default `true`; `AdminDirectoryGuardTest` |
| 5 | Lock distribuido con renovación de lease | **CUMPLE (código)** | `R2dbcDistributedLock` con heartbeat; añadir test de integración (pendiente) |
| 6 | Secretos fuera del repositorio | **NO CUMPLE** | Los zips contienen `.env` con valores reales (CMS, management, `webApp/.env.production`). Rotar y sacar del control de versiones |
| 7 | CI compila y prueba backend + escaneo de secretos | NO VERIFICADO | `.github/workflows/ci.yml` (management) escrito; falta para CMS, Commerce y KMP |
| 8 | Versiones flexibles (JDK/PHP) | **CUMPLE (config)** | `ARG JAVA_VERSION`, `-PjavaVersion`/`JAVA_VERSION`, variable de repo `JAVA_VERSION`; PHP: ver abajo |
| 9 | Panel de cliente en las 3 plataformas | **CUMPLE (código)** / NO VERIFICADO | Web `/portal/*`, Android `CustomerScreens`, iOS `CustomerViews`: apps+SSO, planes, facturas+pago alojado, equipo, cuenta. Sin compilar ni probar contra backend |
| 10 | Login del frontend contra el servicio propio | **CUMPLE (código)** / NO VERIFICADO (ejecución) | KMP reescrito: `AuthApi`+`SessionManager` (admin, cliente, MFA); Android/iOS/Web sin OIDC (grep). Web: `tsc --noEmit` OK con stub; Kotlin/Swift sin compilar. Verificar: `./gradlew :sharedLogic:allTests :androidApp:assembleDevDebug`, `pnpm build`, Xcode build |
| 11 | Pasarela real Nuvei (prioritaria) y Stripe en Commerce | **NO CUMPLE** | Solo `sandbox` en Commerce; Management ya tiene adaptadores Nuvei/Stripe para sus facturas |
| 12 | Panel de Commerce en KMP | **NO CUMPLE** | No existe |
| 13 | Suite del CMS (Pest) | NO VERIFICADO | Requiere PHP ≥ 8.4.1 + `composer install` |
| 14 | Prueba de carga con objetivos | NO VERIFICADO | `ops/loadtest/k6-management.js` escrito (token, login, fuerza bruta); falta ejecutarlo en staging y medir CMS/Commerce |
| 15 | Backups con restauración probada, observabilidad, runbooks | NO VERIFICADO | `docs/BACKUP_RESTORE.md` (objetivos RPO/RTO, simulacro); falta ejecutar el simulacro de restauración |
| 16 | Firma y publicación App Store / Google Play | NO CUMPLE | Sin certificados/perfiles; sin app de cliente |

## Objetivos de carga acordados (elegidos por seguridad: conservadores, con ataque simulado)
| Flujo | Carga sostenida | p95 | Error | Nota de seguridad |
|---|---|---|---|---|
| Login admin/cliente (BCrypt coste 12) | 20 RPS (picos 60 durante 30 s) | ≤ 600 ms | < 0,5 % | Con 1 000 intentos/min contra una cuenta: debe bloquearla y no degradar al resto |
| `POST /oauth/token` | 100 RPS agregados (30/min por IP) | ≤ 100 ms | < 0,1 % | 429 sin consumir CPU de hash; respuesta idéntica ante fallos |
| SSO: `tenant/apps/*/launch` + `sso/validate` | 100 RPS | ≤ 150 ms | < 0,1 % | Código de un solo uso: la reutilización concurrente debe canjear exactamente 1 vez |
| Checkout (Commerce, saga) | 50 RPS (picos 200 durante 60 s) | ≤ 800 ms | < 0,1 % | Cero sobreventa con N compradores concurrentes del mismo SKU; webhooks repetidos/desordenados idempotentes |
| Lectura GraphQL/REST del CMS | 300 RPS | ≤ 250 ms | < 0,1 % | Sin fuga entre equipos/tenants |
Se ajustarán con la primera medición real; un objetivo no medido no cuenta como cumplido.

## Versiones (flexibles)
- Java: `JAVA_VERSION` (build arg / variable de CI / `-PjavaVersion`), defecto 25.
- PHP (CMS): `composer.json` debe declarar `"php": "^8.4"` (el `composer.lock` ya exige ≥ 8.4.1); la imagen se parametriza con `ARG PHP_VERSION=8.4` y el CI con variable `PHP_VERSION`. **Pendiente de aplicar en el CMS** (su Dockerfile/CI no se tocó todavía).

## Veredicto Management (2026-11-30): **NO-GO hasta ejecutar las puertas de GO_LIVE §1**
Alcance de código completo; falta evidencia de ejecución (tests, build de imagen, pagos sandbox, carga, restauración) y rotar los secretos que estuvieron en zips (#6). Cuando las puertas 1–7 de GO_LIVE pasen y los secretos estén rotados, Management pasa a **GO** (con los riesgos residuales de GO_LIVE §8).
Commerce y el panel de Commerce se evalúan en su propio repositorio (ver su `docs/roadmap`).
