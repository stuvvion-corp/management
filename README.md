# STUVVION Management

Internal control plane of the STUVVION platform: governance, oversight, billing, payments, security, privacy and auditing for every product in the ecosystem.

**Kotlin 2.3 · Spring Boot 4.1.x · WebFlux · Coroutines · R2DBC · PostgreSQL 17 · Redis 7 · Flyway · JDK 25**

> Internal tool. Not a product for end customers.
> Status documented as of **November 22, 2026** · migrations **V1–V21**.

---

## Contents

1. [Overview](#1-overview)
2. [Technology stack](#2-technology-stack)
3. [Architecture](#3-architecture)
4. [Database](#4-database)
5. [Migrations](#5-migrations)
6. [Security and authentication](#6-security-and-authentication)
7. [Main flows](#7-main-flows)
8. [Environment configuration](#8-environment-configuration)
9. [Local development](#9-local-development)
10. [Gradle commands](#10-gradle-commands)
11. [Testing and quality](#11-testing-and-quality)
12. [Observability](#12-observability)
13. [Caching and rate limiting](#13-caching-and-rate-limiting)
14. [High availability](#14-high-availability)
15. [Production](#15-production)
16. [Database reset](#16-database-reset)
17. [Troubleshooting](#17-troubleshooting)
18. [Current status](#18-current-status)
19. [Pending work](#19-pending-work)
20. [Development conventions](#20-development-conventions)
21. [Further documentation](#21-further-documentation)
22. [Project information](#22-project-information)

---

## 1. Overview

**STUVVION Management** centralizes the governance, oversight, security and control operations of STUVVION products and services.

### Capabilities

| Domain | Capabilities |
|---|---|
| **Governance** | Organizations, application catalog, versioned plans (public and private), subscriptions, entitlements |
| **Usage and billing** | Idempotent usage ingestion, invoicing, recurring and usage-based integration charges |
| **Payments** | Stripe and Nuvei (hosted page, signed webhooks), refunds with dual approval, reconciliation and settlement reconciliation |
| **Platform operations** | Four-eyes approvals, opaque-token impersonation, incidents and alerts, push (FCM) with outbox, integration catalog and activation |
| **Security** | Built-in administrator access (login, TOTP 2FA, recovery, sessions), JWT for apps and service accounts, scopes, rate limiting |
| **Privacy (LOPDP)** | Record of processing activities, data subject requests, breach register, retention-based purging |
| **Auditing** | Append-only events partitioned by month with a maintenance job |
| **Operations** | Application high availability, metrics, traces, logs and alerts |

---

## 2. Technology stack

| Technology | Responsibility |
|---|---|
| Kotlin 2.3 | Main language |
| JDK 25 | Runtime and compilation |
| Spring Boot 4.1.x · WebFlux · Netty | Framework and reactive HTTP server |
| Kotlin Coroutines | Asynchrony |
| PostgreSQL 17 · R2DBC | Database and reactive access |
| Flyway | Versioned migrations |
| Redis 7 | Distributed cache and rate limiting (fail-open) |
| Caffeine | Local cache (default in dev) |
| Micrometer · Prometheus · Alertmanager · Grafana | Metrics, alerts and dashboards |
| OpenTelemetry · Tempo · Loki · Alloy | Traces and logs |
| Caddy | Reverse proxy, automatic TLS, load balancing |
| Stripe · Nuvei | Payment gateways |
| Firebase Cloud Messaging | Push |
| Gradle Kotlin DSL | Build |
| JUnit 5 · Testcontainers · ArchUnit | Testing, integration, architecture |

### Technical principles

- Reactive end to end.
- Hexagonal architecture, modular by context.
- Parameterized SQL; UUID as identifier (UUIDv7 generated in `shared`).
- Versioned migrations; no permanent manual changes.
- Explicit authorization, deny by default.
- Auditing restricted to inserts only.
- One type per file, enforced by ArchUnit.

---

## 3. Architecture

### 3.1. Platform view

```mermaid
---
title: STUVVION Management · Platform architecture
---
flowchart TD
    classDef client fill:#F1F3F5,stroke:#7A8794,color:#354453
    classDef edge fill:#F3ECFF,stroke:#8064B5,color:#493477
    classDef app fill:#EAF3FF,stroke:#3978B9,color:#173F68
    classDef data fill:#FFF1DF,stroke:#E58A32,color:#784313
    classDef ext fill:#FCE8E8,stroke:#C0504D,color:#7A1F1D
    classDef obs fill:#E5F6F8,stroke:#2696A5,color:#15545D

    subgraph L1["CLIENTS"]
        direction TB
        OWNER["Owner (KMP)<br/>Administration console"]
        APPS["STUVVION apps<br/>CMS · Ecommerce · ERP · Fit · Fact"]
    end

    CADDY["Caddy<br/>Automatic TLS · least_conn balancing"]

    subgraph L2["MANAGEMENT API · replicas 1..N"]
        direction TB
        SEC["Spring Security<br/>Admin session + 2FA · JWT · Scopes"]
        CTX["Functional contexts<br/>organizations · catalog · plans · entitlements<br/>usage · billing · audit · platform · privacy"]
        SEC -->|"authorized request"| CTX
    end


    subgraph L3["DATA"]
        direction TB
        PG[("PostgreSQL 17<br/>one schema per context")]
        REDIS[("Redis 7<br/>cache · rate limit")]
    end

    subgraph L4["EXTERNAL SERVICES"]
        direction TB
        PAY["Stripe · Nuvei<br/>payments and webhooks"]
        FCM["Firebase Cloud Messaging<br/>push"]
    end

    subgraph L5["OBSERVABILITY"]
        direction TB
        PROM["Prometheus · Alertmanager"]
        TRACE["Alloy → Tempo · Loki"]
        GRAF["Grafana"]
    end

    OWNER -->|"HTTPS · admin session"| CADDY
    APPS -->|"HTTPS · JWT client credentials"| CADDY
    CADDY -->|"proxy + health check"| SEC
    CTX -->|"R2DBC · parameterized SQL"| PG
    CTX -.->|"fail-open"| REDIS
    CTX -->|"charges · refunds"| PAY
    PAY -->|"signed webhooks"| CADDY
    CTX -->|"push outbox"| FCM
    CTX -.->|"metrics + OTLP + logs"| PROM
    PROM --> GRAF
    TRACE --> GRAF
    PROM -->|"alert webhook"| CADDY

    class OWNER,APPS client
    class CADDY edge
    class SEC,CTX app
    class PG,REDIS data
    class PAY,FCM ext
    class PROM,TRACE,GRAF obs
```

> **Identity separation.** Administrators, customers and app service accounts authenticate only against Management (ADR-006): there is no other identity provider.

### 3.2. Project structure

```text
src/
├── main/
│   ├── kotlin/org/stuvvion/management/
│   │   ├── organizations/
│   │   ├── catalog/
│   │   ├── plans/
│   │   ├── entitlements/
│   │   ├── usage/
│   │   ├── billing/
│   │   ├── audit/
│   │   ├── shared/
│   │   └── config/
│   └── resources/
│       ├── application.yml
│       ├── application-dev.yml
│       └── db/migration/
│           ├── V1 … V21 (*.sql)
│           └── afterMigrate__grants.sql
└── test/kotlin/org/stuvvion/management/
ops/                  # DB roles, Alertmanager, Prometheus, Grafana
docs/                 # further documentation
docker-compose.dev.yml · .prod.yml · .ha.yml · .observability.yml
```

### 3.3. Internal structure of each context

```text
<context>/
├── domain/
│   ├── model/
│   └── service/
├── application/
│   ├── port/{input,output}/
│   ├── command/
│   ├── query/
│   ├── result/
│   └── service/
├── api/
│   └── model/                    # public contract between contexts
└── adapter/
    ├── input/
    │   ├── web/{controller,dto/request,dto/response,mapper}/
    │   └── scheduler/
    └── output/{persistence,cache,access}/
```

Which subpackages exist depends on each context. One type per file.

### 3.4. Hexagonal architecture

```mermaid
---
title: Hexagonal architecture · Ports and Adapters
---
flowchart TD
    classDef ext fill:#F1F3F5,stroke:#7A8794,color:#354453
    classDef input fill:#EAF3FF,stroke:#3978B9,color:#173F68
    classDef app fill:#E8F1FC,stroke:#3978B9,color:#173F68
    classDef domain fill:#FFF0DF,stroke:#E58A32,color:#784313,stroke-width:2px
    classDef output fill:#E8F5E9,stroke:#3F9142,color:#205C2A

    CLIENT["HTTP client<br/>Owner · Apps · Webhooks"]

    subgraph IN["INPUT ADAPTERS"]
        direction TB
        CTRL["WebFlux controllers<br/>Schedulers"]
        DTO["Request / response DTOs<br/>Mappers"]
        CTRL -->|"converts"| DTO
    end

    subgraph APP["APPLICATION"]
        direction TB
        PIN["Input ports<br/>Use cases"]
        SVC["Application services<br/>Orchestration and transactions"]
        POUT["Output ports<br/>Contracts"]
        PIN -->|"implemented by"| SVC
        SVC -->|"depend on"| POUT
    end

    subgraph DOM["DOMAIN"]
        direction TB
        MODEL["Models and entities"]
        RULES["Rules and invariants<br/>Domain services"]
    end

    subgraph OUT["OUTPUT ADAPTERS"]
        direction TB
        REPO["R2DBC persistence"]
        CACHE["Caffeine / Redis cache"]
        EXT["Integrations<br/>Stripe · Nuvei · FCM"]
    end

    DB[("PostgreSQL 17")]
    SRV["External services"]

    CLIENT -->|"HTTP"| CTRL
    DTO -->|"invokes"| PIN
    SVC -->|"applies rules"| MODEL
    SVC -->|"validates invariants"| RULES
    POUT -.->|"implemented by"| REPO
    POUT -.->|"implemented by"| CACHE
    POUT -.->|"implemented by"| EXT
    REPO -->|"SQL"| DB
    EXT -->|"HTTPS"| SRV

    class CLIENT,SRV ext
    class CTRL,DTO input
    class PIN,SVC,POUT app
    class MODEL,RULES domain
    class REPO,CACHE,EXT output
    class DB domain
```

### 3.5. Responsibility of each layer

| Layer | Contents | Constraints |
|---|---|---|
| **Domain** | Entities, rules, invariants, exceptions, domain services | No Spring, persistence or adapters |
| **Application** | Ports, commands, queries, results, services, transactional orchestration | No concrete adapters |
| **Input Adapter** | Controllers, DTOs, mappers, schedulers | Delegate to input ports |
| **Output Adapter** | R2DBC, cache, access to external services | Implement output ports |
| **Shared** | Errors, actor identity, UUIDv7, asynchronous cache, transaction runner, distributed lock | Nothing context-specific |
| **Config** | Security, infrastructure, beans, port ↔ adapter wiring | Outside the domain |

### 3.6. Dependency rules

1. Domain does not import Spring or persistence classes.
2. Application does not import concrete adapters.
3. Adapters implement ports defined by Application.
4. A context does not access the internal adapters of another.
5. Dependencies between contexts use explicit contracts (`api/`).
6. `config` wires the implementations.

ArchUnit enforces these rules on every build.

### 3.7. Functional contexts

```mermaid
---
title: Functional contexts and conceptual dependencies
---
flowchart TD
    classDef core fill:#EAF3FF,stroke:#3978B9,color:#173F68
    classDef platform fill:#F0EAFE,stroke:#8064B5,color:#493477
    classDef audit fill:#E8F5E9,stroke:#3F9142,color:#205C2A
    classDef cross fill:#FFF0DF,stroke:#E58A32,color:#784313

    subgraph CORE["BUSINESS"]
        direction TB
        ORG["Organizations"]
        CAT["Catalog"]
        PLAN["Plans"]
        ENT["Entitlements"]
        USG["Usage"]
        BIL["Billing"]
    end

    subgraph PLT["PLATFORM"]
        direction TB
        OPS["Platform operations<br/>approvals · impersonation · incidents<br/>push · integrations"]
        PAYM["Payments<br/>Stripe · Nuvei · refunds · reconciliation"]
        PRIV["Privacy<br/>RoPA · data subjects · breaches"]
        ADM["Admin access<br/>login · 2FA · sessions"]
    end

    AUD["Audit<br/>append-only events"]
    CROSS["Shared · Config<br/>cross-cutting"]

    ORG -->|"organization identity"| ENT
    CAT -->|"available applications"| ENT
    PLAN -->|"plans and features"| ENT
    ENT -->|"contracted limits"| USG
    USG -->|"metered usage"| BIL
    PLAN -->|"prices"| BIL
    BIL -->|"invoices to collect"| PAYM
    OPS -->|"integration charges"| BIL
    CORE -.->|"audit events"| AUD
    PLT -.->|"audit events"| AUD
    CROSS -.->|"cross-cutting support"| CORE
    CROSS -.->|"cross-cutting support"| PLT

    class ORG,CAT,PLAN,ENT,USG,BIL core
    class OPS,PAYM,PRIV,ADM platform
    class AUD audit
    class CROSS cross
```

Arrows are conceptual relationships and contracts between contexts, not necessarily direct calls or foreign keys.

---

## 4. Database

### 4.1. Strategy

Modular architecture based on schemas inside the `management` database. Each context owns its schema: logical isolation, clear table ownership, per-context permissions and independent evolution. Schemas are functional boundaries, not independent databases; a use case may share a transaction across contexts when justified.

### 4.2. Verified schemas (V1–V6 baseline)

| Schema | Tables | Responsibility |
|---|---|---|
| `organizations` | `organization` | Organizations, status and lifecycle |
| `catalog` | `application` | STUVVION application catalog |
| `plans` | `entitlement_definition`, `plan`, `plan_version`, `plan_version_entitlement` | Features, plans and versions |
| `entitlements` | `subscription`, `subscription_event` | Subscriptions, entitlements and events |
| `audit` | `audit_event` (partitioned), `audit_event_YYYY_MM`, `audit_event_default` | Append-only auditing |
| `public` | `flyway_schema_history` | Flyway technical control |

V7–V21 add usage, billing, payments, refunds, approvals, impersonation, incidents, push/outbox, integrations, administrator access, the distributed lock (`ops.scheduler_lock`) and privacy. Details on schemas, keys and constraints are in the SQL migrations and in [docs/DATABASE.md](docs/DATABASE.md).

`plan` and `plan_version` are separate so that configuration changes do not retroactively alter plans already contracted.

### 4.3. Baseline data model

```mermaid
---
title: Baseline schemas and tables (V1–V6)
---
flowchart TD
    classDef db fill:#FFF0DF,stroke:#E58A32,color:#784313,stroke-width:2px
    classDef tbl fill:#FFFFFF,stroke:#6093C8,color:#173F68
    classDef part fill:#F2FAF2,stroke:#72A879,color:#205C2A
    classDef tech fill:#F1F3F5,stroke:#7A8794,color:#354453

    DB[("PostgreSQL 17<br/>database: management")]

    subgraph S1["organizations"]
        O1["organization"]
    end
    subgraph S2["catalog"]
        C1["application"]
    end
    subgraph S3["plans"]
        direction TB
        P2["plan"]
        P3["plan_version"]
        P1["entitlement_definition"]
        P4["plan_version_entitlement"]
        P2 -->|"1..N versions"| P3
        P3 -->|"enables"| P4
        P1 -->|"defines"| P4
    end
    subgraph S4["entitlements"]
        direction TB
        E1["subscription"]
        E2["subscription_event"]
        E1 -->|"lifecycle history"| E2
    end
    subgraph S5["audit"]
        direction TB
        A1["audit_event<br/>partitioned parent table"]
        A2["audit_event_YYYY_MM<br/>monthly partitions 2026_10 … 2027_11"]
        A3["audit_event_default<br/>fallback partition"]
        A1 -->|"RANGE by month"| A2
        A1 -->|"rows without a partition"| A3
    end
    subgraph S6["public"]
        F1["flyway_schema_history"]
    end

    DB --- S1
    DB --- S2
    DB --- S3
    DB --- S4
    DB --- S5
    DB --- S6

    class DB db
    class O1,C1,P1,P2,P3,P4,E1,E2,A1 tbl
    class A2,A3 part
    class F1 tech
```

### 4.4. Conceptual relationships in the subscription model

```mermaid
---
title: How a subscription is composed
---
flowchart TD
    classDef org fill:#EAF3FF,stroke:#3978B9,color:#173F68
    classDef cat fill:#E8F5E9,stroke:#3F9142,color:#205C2A
    classDef pln fill:#FFF0DF,stroke:#E58A32,color:#784313
    classDef sub fill:#F0EAFE,stroke:#8064B5,color:#493477
    classDef aud fill:#F1F3F5,stroke:#7A8794,color:#354453

    ORG["organizations.organization"]
    APP["catalog.application"]
    VER["plans.plan_version"]
    ENTL["plans.plan_version_entitlement"]
    SUB["entitlements.subscription"]
    EVT["entitlements.subscription_event"]
    AUD["audit.audit_event"]

    ORG -->|"contracting organization"| SUB
    APP -->|"contracted application"| SUB
    VER -->|"pinned plan version"| SUB
    ENTL -.->|"enabled features"| SUB
    SUB -->|"records transitions"| EVT
    SUB -.->|"traceability"| AUD
    EVT -.->|"history"| AUD

    class ORG org
    class APP cat
    class VER,ENTL pln
    class SUB,EVT sub
    class AUD aud
```

### 4.5. Design criteria

- Each context owns its tables.
- UUID as identifier; queries with bound parameters, never concatenation.
- Writes within transactional boundaries.
- Immutable auditing (permissions + triggers).
- Structural changes only through Flyway migrations.
- Partitions managed in a controlled way.

### 4.6. Audit partitioning

`audit.audit_event` is partitioned by month. This eases range queries, maintenance, retention and archiving. A maintenance job runs `audit.ensure_month_partition()` to create future partitions. `audit_event_default` is the fallback partition: it must be monitored to detect rows that did not land in an explicit partition.

### 4.7. Inspection queries

```sql
-- Schemas
SELECT schema_name
FROM information_schema.schemata
WHERE schema_name NOT IN ('pg_catalog', 'information_schema')
ORDER BY schema_name;

-- Tables
SELECT schemaname AS schema_name, tablename AS table_name
FROM pg_tables
WHERE schemaname NOT IN ('pg_catalog', 'information_schema')
ORDER BY schemaname, tablename;

-- Audit partitions
SELECT
    parent_ns.nspname AS parent_schema,
    parent.relname    AS parent_table,
    child_ns.nspname  AS partition_schema,
    child.relname     AS partition_name
FROM pg_inherits
         JOIN pg_class parent        ON pg_inherits.inhparent = parent.oid
         JOIN pg_namespace parent_ns ON parent.relnamespace = parent_ns.oid
         JOIN pg_class child         ON pg_inherits.inhrelid = child.oid
         JOIN pg_namespace child_ns  ON child.relnamespace = child_ns.oid
WHERE parent_ns.nspname = 'audit'
  AND parent.relname = 'audit_event'
ORDER BY child.relname;

-- Flyway history
SELECT installed_rank, version, description, success, installed_on
FROM public.flyway_schema_history
ORDER BY installed_rank;
```

---

## 5. Migrations

Location: `src/main/resources/db/migration/`

| Version | Contents |
|---|---|
| V1 | Base schemas and organizations |
| V2 | Application catalog |
| V3 | Audit events and partitions |
| V4 | Plans, versions, features and subscriptions |
| V5 | Subscription lifecycle and events |
| V6 | Entitlement failure policy |
| V7–V9 | `[TO COMPLETE]` usage, billing and platform roles (actual names as in the directory) |
| V10–V14 | Platform operations: four-eyes approvals, impersonation, incidents, push (FCM) with outbox, integrations |
| V15 | Recurring and usage-based (`USAGE`) integration charges on invoices; lifecycle events for apps; impersonation guard |
| V16 | Payment gateway (Stripe, Nuvei), webhooks, online invoice payment |
| V17 | Refunds (dual approval, idempotency) and reconciliation of pending charges |
| V18 | Administrator access: login, 2FA, recovery, sessions |
| V19 | Distributed lock `ops.scheduler_lock` for scheduled tasks |
| V20 | Privacy / LOPDP: processing activities, requests, breaches, retention |
| V21 | Reconciliation against provider settlement |

`afterMigrate__grants.sql` is a callback that applies permissions after each migration.

**Verified:** V1–V6 on PostgreSQL 17.11. **Not yet run:** V7–V21.

### Rules

1. Do not modify migrations already applied in shared environments.
2. One versioned migration per structural change, with a descriptive name.
3. Include the required indexes, constraints and permissions.
4. Check dependencies between schemas and compatibility with existing data.
5. Test against a real PostgreSQL (Testcontainers).

---

## 6. Security and authentication

### 6.1. Identity mechanisms

| Who | Mechanism | Issuer |
|---|---|---|
| **Administrators** (people) | Built-in login, TOTP 2FA + recovery codes, password recovery, sessions | Management ([docs/AUTHENTICATION.md](docs/AUTHENTICATION.md)) |
| **Apps and service accounts** | OAuth 2.0 client credentials → JWT | `serviceauth` (`/api/v1/oauth/token`) |
| **Customers (subscribers)** | Email + password (bcrypt) → own JWT, per-app SSO | `/api/v1/tenant/auth` — see [docs/CUSTOMER_AUTH.md](docs/CUSTOMER_AUTH.md) |

JWT: validation of signature, `issuer`, expiration and `audience`. **Fail-closed** if mandatory configuration is missing. The Identity Provider must be configured explicitly.

### 6.2. Authorization

- Explicit scopes and rules; access denied by default.
- Platform roles → scopes (e.g. `platform-admin`, `payments:read`, `payments:refund`, `privacy:read`, `privacy:write`).
- Sensitive operations: four-eyes approvals; refunds with dual approval.
- Opaque-token impersonation with a guard (administrator directory + list).
- Authorization does not depend on the UI; internal endpoints are protected.
- Redis-based rate limiting (fail-open).

### 6.3. Database

| User | Responsibility |
|---|---|
| `management_migrator` | Migrations and structural changes |
| `management_app` | Application operations; no superuser and no `DELETE` on protected data |
| read-only | Querying and exporters |

The `audit` schema is insert-only (permissions + triggers). Roles are defined in `ops/db-roles.sql`. Principles: separate DDL and DML, per-schema access, `statement_timeout`, no credentials shared between environments. **Effective permissions are verified in PostgreSQL**; a configuration file does not prove they are applied.

### 6.4. SQL injection prevention

Parameterized queries, constants for SQL, `NoSqlInjectionRiskTest` and integration tests against PostgreSQL.

### 6.5. Errors

`ProblemDetail`. Stack traces, credentials, internal SQL, infrastructure details and sensitive information are never exposed. Logs redact secrets.

### 6.6. Payments

Webhooks with verified signatures. Disabled by default (`PAYMENTS_ENABLED=false`). Secrets kept outside the repository.

### 6.7. Privacy (LOPDP)

Record of processing activities (RoPA), data subject requests with deadlines and overdue alerts, breach register with notification deadline, and retention-based purging of sessions and tokens. API `/api/v1/platform/privacy/**`. Deadlines are configurable; **confirm them with legal counsel** ([docs/COMPLIANCE.md](docs/COMPLIANCE.md)).

### 6.8. API documentation

Swagger UI in the `dev` profile: obtain a token with `/api/v1/auth/login` and paste it into **Authorize**. In production, only with a temporary `OPENAPI_ENABLED=true`; **disable it when finished**.

---

## 7. Main flows

### 7.1. Administrator authentication

```mermaid
---
title: Administrator login with 2FA
---
sequenceDiagram
    autonumber
    actor A as Administrator
    participant O as Owner (KMP)
    participant M as Management API
    participant DB as PostgreSQL

    A->>O: Credentials
    O->>M: POST login
    M->>DB: Verifies hash and account status
    DB-->>M: Valid account, 2FA enabled
    M-->>O: 2FA challenge required
    A->>O: TOTP code or recovery code
    O->>M: POST 2FA verification
    M->>DB: Creates session and records event
    M-->>O: Authenticated session with role scopes
    Note over M,DB: Access events go to audit.audit_event
```

### 7.2. App or service account authentication

```mermaid
---
title: Application access with JWT
---
sequenceDiagram
    autonumber
    participant APP as STUVVION app
    participant M as Management API
    participant DB as PostgreSQL

    APP->>M: POST /api/v1/oauth/token (client_credentials)
    M-->>APP: Signed JWT (serviceauth)
    APP->>M: Request with Authorization Bearer
    M->>M: Validates signature (own key), issuer, expiration, audience, scopes
    M->>DB: Authorized use case
    DB-->>M: Result
    M-->>APP: Response or ProblemDetail
```

### 7.3. From plan to entitlements

```mermaid
---
title: Plan → version → subscription → entitlements
---
flowchart TD
    classDef step fill:#EAF3FF,stroke:#3978B9,color:#173F68
    classDef out fill:#E8F5E9,stroke:#3F9142,color:#205C2A

    S1["1. Create plan<br/>public or private"]
    S2["2. Create version<br/>with entitlements and prices"]
    S3["3. Publish version<br/>immutable from this point"]
    S4["4. Subscribe organization<br/>to an application and version"]
    S5["5. Resolve entitlements<br/>according to failure policy"]
    S6["6. Emit lifecycle event<br/>to the app"]
    OUT["The app enables<br/>or limits features"]

    S1 -->|"new plan"| S2
    S2 -->|"draft"| S3
    S3 -->|"published version"| S4
    S4 -->|"active subscription"| S5
    S5 -->|"effective entitlements"| S6
    S6 -->|"synchronization"| OUT

    class S1,S2,S3,S4,S5,S6 step
    class OUT out
```

### 7.4. Usage → invoice → payment

```mermaid
---
title: From usage to payment
---
sequenceDiagram
    autonumber
    participant APP as STUVVION app
    participant M as Management API
    participant PG as PostgreSQL
    participant PSP as Stripe / Nuvei
    actor ADM as Administrator

    APP->>M: Usage ingestion with idempotency key
    M->>PG: Records usage (duplicates discarded)
    M->>PG: Period close → generates invoice (plans + INTEGRATION)
    M->>PSP: Creates hosted payment session
    PSP-->>M: Signed webhook: payment confirmed
    M->>PG: Marks invoice as paid and audits
    ADM->>M: Requests refund
    M->>PG: Pending refund (requires a second person)
    ADM->>M: Second person approves
    M->>PSP: Stripe automatic · Nuvei manual confirmed
```

### 7.5. Reconciliation

```mermaid
---
title: Periodic and settlement reconciliation
---
flowchart TD
    classDef job fill:#F0EAFE,stroke:#8064B5,color:#493477
    classDef res fill:#FFF0DF,stroke:#E58A32,color:#784313

    J1["Periodic job<br/>pending charges"]
    J2["POST /platform/payments/<br/>settlement-reconciliations<br/>statement lines"]
    Q1["Queries status in Stripe"]
    R1["Updates resolved charges"]
    R2["Discrepancy report"]
    R3["Unknown · missing<br/>amount or currency differences<br/>duplicates"]

    J1 -->|"distributed lock"| Q1
    Q1 -->|"actual status"| R1
    J2 -->|"compares against local charges"| R2
    R2 -->|"classifies"| R3

    class J1,J2 job
    class R1,R2,R3 res
```

Settlement reconciliation **reports, it does not correct**.

---

## 8. Environment configuration

### Requirements

- JDK 25
- Docker and Docker Compose
- Gradle Wrapper (included)
- IntelliJ IDEA (recommended)

### Development variables

`.env` file (local only, **do not commit to the repository**):

```dotenv
DB_NAME=management
DB_SUPERUSER_PASSWORD=dev-super
DB_MIGRATOR_PASSWORD=dev-migrator
DB_APP_PASSWORD=dev-app
DB_READONLY_PASSWORD=dev-readonly
REDIS_PASSWORD=dev-redis
STUVVION_STUVGRAPH_SECRET=dev-secret
STUVVION_STUVCOMMERCE_SECRET=dev-secret
STUVVION_STUVFIT_SECRET=dev-secret
STUVVION_STUVFACT_SECRET=dev-secret
STUVVION_STUVERP_SECRET=dev-secret
STUVVION_CMS_SECRET=dev-secret
```

### Relevant variables by area

| Area | Variables |
|---|---|
| Identity | `JWT_AUDIENCE`, `CORS_ALLOWED_ORIGINS` |
| Cache | `CACHE_PROVIDER` (`caffeine` \| `redis`) |
| Payments | `PAYMENTS_ENABLED` and Stripe and Nuvei credentials |
| Push and impersonation | FCM credentials, impersonation keys |
| Observability | `TRACING_SAMPLING`, `OTEL_TRACES_ENDPOINT`, `OTEL_EXPORTER_OTLP_ENDPOINT` |
| API docs | `OPENAPI_ENABLED` |

The template without secrets is in `.env.example`.

> Spring Boot does **not** load `.env` automatically. Export the variables in the shell or set them in the IntelliJ Run Configuration.

---

## 9. Local development

### 9.1. Infrastructure

```bash
docker compose -f docker-compose.dev.yml --env-file .env up -d

# With observability (Prometheus :9090, Grafana :3000)
docker compose -f docker-compose.dev.yml --env-file .env --profile observability up -d
```

| Service | Port |
|---|---|
| Management API | `8080` |
| PostgreSQL 17 | `5433` (avoids conflicts with other projects on `5432`) |
| Prometheus | `9090` (`observability` profile) |
| Grafana | `3000` (`observability` profile) |

```bash
docker compose -f docker-compose.dev.yml ps
docker compose -f docker-compose.dev.yml logs -f postgres
docker compose -f docker-compose.dev.yml stop
```

### 9.2. Backend

```bash
set -a
source .env
set +a

./gradlew bootRun                        # dev profile, Caffeine cache
CACHE_PROVIDER=redis ./gradlew bootRun   # try Redis
```

```bash
curl -i http://localhost:8080/actuator/health   # {"status":"UP"}
```

Stop with `Ctrl + C`. Endpoint availability depends on the effective Actuator and Security configuration.

### 9.3. Identity

There is no external service: administrators, customers and service accounts are managed in Management (`docs/AUTHENTICATION.md`, `docs/SERVICE_ACCOUNTS.md`).

### 9.4. Trying the API

- **Swagger UI:** `http://localhost:8080/swagger-ui.html` → *Authorize* (client `stuvvion-api-docs`). JSON at `/v3/api-docs`.
- **curl** and sample flows: [docs/API.md](docs/API.md).

---

## 10. Gradle commands

```bash
./gradlew build                        # compile
./gradlew test                         # unit + ArchUnit (no Docker)
./gradlew integrationTest              # real Postgres and Redis (Testcontainers; requires Docker)
./gradlew clean test integrationTest   # all checks
./gradlew clean
./gradlew tasks
./gradlew --version
./gradlew --status
java -version
```

---

## 11. Testing and quality

| Level | Coverage |
|---|---|
| Unit | Domain rules, use cases, application services, validations |
| ArchUnit | Domain independence, no Spring in inner layers, separation between contexts, dependency direction, one type per file |
| `NoSqlInjectionRiskTest` | Risky SQL construction patterns |
| Integration (Testcontainers) | Migrations, persistence, parameterized queries, keyset, append-only auditing, constraints, transactions, Redis |

### Keyset pagination

No `OFFSET`; deterministic ordering:

```sql
ORDER BY created_at DESC, id DESC
```

```sql
WHERE (created_at, id) < (:at, :cid)
```

Cursor behavior with UUIDs must be validated with integration tests. Details: [docs/TESTING.md](docs/TESTING.md).

---

## 12. Observability

```mermaid
---
title: Observability pipeline
---
flowchart TD
    classDef app fill:#EAF3FF,stroke:#3978B9,color:#173F68
    classDef col fill:#E5F6F8,stroke:#2696A5,color:#15545D
    classDef sto fill:#FFF1DF,stroke:#E58A32,color:#784313
    classDef out fill:#E8F5E9,stroke:#3F9142,color:#205C2A

    M["Management API<br/>Micrometer · OTLP · logs with redacted secrets"]
    EXP["postgres-exporter<br/>redis-exporter"]
    ALLOY["Alloy<br/>collector"]
    PROM["Prometheus"]
    TEMPO[("Tempo<br/>traces")]
    LOKI[("Loki<br/>logs")]
    AM["Alertmanager"]
    GRAF["Grafana<br/>dashboards and alerts"]
    INC["Management<br/>incidents module"]

    M -->|"/actuator/prometheus"| PROM
    EXP -->|"DB and cache metrics"| PROM
    M -->|"OTLP traces"| ALLOY
    M -->|"logs"| ALLOY
    ALLOY -->|"traces"| TEMPO
    ALLOY -->|"logs"| LOKI
    PROM -->|"alert rules"| AM
    AM -->|"webhook"| INC
    PROM --> GRAF
    TEMPO --> GRAF
    LOKI --> GRAF

    class M app
    class EXP,ALLOY,AM col
    class PROM,TEMPO,LOKI sto
    class GRAF,INC out
```

- **Micrometer** exposes metrics at `/actuator/prometheus`.
- **`docker-compose.observability.yml`** starts Tempo, Loki and Alloy; datasources are provisioned in Grafana.
- **Alertmanager** is included in both compose files (`ops/alertmanager/`) and notifies the incidents module.
- **Actuator:** expose only what is necessary and protect it according to the profile.

Details: [docs/OBSERVABILITY.md](docs/OBSERVABILITY.md).

---

## 13. Caching and rate limiting

| Provider | Use |
|---|---|
| Caffeine | Local, asynchronous, TTL ≈ 30 s. Default in dev |
| Redis (`CACHE_PROVIDER=redis`) | Distributed; cache and rate limit shared between replicas |

Redis operates **fail-open**: if it is unavailable, the API keeps working without cache or rate limit. With Caffeine and several replicas, invalidation is not propagated; use Redis when consistency requirements justify it (ADR-004).

---

## 14. High availability

```mermaid
---
title: Application HA deployment (docker-compose.ha.yml)
---
flowchart TD
    classDef edge fill:#F3ECFF,stroke:#8064B5,color:#493477
    classDef app fill:#EAF3FF,stroke:#3978B9,color:#173F68
    classDef data fill:#FFF1DF,stroke:#E58A32,color:#784313
    classDef warn fill:#FCE8E8,stroke:#C0504D,color:#7A1F1D

    CADDY["Caddy<br/>least_conn + health checks"]
    M1["Management replica 1"]
    M2["Management replica 2"]
    LOCK["ops.scheduler_lock<br/>distributed lock"]
    PG[("PostgreSQL 17")]
    REDIS[("Redis 7")]
    SPOF["No effective HA yet:<br/>PostgreSQL · Redis"]

    CADDY -->|"balanced traffic"| M1
    CADDY -->|"balanced traffic"| M2
    M1 -->|"acquires for scheduled tasks"| LOCK
    M2 -->|"acquires for scheduled tasks"| LOCK
    LOCK -->|"lives in"| PG
    M1 -->|"R2DBC"| PG
    M2 -->|"R2DBC"| PG
    M1 -.->|"shared cache"| REDIS
    M2 -.->|"shared cache"| REDIS
    PG -.-> SPOF
    REDIS -.-> SPOF

    class CADDY edge
    class M1,M2 app
    class LOCK,PG,REDIS data
    class SPOF warn
```

Two Management replicas behind Caddy; the PostgreSQL lock ensures each scheduled task runs only once. This protects against a process crash, **not** against a host or database failure. Guide: [docs/HIGH_AVAILABILITY.md](docs/HIGH_AVAILABILITY.md).

---

## 15. Production

```bash
cp .env.example .env   # fill in ALL secrets and domains
docker compose -f docker-compose.prod.yml --env-file .env up -d --build
```

| Service | Notes |
|---|---|
| `management` | Multi-stage image, non-root user, read-only filesystem |
| `postgres`, `redis` | No public ports |
| `caddy` | The only one exposing 80/443, automatic TLS |
| `prometheus`, `grafana`, `alertmanager` | Metrics and alerts |
| `postgres-exporter`, `redis-exporter` | Exporters |

Variants: `docker-compose.ha.yml` (2 replicas) and `docker-compose.observability.yml` (Tempo, Loki, Alloy). Variables, runbooks and go-live checklist: [docs/OPERATIONS.md](docs/OPERATIONS.md#checklist-de-produccion).

---

## 16. Database reset

**WARNING: destructive. Deletes the `management` database and all its data. Development only. Not part of normal startup.**

```bash
set -a
source .env
set +a

docker compose -f docker-compose.dev.yml exec postgres sh -lc '
psql -U "$POSTGRES_USER" -d postgres -v ON_ERROR_STOP=1 \
-c "DROP DATABASE IF EXISTS management WITH (FORCE)"

psql -U "$POSTGRES_USER" -d postgres -v ON_ERROR_STOP=1 \
-c "CREATE DATABASE management OWNER management"
'

./gradlew bootRun   # Flyway detects an empty database and runs V1–V21
```

**Do not use `docker compose down -v` as a routine method**: it also deletes the persistent PostgreSQL volume.

---

## 17. Troubleshooting

```bash
docker compose -f docker-compose.dev.yml ps
docker compose -f docker-compose.dev.yml logs --tail=200 postgres
./gradlew --status
find src/main/resources/db/migration -type f | sort
grep -R -n -E 'CREATE SCHEMA|CREATE TABLE|CREATE TYPE|CREATE SEQUENCE' src/main/resources/db
```

The diagnostic SQL queries (schemas, tables, partitions, `flyway_schema_history`) are in section 4.7.

---

## 18. Current status

### Implemented (code)

| Area | Details |
|---|---|
| Core | Organizations, catalog, versioned and private plans, subscriptions, entitlements |
| Usage and billing | Idempotent ingestion, invoicing, recurring and usage-based (`USAGE`) integration charges (`INTEGRATION` line) |
| Auditing | Partitioned, with a maintenance job |
| Platform operations (V10–V14) | Four-eyes approvals, opaque-token impersonation, incidents + Alertmanager webhook, push (FCM) with outbox, integrations. [docs/PLATFORM_OPERATIONS.md](docs/PLATFORM_OPERATIONS.md) |
| Lifecycle (V15) | Events to apps; impersonation guard (fail-closed) |
| Payments (V16) | Stripe and Nuvei with hosted page, signed webhooks, online invoice payment. [docs/PAYMENTS.md](docs/PAYMENTS.md) |
| Refunds and reconciliation (V17) | Dual approval and idempotency (Stripe automatic; Nuvei manual, confirmed by another person); reconciliation against Stripe |
| Administrator access (V18) | Login, TOTP 2FA + recovery codes, password recovery, sessions, admin management. [docs/AUTHENTICATION.md](docs/AUTHENTICATION.md) |
| High availability (V19) | `ops.scheduler_lock`; `docker-compose.ha.yml` with 2 replicas |
| Traces and logs | `docker-compose.observability.yml` (Tempo + Loki + Alloy), secret redaction |
| Privacy (V20) | RoPA, data subject requests, breaches, retention-based purging. API `/api/v1/platform/privacy/**` |
| Settlement reconciliation (V21) | `POST /api/v1/platform/payments/settlement-reconciliations` |
| CMS side (Laravel) | `management:sync-events` (idempotent, tolerates Management outages) and validated impersonation (`/management/impersonate`, 30 min, no platform routes). See `docs/MANAGEMENT.md` in the CMS |

### Verification

| Check | Status |
|---|---|
| Spring Boot / Netty startup on :8080 | Verified (V1–V6 baseline) |
| V1–V6 migrations on PostgreSQL 17.11 | Verified |
| V7–V21 migrations | New code, not compiled or run |
| Full unit, integration and ArchUnit suites | Pending confirmation |
| End-to-end security validation | Pending |
| Load testing | Pending |

> This code has not been compiled or run against Docker, Stripe or Nuvei. The first `./gradlew build integrationTest` is the real validation. Most likely points needing adjustment: Spring Boot 4 starter names (`libs.versions.toml`, marked `[VERIFICAR]`), `jarmode tools` in the Dockerfile and the Testcontainers 2.x path.

The existence of a schema or table does not mean the use case is finished.

---

## 19. Pending work

**Payments and integrations**
- Test Stripe and Nuvei in sandbox (requires configuring the provider; see `[VERIFICAR]` in [docs/PAYMENTS.md](docs/PAYMENTS.md)).
- Automatic recurring charges (Stripe off-session).
- Automatic Nuvei refund and status query (require sandbox and confirmed documentation).
- Validate FCM against Firebase.

**Applications**
- Ecommerce-side integration (CMS already done).

**Security and compliance**
- Verify `audience` validation (`JWT_AUDIENCE`) against real tokens.
- Complete the scope and permission matrix.
- Verify effective separation of PostgreSQL roles and append-only audit constraints.
- Define per-endpoint size limits.
- Formal LOPDP/ISO evidence: the records exist; certification and legal review do not ([docs/COMPLIANCE.md](docs/COMPLIANCE.md) is a mapping).

**Operations**
- PostgreSQL and Redis high availability (currently only a guide).
- Backup and recovery; controlled deployment and migrations; secret management outside the repository.

**Auditing**
- Monitor `audit_event_default` growth.
- Define retention and archiving of historical events.

**Quality**
- Stabilize unit and integration suites; run ArchUnit.
- Verify keyset with UUIDs; security, concurrency and load testing.

---

## 20. Development conventions

**Kotlin**
- Explicit, typed code; avoid unsafe casts and unnecessary dependencies.
- Coroutines consistent with WebFlux; domain independent of Spring.

**PostgreSQL**
- UUIDs, one schema per context, Flyway migrations, parameterized queries.
- Indexes based on query patterns; integrity enforced in the database; protected auditing.

**Architecture**
- No business logic in controllers.
- No direct access to other contexts' repositories.
- Application does not import adapters; explicit ports.
- Integrations at the edges of each context; changes verified with ArchUnit.

**Database changes.** Every structural change includes:
1. A new Flyway migration.
2. The required constraints and indexes.
3. The corresponding permissions.
4. Integration tests.
5. An update to this document if the architecture changes.

---

## 21. Further documentation

| Document | Contents |
|---|---|
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | Diagram, folders by type, hexagonal rules |
| [docs/API.md](docs/API.md) | Endpoints, permissions and how to try the API |
| [docs/DATABASE.md](docs/DATABASE.md) | Schemas, migrations, roles, backup |
| [docs/SECURITY.md](docs/SECURITY.md) | Security |
| [docs/AUTHENTICATION.md](docs/AUTHENTICATION.md) | Administrator access, 2FA, sessions |
| [docs/GO_LIVE.md](docs/GO_LIVE.md) | **Go-live procedure** (gates, secrets, deployment, configuration, smoke tests) |
| [docs/OPERATIONS.md](docs/OPERATIONS.md) | Deployment, variables, runbooks, production checklist |
| [docs/OBSERVABILITY.md](docs/OBSERVABILITY.md) | Metrics, traces, logs and alerts |
| [docs/TESTING.md](docs/TESTING.md) | Testing |
| [docs/PLATFORM_OPERATIONS.md](docs/PLATFORM_OPERATIONS.md) | Approvals, impersonation, incidents, push, integrations |
| [docs/PAYMENTS.md](docs/PAYMENTS.md) | Stripe, Nuvei, refunds, reconciliation |
| [docs/HIGH_AVAILABILITY.md](docs/HIGH_AVAILABILITY.md) | High availability |
| [docs/COMPLIANCE.md](docs/COMPLIANCE.md) | LOPDP/ISO mapping |
| docs/ADR-001…005 | Decisions: Spring Boot, hexagonal, identity (ADR-003 historical → ADR-006), Redis, deployment |

---

## 22. Project information

| | |
|---|---|
| **Project** | STUVVION Management |
| **Type** | Internal administration and governance control plane |
| **Language** | Kotlin 2.3 |
| **Framework** | Spring Boot 4.1.x (WebFlux / Netty) |
| **Runtime** | JDK 25 |
| **Database** | PostgreSQL 17 (R2DBC + Flyway) |
| **Identity** | Single, built-in identity service (administrators, customers and services) |
| **Architecture** | Hexagonal, modular by context |
| **Status** | Code scope complete; go-live conditional on [docs/GO_LIVE.md](docs/GO_LIVE.md) §1 |

---

Developed by: **STUVVION (ZXHUB S.A.S.)**