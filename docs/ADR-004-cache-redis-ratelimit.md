# ADR-004 — Caché con Redis (producción) y límite de tasa

Estado: aceptado · Complementa ADR-002 (decorador de caché en el adaptador de salida).

## Contexto
Con varias instancias, Caffeine (en proceso) mantiene copias independientes: una invalidación en una instancia no llega a las otras y los entitlements pueden estar obsoletos hasta el TTL. Producción requiere caché compartida y un límite de tasa común.

## Decisión
1. Contrato único `ReactiveCache<K,V>` (`getOrLoad`, `invalidate` suspendido) con dos implementaciones: `CaffeineReactiveCache` (dev/tests) y `RedisReactiveCache` (prod). Se elige con `management.cache.provider=caffeine|redis`; `CacheFactory` es el único punto que conoce ambas.
2. **Fail-open**: timeout de 250 ms por comando; ante error o valor corrupto se registra un aviso y se sirve desde PostgreSQL. Redis es optimización, no dependencia de disponibilidad. Redis queda fuera del readiness.
3. **Serialización explícita** (`CacheCodec` + kotlinx.serialization JSON, sobre con versión `v`): sin reflexión ni tipado polimórfico; un cambio de esquema invalida entradas antiguas. Un codec por tipo cacheado (organización, aplicaciones, entitlements, métricas).
4. Claves `mgmt:cache:<namespace>:<clave>`; TTL = el configurado por caché (entitlements 30 s < validez del snapshot 2 min). Las ausencias no se cachean. La escritura nunca pasa por la caché: se invalida tras el commit.
5. **Rate limit**: puerto `RateLimiter` (ventana fija, 1 min) con `RedisRateLimiter` (INCR+EXPIRE, fail-open) o `InMemoryRateLimiter`; `RateLimitWebFilter` (después de la autenticación) por principal o IP; cupos separados: lectura 600/min, escritura 120/min, ingesta de consumo 3000/min. Respuesta 429 con `Retry-After`.
6. Redis con `maxmemory-policy allkeys-lru`, `appendonly yes` y contraseña; solo red interna.

## Consecuencias
- Una carrera invalidación/carga puede escribir un valor previo; el TTL corto la acota (aceptado).
- Single-flight es por instancia; varias instancias pueden cargar la misma clave a la vez.
- Ventana fija permite ráfagas de hasta 2× en el cambio de ventana; suficiente para protección básica (no es facturación).
