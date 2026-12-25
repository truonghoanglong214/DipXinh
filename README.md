# DịpXinh — Multi-Tenant SaaS for Fashion Rental & Retail

DịpXinh is a multi-tenant SaaS platform built for fashion boutiques that operate **both outfit rental and retail sales**. It combines a customizable public storefront, time-window availability checks, per-unit physical garment tracking, one-step deposit settlement, fitting appointments, shop operations dashboards, platform administration, support tickets, and an integrated Gemini AI stylist chat.

---

## Core Features

- **Multi-Tenant Storefront & Customization:** Public storefront per shop slug with isolated brand theming, custom hero/announcement banners, catalog browsing, real-time rental availability calendars, and retail stock badges.
- **Hybrid Guest & Authenticated Checkout:** Guests and registered customers can place rental bookings (30% advance hold for 15 minutes) and retail orders (`BANK_TRANSFER` 30-min hold or `COD`) with IP rate limiting, per-phone pending order caps, and secure public order tracking (`publicCode` + phone or `trackingToken`).
- **Rental Lifecycle & Per-Unit Tracking:** Full lifecycle (`PENDING_PAYMENT → CONFIRMED → IN_PROGRESS → COMPLETED`) with per-garment physical tracking (`rental_units`: `READY | OUT | CLEANING | ALTERATION | MAINTENANCE | OUT_OF_SERVICE`), post-return cleaning buffer, accessory checklists, and one-step deposit settlement (`refund = max(0, deposit − lateFee − damageFee)`).
- **Fitting Appointments:** Configurable slot duration, room capacity, and business hours with real-time slot locking to avoid double-booking without blocking rental inventory.
- **Retail Sales & POS:** Storefront shopping cart and in-store POS checkout with explicit refund tracking (`refunded_amount`, `refund_method`) that preserves historical revenue ledgers.
- **Shop Operations & Financial Analytics:** Today Desk, order/customer CRM, staff invitations (3 fixed roles: `OWNER`, `MANAGER`, `STAFF`), cashflow ledger with CSV export, period-over-period KPIs, deposit risk alerts, and IN_APP + SMTP email notifications via transactional outbox.
- **Platform Admin Console:** Tenant lifecycle (`ACTIVE` / `SUSPENDED`), SaaS plan CRUD & subscription extensions, user management, broadcast notifications, outbox retry, SMTP test email, and audit log diffs.
- **Support Tickets & Native AI Assistant:** Shop-to-platform support tickets with async AI auto-triage (`FOR UPDATE SKIP LOCKED` worker), AI financial insights, storefront AI Stylist chat with real-time SSE streaming and anti-hallucination product cards, and staff Copilot reply drafts — powered directly by Google Gemini REST API from Spring Boot.

---

## Architecture Overview

DịpXinh deploys as **3 lightweight containers** using a **Modular Monolith** backend (11 Spring Modulith modules verified by ArchUnit) and a feature/domain-layered React SPA.

```mermaid
flowchart LR
    Browser["Browser / Mobile"] --> Nginx["Nginx Reverse Proxy\n+ React 19 SPA"]
    Nginx -->|"/v1/ & /v1/*/stream (SSE)"| Backend["Spring Boot 4.1 API\n(Java 21 · 11 Spring Modulith Modules)"]
    Nginx -->|"/uploads/"| Backend
    Backend --> PG["PostgreSQL 17\n(Shared Schema · Flyway V1–V19)"]
    Backend -->|"RestClient (x-goog-api-key)\nOutside DB Transactions"| Gemini["Google Gemini API"]
    Backend -->|"Outbox Worker"| SMTP["SMTP Email Server"]
```

### Backend Module Layout (`backend/src/main/java/com/dipxinh/`)
| Module | Responsibility |
|---|---|
| `identity` | Auth (JWT + HttpOnly refresh rotation), sessions, multi-tenant `TenantGuard`, shops, staff, SaaS plans |
| `catalog` | Categories, products, variants, direct pricing, `MediaStoragePort` + magic-byte image validation |
| `inventory` | `rental_stock` locking, sweep-line availability engine, per-unit `rental_units`, `sale_stock` reservations |
| `booking` | `RentalPricingAndSettlementPolicy` (pure domain), creation, lifecycle, query, customer CRM, overdue reminder job |
| `sales` | `SaleOrderPolicy` (pure domain), storefront checkout (`BANK_TRANSFER`/`COD`), POS, hold expiry job, refunds |
| `finance` | Payment transactions, security deposit ledger, idempotent settlement postings |
| `operations` | Fitting policies, slot generation, appointment booking & rescheduling |
| `notification` | `IN_APP` shop notifications, transactional `outbox_events` SMTP email worker |
| `reporting` | Strict Hexagonal read adapters (`JdbcShopReportingQueryAdapter`, `JdbcPlatformReportingQueryAdapter`), cashflow ledger, `PlatformSystemOpsService` |
| `support` | Strict Hexagonal support tickets, async AI triage worker, storefront chat + SSE broker, native `GeminiRestClientAdapter` & `DefaultAiService` |
| `shared` | Exceptions (RFC 7807 Problem JSON), `Clock`, `MoneyUtils`, `PhoneNormalizer`, `SlidingWindowIpRateLimiter`, `TrackingTokenUtils` |

---

## Tech Stack

- **Backend:** Java 21, Spring Boot 4.1.1, Spring Modulith 2.1.1, Spring Security (JWT via JJWT 0.12.6 + HttpOnly Refresh Cookie), Spring Data JPA (Hibernate, `open-in-view: false`), HikariCP, Flyway (19 migrations, `V1–V19`), PostgreSQL 17, Spring Mail, Spring `RestClient` (pooled JDK `HttpClient`), Jackson 3 (`tools.jackson`), ArchUnit, JUnit 5, Mockito, Testcontainers.
- **Frontend:** React 19, TypeScript 7, Vite 8, Tailwind CSS v4, React Router v7, GSAP, Lucide React, Oxlint, Vitest + jsdom. *(Zero UI kit bloat — custom accessible primitives built on native HTML `<dialog>` and `popover="auto"`.)*
- **Infrastructure & CI:** Docker Compose, Nginx (same-origin reverse proxy with unbuffered SSE streaming), GitHub Actions (backend tests + frontend lint/test/typecheck/build + Docker Compose config validation).

---

## Engineering Highlights & Architecture Decisions

1. **Overbooking Prevention (`FOR UPDATE` + Sweep-Line):**
   Rental checkout aggregates duplicate line items, sorts variant IDs ascending (preventing lock-order deadlocks), acquires pessimistic `SELECT ... FOR UPDATE` row locks on `rental_stock`, expires stale 15-minute holds, and computes peak concurrent usage across `[pickupAt, returnDueAt + bufferHours)` using a half-open sweep-line algorithm. Verified by concurrent Testcontainers stress tests (10 simultaneous requests against 2 units → exactly 2 `201 Created`, 8 `409 Conflict`).
2. **Transaction & SSE Isolation for External LLM Calls:**
   `StorefrontChatService.sendCustomerMessage` intentionally avoids `@Transactional` around the entire method. It persists the customer turn in a short `TransactionTemplate` block (emitting SSE strictly inside `TransactionSynchronization.afterCommit()`), invokes the external Gemini API completely outside any DB transaction/connection to prevent HikariCP pool starvation, and persists the AI reply in a second short transaction.
3. **Consolidating AI into Java (Right-Sizing Architecture):**
   The Gemini multimodal & function-calling workflow was initially built as a separate Python FastAPI service, then consolidated into the `support` module in Spring Boot. Because the service only orchestrated REST calls back into Spring Boot and Gemini (no local ML models), consolidating eliminated an extra container, internal HTTP hop, shared secret auth surface, and loopback connection-pool deadlock risk.
4. **Auth & Security Posture:**
   Short-lived JWT access tokens (`15 min`) are kept strictly **in-memory** on the frontend, paired with rotating `HttpOnly` refresh token cookies (`7d` idle / `30d` absolute) with session replay detection (`logout-all`). Concurrent 401 responses share a single in-flight refresh queue. Secrets are fail-fast required env vars in production (local defaults live only in `application-dev.yaml`).
5. **Known Limitations & Production Scaling Path:**
   - **In-memory rate limiting & SSE broker:** `SlidingWindowIpRateLimiter` and `InMemoryChatSseBrokerAdapter` run in-process for single-node pilot deployments. To scale across multiple backend replicas, back rate limiting with Redis and SSE fan-out with Redis Pub/Sub.
   - **Local media storage:** Uploaded images are persisted to a local Docker volume behind `MediaStoragePort`. Swap `LocalMediaStorageAdapter` for an S3/R2/MinIO adapter for stateless horizontal scaling and CDN caching.
   - **TLS termination:** `compose.prod.yaml` binds HTTP port `80` behind a host TLS terminator (Caddy/Nginx/Cloudflare).
   - **Legacy schema tables (`V1–V13`):** Earlier QR-era tables are preserved untouched in `V1–V13` to honor Flyway migration immutability; active flows operate exclusively on the lean schema (`V10–V19`).

---

## Quick Start (Local Development)

### Prerequisites
- Java 21, Maven (or `./mvnw`), Node.js 22+, Docker

### 1. Start PostgreSQL 17
```bash
cp infra/docker/.env.example infra/docker/.env
docker compose --env-file infra/docker/.env -f infra/docker/compose.yaml up -d
```

### 2. Run Backend (`dev` profile)
```bash
cd backend
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```
The API starts at `http://localhost:8080` and Swagger UI is enabled at `http://localhost:8080/swagger`.
*(To enable AI features locally, export `AI_SERVICE_ENABLED=true` and `GEMINI_API_KEY=<your-key>` before starting.)*

### 3. Run Frontend
```bash
cd frontend
npm install
npm run dev
```
Open `http://localhost:3000` (Vite proxies `/v1` and `/uploads` to `http://localhost:8080`).

### Seeded Dev Accounts (`dev` / `local` profiles only)
| Role | Email | Password | Notes |
|---|---|---|---|
| Platform Admin | `admin@dipxinh.vn` | `123456` | Access `/platform` |
| Shop Owner | `owner@dipxinh.vn` | `123456` | Owns demo shop `aurora-boutique` (`/dashboard/aurora-boutique` & `/shop/aurora-boutique`) |

*(In production, `DataInitializer` is disabled and a single admin is bootstrapped via `PLATFORM_ADMIN_BOOTSTRAP_EMAIL` / `PLATFORM_ADMIN_BOOTSTRAP_PASSWORD`.)*

---

## Testing & Quality Gates

```bash
# Backend: ArchUnit + pure JUnit 5 unit tests + Flyway + Testcontainers integration tests
cd backend && mvn -B test

# Frontend: Oxlint + Vitest unit tests + TypeScript typecheck + Vite production build
npm --prefix frontend run lint
npm --prefix frontend run test
npm --prefix frontend run typecheck
npm --prefix frontend run build

# Docker Compose production config validation
POSTGRES_DB=dipxinh POSTGRES_USER=dipxinh POSTGRES_PASSWORD=dummy \
JWT_SECRET=dummy-jwt-secret-key-at-least-32-bytes \
CORS_ALLOWED_ORIGINS=https://example.com APP_PUBLIC_URL=https://example.com \
docker compose -f infra/docker/compose.prod.yaml config -q
```

---

## Repository Structure

```text
.
├── backend/                  # Spring Boot 4.1 Modular Monolith (11 modules)
├── frontend/                 # React 19 + TypeScript + Vite SPA
├── infra/
│   ├── docker/               # compose.yaml (dev DB), compose.prod.yaml (3-service pilot)
│   └── scripts/              # backup-postgres.sh (14-day retention)
├── docs/frontend/            # Design system & frontend planning docs
└── .github/workflows/ci.yml  # GitHub Actions CI gate
```
