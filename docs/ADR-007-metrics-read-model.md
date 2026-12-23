# ADR-007: Read-only aggregate adapter for platform metrics

**Context.** The admin dashboard needs counts and totals across organizations, subscriptions, invoices, payments and usage. Subscriptions are only listable per organization, so the client would do N+1 calls over sampled first pages (100 items), giving wrong totals.

**Decision.** New `metrics` context with one endpoint, `GET /api/v1/platform/metrics/summary?period=YYYY-MM` (default: current UTC month). Aggregation (`GROUP BY`) runs in PostgreSQL through a single read-only adapter, `R2dbcMetricsReader`. This is the one documented exception to "no context reads another context's tables": SELECT-only, no writes, no row-level data returned, nothing cached.

**Authorization.** Any of `organizations:read`, `subscriptions:read`, `billing:read`, `usage:read:platform` opens the route; each section is returned only if the token holds its scope (`billing:read` covers invoices and payments). Sections without scope are omitted.

**Consequences.** Totals are exact and the dashboard makes one call. Schema changes in the five source tables must be mirrored in the reader. If load grows, move to a materialized view refreshed by the scheduler.

**Extension (observability).** `observability.R2dbcBusinessHealthReader` follows the same rule for the health screen: aggregate, SELECT-only counts over `payments.payment`, `payments.refund`, `billing.tax_document` and `incidents.incident`. It requires `platform:operate`.
