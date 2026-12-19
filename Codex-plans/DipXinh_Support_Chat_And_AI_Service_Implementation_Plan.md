# Support Tickets, Storefront AI Stylist Chat & Dedicated Python AI Service — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build a dedicated Python FastAPI `ai-service` integrated with a new Spring Modulith `support` module and React 19 UI to deliver (1) Shop → Platform Admin Support Tickets with async AI Auto-Triage & Shop Financial AI Insights, and (2) Storefront ↔ Shop Realtime Chat with Multimodal AI Stylist & Outfit Concierge grounded in real-time PostgreSQL availability.

**Architecture:** Spring Boot 4 (`backend/`) remains the sole owner of PostgreSQL, JWT/RBAC, Multi-tenancy, Media storage, and SSE streaming; it adds an 11th Spring Modulith module (`com.dipxinh.support`) exposing shop/platform/storefront APIs plus authenticated read-only Internal AI Tool endpoints (`/v1/internal/ai/shops/{shopId}/...`). A lightweight stateless Python 3.12 FastAPI container (`ai-service/`) runs inside Docker's internal network only, calling Google Gemini API (Multimodal + Function Calling + Structured JSON output) and invoking Spring Boot Internal Tools via `X-Internal-Service-Key`. Frontend (`frontend/`) adds `src/domains/support/`, Shop Support & Inbox pages, Platform Tickets Console, Storefront Floating AI Stylist Widget, and Finance AI Insights card with zero new npm dependencies.

**Tech Stack:** Java 21, Spring Boot 4.1.1, Spring Modulith 2.1.1, PostgreSQL 17, Flyway (`V19`), Python 3.12, FastAPI, Pydantic v2, `httpx`, `pytest`, Google Gemini REST API (`generativelanguage.googleapis.com`), React 19, TypeScript, Tailwind CSS v4, Nginx SSE proxy, Docker Compose.

**Spec:** `docs/superpowers/specs/2026-12-19-support-tickets-and-ai-stylist-service-design.md`

---

## Global Constraints

- **Database migrations:** Never modify `V1–V18`; add `V19__support_tickets_and_storefront_chat.sql` and update `FlywayMigrationTest` to assert `19` migrations.
- **Spring Modulith & Hexagonal / Clean Architecture boundaries (Both Java & Python):**
  - `ArchitectureTest` must pass with **11 application modules** (adding `support`), enforcing: `..internal.domain..` free of Spring/JPA/web/infra; `..internal.web..` free of `..internal.infrastructure..`; AND for `support`, `..support.internal.application..` MUST depend ONLY on `..support.internal.domain..`, `..support.internal.application.port.out..`, `shared`, and cross-module `@NamedInterface("api")` contracts (zero direct imports of `..support.internal.infrastructure..` or `..support.internal.web..`).
  - `InternalServiceAuthFilter` MUST live in `identity/internal/security/` alongside `SecurityConfig` and `JwtAuthenticationFilter` (preventing circular module dependency `identity ↔ support`).
  - `ai-service/` MUST follow strict 4-layer Clean / Hexagonal Architecture (`domain` → `application/ports + use_cases` → `infrastructure` → `presentation`), enforced automatically by `ai-service/tests/architecture/test_clean_architecture.py` (Python AST import guardrail).
- **Multi-tenant & Internal Auth:** `ai-service` has **zero direct DB access**. Every `/v1/internal/ai/**` endpoint enforces constant-time `X-Internal-Service-Key` verification and binds `shopId` from the request path.
- **Zero Extra FE Dependencies:** Do not add packages to `frontend/package.json`; use native `EventSource` / `fetch` + Tailwind v4 + `lucide-react` + `shared/ui` primitives (`Dialog`, `Drawer`, `Badge`, `Button`, `Card`, `Input`).
- **Graceful Degradation:** When `AI_SERVICE_ENABLED=false`, API key is blank, quota is exhausted, or `ai-service` returns 5xx/timeout, ticket submission and customer↔shop chat MUST still succeed without HTTP 500.
- **Deployment Simplicity:** Production stack stays 4 containers (`postgres`, `backend`, `ai-service`, `frontend`) in `infra/docker/compose.prod.yaml`; `ai-service` is internal-only (no published host port) and requires no GPU.

## Review Focus

1. **Cross-tenant leak via AI Tool Calling or Card Injection:** An AI prompt injection asking for "all shops' orders or products" must never access data outside the URL's `shopId`, and backend must strip any `structured_cards` whose `productId` does not belong to `shopId`. *(Pinned in Task 3 & Task 7 tests)*
2. **Internal Note leak to Shop Owner/Manager:** `support_ticket_messages` with `is_internal_note = true` written by Platform Admin must never appear in `GET /v1/shops/{shopId}/support-tickets/{id}`. *(Pinned in Task 4 tests)*
3. **Guest Chat Token Theft / Enumeration:** Guest chat endpoints must require exact `X-Visitor-Token` matching `visitor_token_hash` (SHA-256) and `shopId`; a token from shop A or another conversation must return `403`/`404`. *(Pinned in Task 6 tests)*
4. **AI Interruption During Human Handoff:** Once a shop staff member replies (`SHOP_STAFF`), `ai_mode` switches to `HUMAN_HANDOFF` and subsequent customer messages must NOT trigger `ai-service` until staff explicitly re-enables AI. *(Pinned in Task 7 tests)*
5. **AI Outage / Timeout Resilience:** If `ai-service` is unreachable or times out, `POST .../chat/messages` still persists the customer message (`201 Created`), notifies shop staff, and `AiTicketTriageWorker` schedules exponential retry without breaking ticket creation. *(Pinned in Task 4 & Task 7 tests)*

---

## File Map Overview

### Backend (`backend/`)
- **Migration:** `backend/src/main/resources/db/migration/V19__support_tickets_and_storefront_chat.sql`
- **Cross-module API expansions (clean 1-way `@NamedInterface("api")`):**
  - Create: `backend/src/main/java/com/dipxinh/operations/api/FittingQueryApi.java` (+ `package-info.java`)
  - Create: `backend/src/main/java/com/dipxinh/booking/api/RentalOrderLookupApi.java`
  - Create: `backend/src/main/java/com/dipxinh/sales/api/SaleOrderLookupApi.java` (+ `package-info.java`)
  - Create: `backend/src/main/java/com/dipxinh/reporting/api/ShopAnalyticsQueryApi.java` (+ `package-info.java`)
  - Modify: `backend/src/main/java/com/dipxinh/identity/api/ShopDirectory.java` (add `aiStylistEnabled`, `aiStylistPersona`, `aiMonthlyTurnLimit` to `ShopOperationalInfo` & `ShopSettings` update DTOs)
- **Security filter (in `identity` module to preserve Spring Modulith boundary):**
  - Create: `backend/src/main/java/com/dipxinh/identity/internal/security/InternalServiceAuthFilter.java`
  - Modify: `backend/src/main/java/com/dipxinh/identity/internal/security/SecurityConfig.java` (permit public storefront chat endpoints + register `InternalServiceAuthFilter` for `/v1/internal/ai/**`)
- **New `support` Spring Modulith module — Strict Hexagonal 4 Layers (`backend/src/main/java/com/dipxinh/support/`):**
  - `package-info.java`
  - `internal/domain/`: Pure Java domain models & enums (0% Spring/JPA): `SupportTicket.java`, `SupportTicketMessage.java`, `AiTriageResult.java`, `ChatConversation.java`, `ChatMessage.java`, `StylistProductCard.java`, `TicketStatus.java`, `TicketCategory.java`, `TicketPriority.java`, `AiTriageStatus.java`, `ChatAiMode.java`, `ChatSenderType.java`
  - `internal/application/port/out/`: Outbound Ports: `SupportTicketRepository.java`, `SupportTicketMessageRepository.java`, `ChatConversationRepository.java`, `ChatMessageRepository.java`, `AiServicePort.java`, `ChatEventStreamPort.java`, `SupportMediaStoragePort.java`, `ShopDiagnosticsQueryPort.java`
  - `internal/application/dto/`: Use-case commands/results (`StylistReplyResult`, `CopilotDraftResult`, `ShopAiInsightsResult`, `UploadedSupportMedia`)
  - `internal/application/service/`: Use-case services (depend ONLY on `domain` + `port/out` + cross-module `*.api`): `SupportTicketService.java`, `AiTicketTriageWorker.java`, `InternalAiToolService.java`, `ShopAiInsightsService.java`, `StorefrontChatService.java`, `ShopInboxService.java`
  - `internal/infrastructure/`: Concrete Adapters:
    - `entity/`: `SupportTicketEntity.java`, `SupportTicketMessageEntity.java`, `ChatConversationEntity.java`, `ChatMessageEntity.java`
    - `repository/`: `SpringData*Repository.java` + `JpaSupportTicketRepositoryAdapter.java`, `JpaSupportTicketMessageRepositoryAdapter.java`, `JpaChatConversationRepositoryAdapter.java`, `JpaChatMessageRepositoryAdapter.java`, `JdbcShopDiagnosticsQueryAdapter.java`
    - `client/`: `AiServiceProperties.java`, `RestAiServiceAdapter.java` (`implements AiServicePort`)
    - `sse/`: `InMemoryChatSseBrokerAdapter.java` (`implements ChatEventStreamPort`)
    - `storage/`: `LocalSupportMediaStorageAdapter.java` (`implements SupportMediaStoragePort`)
  - `internal/web/`: `ShopSupportTicketController.java`, `PlatformSupportTicketController.java`, `InternalAiToolsController.java`, `ShopAiInsightsController.java`, `StorefrontChatController.java`, `ShopInboxController.java` + `dto/*`

### Python AI Service (`ai-service/` — Strict Clean / Hexagonal 4 Layers)
- Root: `ai-service/requirements.txt`, `ai-service/Dockerfile`, `ai-service/.dockerignore`, `ai-service/.env.example`
- `ai-service/app/domain/`: Pure Python (stdlib only — NO FastAPI, httpx, Pydantic): `models.py`, `policies.py`, `exceptions.py`
- `ai-service/app/application/ports/`: `llm_port.py` (`LlmProviderPort` Protocol), `shop_tools_port.py` (`ShopToolsPort` Protocol)
- `ai-service/app/application/use_cases/`: `stylist_reply_use_case.py`, `stylist_copilot_use_case.py`, `triage_ticket_use_case.py`, `shop_insights_use_case.py`
- `ai-service/app/infrastructure/`: `config/settings.py`, `llm/gemini_llm_adapter.py`, `tools/http_shop_tools_adapter.py`
- `ai-service/app/presentation/`: `api/dependencies.py` (Auth + Composition Root DI), `api/schemas.py` (HTTP DTOs + domain mappers), `api/health_router.py`, `api/stylist_router.py`, `api/triage_router.py`, `api/insights_router.py`, `main.py`
- `ai-service/tests/`: `architecture/test_clean_architecture.py` (AST layer guardrail), `unit/test_domain_and_use_cases.py` (with Fake Ports), `integration/test_api_and_adapters.py` (FastAPI + `respx`)

### Frontend (`frontend/`)
- Create domain: `frontend/src/domains/support/support.types.ts`, `ticket.api.ts`, `chat.api.ts`, `useChatStream.ts`, `index.ts`
- Create Shop Dashboard pages: `frontend/src/features/dashboard/support/ShopSupportPage.tsx`, `CreateTicketDialog.tsx`, `TicketDetailDrawer.tsx`; `frontend/src/features/dashboard/inbox/ShopInboxPage.tsx`
- Create Platform Admin page: `frontend/src/features/platform/PlatformTicketsPage.tsx`, `PlatformTicketDetailDrawer.tsx`
- Create Storefront widget: `frontend/src/features/storefront/chat/StorefrontChatWidget.tsx`, `StylistProductCard.tsx`
- Modify: `DashboardSidebar.tsx`, `PlatformAdminLayout.tsx`, `StorefrontLayout.tsx`, `ShopSettingsPage.tsx`, `FinancePage.tsx`, `dashboard.routes.tsx`, `platform.routes.tsx`

### Infra (`infra/` & `frontend/nginx.conf`)
- Modify: `infra/docker/compose.prod.yaml`, `infra/docker/.env.prod.example`, `frontend/nginx.conf`, `frontend/vite.config.ts`

---

## Milestone 1: Schema, Internal AI Tools, Python `ai-service`, Support Tickets & AI Insights

### Task 1: Database Migration `V19` & Shop AI Settings Exposure

**Files:**
- Create: `backend/src/main/resources/db/migration/V19__support_tickets_and_storefront_chat.sql`
- Modify: `backend/src/test/java/com/dipxinh/FlywayMigrationTest.java`
- Modify: `backend/src/main/java/com/dipxinh/identity/api/ShopDirectory.java`
- Modify: `backend/src/main/java/com/dipxinh/identity/internal/infrastructure/entity/ShopSettingsEntity.java` (and shop settings service/DTOs in `identity`)

**Interfaces:**
- Produces:
  - Tables: `support_tickets`, `support_ticket_messages`, `chat_conversations`, `chat_messages` + indexes on `(shop_id, status, updated_at DESC)`, `(ai_triage_status, ai_triage_next_attempt_at)`, `(conversation_id, created_at ASC)`, `(shop_id, visitor_token_hash)`.
  - Columns on `shop_settings`: `ai_stylist_enabled`, `ai_stylist_persona`, `ai_monthly_turn_limit`.
  - `ShopDirectory.ShopOperationalInfo` extended with `boolean aiStylistEnabled`, `String aiStylistPersona`, `int aiMonthlyTurnLimit`.

- [ ] **Step 1: Update `FlywayMigrationTest` to expect 19 migrations and assert all 4 new tables + `shop_settings.ai_stylist_enabled`**
  - Update `assertEquals(18, ...)` → `assertEquals(19, ...)` and add `to_regclass` checks for `support_tickets`, `support_ticket_messages`, `chat_conversations`, `chat_messages`, plus `information_schema.columns` check for `shop_settings.ai_stylist_enabled`.
- [ ] **Step 2: Run `FlywayMigrationTest` to verify it fails before `V19` exists**
  - Run: `cd backend && ./mvnw test -Dtest=FlywayMigrationTest`
  - Expected: FAIL (`Expected 19 migrations, actual 18`).
- [ ] **Step 3: Create `V19__support_tickets_and_storefront_chat.sql`**
  - Implement exact table definitions, CHECK constraints, foreign keys, and indexes from Spec Section 5.
  - Add `ALTER TABLE shop_settings ADD COLUMN ai_stylist_enabled boolean NOT NULL DEFAULT true, ADD COLUMN ai_stylist_persona text, ADD COLUMN ai_monthly_turn_limit integer NOT NULL DEFAULT 500;`.
- [ ] **Step 4: Wire new `shop_settings` fields into `identity` (`ShopSettingsEntity`, `ShopDirectory.ShopOperationalInfo`, `ShopSettingsResponse`, `UpdateShopSettingsRequest`, `ShopSettingsService`)**
  - Keep existing constructor/defaults backwards-compatible; allow `OWNER`/`MANAGER` to update `aiStylistEnabled` and `aiStylistPersona` (sanitize length <= 1000 chars); `aiMonthlyTurnLimit` read-only for shop (managed by platform/default 500).
- [ ] **Step 5: Verify migration and existing tests pass**
  - Run: `cd backend && ./mvnw test -Dtest=FlywayMigrationTest,ArchitectureTest`
  - Expected: PASS (0 failures).
- [ ] **Step 6: Commit**
  - `git commit -m "feat(db): add V19 support tickets, storefront chat and AI settings"`

---

### Task 2: Spring Boot Internal Read-Only AI Tool APIs & Service-Key Security

**Files:**
- Create: `backend/src/main/java/com/dipxinh/operations/api/package-info.java` & `FittingQueryApi.java`
- Create: `backend/src/main/java/com/dipxinh/booking/api/RentalOrderLookupApi.java`
- Create: `backend/src/main/java/com/dipxinh/sales/api/package-info.java` & `SaleOrderLookupApi.java`
- Create: `backend/src/main/java/com/dipxinh/reporting/api/package-info.java` & `ShopAnalyticsQueryApi.java`
- Create: `backend/src/main/java/com/dipxinh/identity/internal/security/InternalServiceAuthFilter.java`
- Create: `backend/src/main/java/com/dipxinh/support/package-info.java`
- Create: `backend/src/main/java/com/dipxinh/support/internal/application/port/out/ShopDiagnosticsQueryPort.java`
- Create: `backend/src/main/java/com/dipxinh/support/internal/infrastructure/repository/JdbcShopDiagnosticsQueryAdapter.java`
- Create: `backend/src/main/java/com/dipxinh/support/internal/application/service/InternalAiToolService.java`
- Create: `backend/src/main/java/com/dipxinh/support/internal/web/InternalAiToolsController.java` + DTOs
- Modify: `backend/src/main/java/com/dipxinh/identity/internal/security/SecurityConfig.java`
- Modify: `backend/src/main/resources/application.yaml`
- Modify: `backend/src/test/java/com/dipxinh/ArchitectureTest.java` (update module count `10` → `11` + add strict hexagonal rule for `support.internal.application`)
- Test: `backend/src/test/java/com/dipxinh/InternalAiToolsIntegrationTest.java`

**Interfaces:**
- Consumes: `ShopDirectory`, `CatalogQueryApi`, `RentalStockApi`, `SaleStockApi`, `FittingQueryApi`, `RentalOrderLookupApi`, `SaleOrderLookupApi`, `ShopAnalyticsQueryApi`.
- Produces HTTP endpoints (all require header `X-Internal-Service-Key`):
  - `GET /v1/internal/ai/shops/{shopId}/context`
  - `POST /v1/internal/ai/shops/{shopId}/catalog/search` (`{ query, mode, maxBudget, size, color, limit }`)
  - `POST /v1/internal/ai/shops/{shopId}/availability/check` (`{ variantIds[], pickupAt, returnDueAt }`)
  - `GET /v1/internal/ai/shops/{shopId}/fitting-slots?date=YYYY-MM-DD`
  - `POST /v1/internal/ai/shops/{shopId}/orders/lookup` (`{ orderCode, phone }`)
  - `GET /v1/internal/ai/shops/{shopId}/diagnostics` (plan, status, failedOutbox24h, openRentalOrdersCount — zero PII)

- [ ] **Step 1: Write failing integration test `InternalAiToolsIntegrationTest`**
  - Assert: (a) missing/wrong `X-Internal-Service-Key` returns `401`, (b) valid key returns shop context & searches only published products of `shopId` (never returns shop B's products), (c) availability check uses real sweep-line stock and reflects booked orders, (d) order lookup returns `404` when phone doesn't match and `200` with sanitized status when `orderCode + phone` match.
- [ ] **Step 2: Expose clean `@NamedInterface("api")` contracts from `operations`, `booking`, `sales`, `reporting`**
  - Keep implementations inside each module's `internal` package delegating to existing services (`FittingService`, `RentalBookingService`, `SaleOrderService`, `ShopReportingService`).
- [ ] **Step 3: Add `app.ai.*` config properties in `application.yaml` and register `InternalServiceAuthFilter`**
  - Config keys: `app.ai.enabled` (`AI_SERVICE_ENABLED:false`), `app.ai.base-url` (`AI_SERVICE_URL:http://localhost:8000`), `app.ai.internal-key` (`AI_INTERNAL_SERVICE_KEY:dev-internal-ai-key-change-me`), `app.ai.timeout-seconds` (`18`).
  - `InternalServiceAuthFilter` intercepts `/v1/internal/ai/**`, rejects with RFC-9457 `401` if configured key is blank or constant-time `MessageDigest.isEqual` fails; otherwise sets a dedicated internal `UsernamePasswordAuthenticationToken` with authority `ROLE_INTERNAL_AI`.
  - Update `SecurityConfig` to require `hasAuthority("ROLE_INTERNAL_AI")` on `/v1/internal/ai/**`.
- [ ] **Step 4: Implement `InternalAiToolService` and `InternalAiToolsController`**
  - Catalog search filters strictly by `shopId` + `isPublished = true` + `archivedAt IS NULL`, matches Vietnamese accent-insensitive / case-insensitive tokens across title, category, description, color, size, and enforces `limit <= 10`.
  - Availability check delegates to `RentalStockApi.computePeakBookedQuantity` + `calculateVariantPricing` + `SaleStockApi` snapshot.
  - Diagnostics aggregates safe tenant metrics via read-only query (zero customer PII).
- [ ] **Step 5: Update `ArchitectureTest` expected module count to `11` and run tests**
  - Run: `cd backend && ./mvnw test -Dtest=ArchitectureTest,InternalAiToolsIntegrationTest`
  - Expected: PASS (0 failures).
- [ ] **Step 6: Commit**
  - `git commit -m "feat(support): add internal read-only AI tool APIs with service-key auth"`

---

### Task 3: Python FastAPI `ai-service` (Strict Clean Architecture + Gemini Multimodal + Tool Calling + Triage + Insights)

**Files:**
- Create: `ai-service/requirements.txt`, `ai-service/Dockerfile`, `ai-service/.dockerignore`, `ai-service/.env.example`
- Create (Domain — pure Python): `ai-service/app/domain/models.py`, `ai-service/app/domain/policies.py`, `ai-service/app/domain/exceptions.py`
- Create (Application — ports & use cases): `ai-service/app/application/ports/llm_port.py`, `ai-service/app/application/ports/shop_tools_port.py`, `ai-service/app/application/use_cases/triage_ticket_use_case.py`, `ai-service/app/application/use_cases/shop_insights_use_case.py`, `ai-service/app/application/use_cases/stylist_reply_use_case.py`, `ai-service/app/application/use_cases/stylist_copilot_use_case.py`
- Create (Infrastructure — adapters): `ai-service/app/infrastructure/config/settings.py`, `ai-service/app/infrastructure/llm/gemini_llm_adapter.py`, `ai-service/app/infrastructure/tools/http_shop_tools_adapter.py`
- Create (Presentation — FastAPI delivery & Composition Root): `ai-service/app/presentation/api/dependencies.py`, `ai-service/app/presentation/api/schemas.py`, `ai-service/app/presentation/api/health_router.py`, `ai-service/app/presentation/api/triage_router.py`, `ai-service/app/presentation/api/insights_router.py`, `ai-service/app/presentation/api/stylist_router.py`, `ai-service/app/presentation/main.py`
- Test: `ai-service/tests/architecture/test_clean_architecture.py`, `ai-service/tests/unit/test_domain_and_use_cases.py`, `ai-service/tests/integration/test_api_and_adapters.py`

**Interfaces:**
- Consumes: Spring Boot `/v1/internal/ai/shops/{shopId}/...` via `HttpShopToolsAdapter` (`implements ShopToolsPort`) + Google Gemini REST API via `GeminiLlmAdapter` (`implements LlmProviderPort`).
- Produces HTTP endpoints (protected by `X-Internal-Service-Key` except `/health`):
  - `GET /health` → `{ "status": "ok", "provider": "gemini", "model": "...", "configured": true|false }`
  - `POST /internal/v1/triage/ticket` → `{ suggestedPriority, suggestedCategory, summary, suspectedRootCause, draftReply, confidence, model }`
  - `POST /internal/v1/insights/shop` → `{ headline, highlights[], risks[], recommendedActions[], model }`
  - `POST /internal/v1/stylist/reply` → `{ replyText, cards[], handoffSuggested, conversationSummary, toolsCalled[], model }`
  - `POST /internal/v1/stylist/copilot` → `{ conversationSummary, suggestedReplies[] }`

- [ ] **Step 1: Scaffold 4-layer Clean Architecture (`domain/`, `application/`, `infrastructure/`, `presentation/`) + write `tests/architecture/test_clean_architecture.py`**
  - Dependencies in `requirements.txt`: `fastapi`, `uvicorn[standard]`, `httpx`, `pydantic`, `pydantic-settings`, `pytest`, `pytest-asyncio`, `respx`.
  - `test_clean_architecture.py` parses Python AST across `app/` and fails if `app/domain` imports `fastapi`, `httpx`, `pydantic`, `app.application`, `app.infrastructure`, or `app.presentation`, or if `app/application` imports `fastapi`, `httpx`, `app.infrastructure`, or `app.presentation`.
- [ ] **Step 2: Write failing unit tests (`test_domain_and_use_cases.py`) using Fake Ports & integration tests (`test_api_and_adapters.py`) using `respx`**
  - Unit tests (zero HTTP, zero FastAPI): test `StylistReplyUseCase` multi-step tool loop (max 4 iterations), card grounding filter in `domain/policies.py` (strips any card whose `product_id` was not returned by `ShopToolsPort`), handoff detection, and `TriageTicketUseCase` / `ShopInsightsUseCase` structured validation.
  - Integration tests: verify `X-Internal-Service-Key` returns `401` on wrong/missing key, `/health` returns `200`, `GeminiLlmAdapter` handles markdown-fenced JSON + base64 `inline_data` screenshots + clean error mapping on 429/500, and `HttpShopToolsAdapter` always injects `shop_id` from request context.
- [ ] **Step 3: Implement `domain/`, `application/ports/`, and `application/use_cases/`**
  - All Vietnamese boutique system prompts and anti-hallucination guardrails live cleanly in domain/application policies.
- [ ] **Step 4: Implement `infrastructure/` adapters (`GeminiLlmAdapter`, `HttpShopToolsAdapter`, `Settings`) and `presentation/` routers + Composition Root DI (`dependencies.py`, `main.py`)**
- [ ] **Step 5: Add slim multi-stage `ai-service/Dockerfile` (Python `3.12-slim`, non-root user `appuser`, `uvicorn app.presentation.main:app`, `HEALTHCHECK` on `/health`) and run pytest**
  - Run: `cd ai-service && pytest -v`
  - Expected: Architecture, Unit, and Integration tests ALL PASS.
- [ ] **Step 6: Commit**
  - `git commit -m "feat(ai-service): create Clean Architecture Python FastAPI service with Gemini multimodal, tool-calling stylist, triage and insights"`

---

### Task 4: Support Tickets Backend + Async AI Ticket Triage Worker + Shop AI Insights API (Strict Hexagonal)

**Files:**
- Create (Domain — pure Java): `backend/src/main/java/com/dipxinh/support/internal/domain/` (`SupportTicket`, `SupportTicketMessage`, `AiTriageResult`, `TicketStatus`, `TicketCategory`, `TicketPriority`, `AiTriageStatus`)
- Create (Application Ports & Services): `backend/src/main/java/com/dipxinh/support/internal/application/port/out/` (`SupportTicketRepository`, `SupportTicketMessageRepository`, `AiServicePort`, `SupportMediaStoragePort`), `internal/application/dto/`, `internal/application/service/` (`SupportTicketService`, `AiTicketTriageWorker`, `ShopAiInsightsService`)
- Create (Infrastructure Adapters): `backend/src/main/java/com/dipxinh/support/internal/infrastructure/entity/` (`SupportTicketEntity`, `SupportTicketMessageEntity`), `infrastructure/repository/` (`SpringDataSupportTicketRepository`, `SpringDataSupportTicketMessageRepository`, `JpaSupportTicketRepositoryAdapter`, `JpaSupportTicketMessageRepositoryAdapter`), `infrastructure/client/` (`AiServiceProperties`, `RestAiServiceAdapter`), `infrastructure/storage/` (`LocalSupportMediaStorageAdapter`)
- Create (Web): `backend/src/main/java/com/dipxinh/support/internal/web/` (`ShopSupportTicketController`, `PlatformSupportTicketController`, `ShopAiInsightsController` + DTOs)
- Test: `backend/src/test/java/com/dipxinh/SupportTicketAndInsightsIntegrationTest.java`

**Interfaces:**
- Produces HTTP endpoints:
  - Shop (`OWNER`/`MANAGER`, allowed even when shop is `SUSPENDED`/`RESTRICTED`):
    - `GET /v1/shops/{shopId}/support-tickets`
    - `POST /v1/shops/{shopId}/support-tickets` (`{ category, priority, subject, description, pageUrl, attachments[] }`)
    - `GET /v1/shops/{shopId}/support-tickets/{ticketId}`
    - `POST /v1/shops/{shopId}/support-tickets/{ticketId}/messages` (`{ body, attachments[] }`)
    - `POST /v1/shops/{shopId}/support-tickets/media` (multipart screenshot upload, max 5MB, magic-bytes check)
  - Platform Admin (`ROLE_PLATFORM_ADMIN`):
    - `GET /v1/platform/support-tickets?status=&priority=&shopId=&q=`
    - `GET /v1/platform/support-tickets/{ticketId}` (includes `aiTriageResult` + internal notes)
    - `POST /v1/platform/support-tickets/{ticketId}/messages` (`{ body, attachments[], isInternalNote }`)
    - `PATCH /v1/platform/support-tickets/{ticketId}/status` (`{ status, priority }`)
    - `POST /v1/platform/support-tickets/{ticketId}/retriage` (resets `ai_triage_status = PENDING`, `attempts = 0`)
  - Shop AI Insights (`OWNER`/`MANAGER`):
    - `POST /v1/shops/{shopId}/reports/ai-insights?from=YYYY-MM-DD&to=YYYY-MM-DD`

- [ ] **Step 1: Write failing integration test `SupportTicketAndInsightsIntegrationTest`**
  - Verify: (a) `SHOP_STAFF` gets `403` creating ticket while `OWNER`/`MANAGER` (including `SUSPENDED` shop) succeeds `201`; (b) Platform Admin internal note (`isInternalNote=true`) is visible on `/v1/platform/...` but **excluded** from `/v1/shops/{shopId}/...`; (c) Public Admin reply switches `OPEN → WAITING_SHOP` and creates `IN_APP` shop notification; (d) `AiTicketTriageWorker` saves `aiTriageResult` when `AiServicePort` succeeds and schedules retry without failing ticket creation when `AiServicePort` throws; (e) `POST /reports/ai-insights` returns structured summary and gracefully returns `503 AI_SERVICE_UNAVAILABLE` when AI is disabled/down.
- [ ] **Step 2: Implement `AiServicePort` + `RestAiServiceAdapter` (Spring `RestClient` with explicit connect/read timeouts and `X-Internal-Service-Key` header) and `SupportTicketRepository` + `JpaSupportTicketRepositoryAdapter`**
  - Integration tests mock `AiServicePort` cleanly with `@MockitoBean` without touching infrastructure internals.
- [ ] **Step 3: Implement `SupportTicketService`, `AiTicketTriageWorker`, `ShopAiInsightsService`, and Controllers**
  - `AiTicketTriageWorker`: `@Scheduled(fixedDelay = 10_000L)`, uses native `FOR UPDATE SKIP LOCKED` batch of 5 via `SupportTicketRepository`, exponential backoff `1m / 5m / 15m` (max 3 attempts), reads local attachment bytes safely via `SupportMediaStoragePort` (verify normalized path stays inside `MEDIA_UPLOAD_DIR`, max 1 screenshot < 4MB), fetches diagnostics via `ShopDiagnosticsQueryPort`, calls `AiServicePort.triageTicket(...)`.
  - Anti-spam: limit max 10 new tickets per shop per 24 hours (`429`).
- [ ] **Step 4: Run tests**
  - Run: `cd backend && ./mvnw test -Dtest=SupportTicketAndInsightsIntegrationTest,ArchitectureTest`
  - Expected: PASS (0 failures).
- [ ] **Step 5: Commit**
  - `git commit -m "feat(support): add shop-to-platform support tickets, async AI triage worker and finance AI insights"`

---

### Task 5: Frontend — Support Tickets (Shop + Platform Admin) & Finance AI Insights

**Files:**
- Create: `frontend/src/domains/support/support.types.ts`
- Create: `frontend/src/domains/support/ticket.api.ts`
- Create: `frontend/src/domains/support/index.ts`
- Create: `frontend/src/features/dashboard/support/ShopSupportPage.tsx`
- Create: `frontend/src/features/dashboard/support/CreateTicketDialog.tsx`
- Create: `frontend/src/features/dashboard/support/TicketDetailDrawer.tsx`
- Create: `frontend/src/features/platform/PlatformTicketsPage.tsx`
- Create: `frontend/src/features/platform/PlatformTicketDetailDrawer.tsx`
- Modify: `frontend/src/app/layouts/components/DashboardSidebar.tsx` (add `Hỗ trợ & Báo lỗi` under settings/support group for `OWNER`/`MANAGER`)
- Modify: `frontend/src/app/layouts/PlatformAdminLayout.tsx` (add `Hỗ trợ & Khiếu nại` nav item to `/platform/tickets`)
- Modify: `frontend/src/app/router/dashboard.routes.tsx` & `frontend/src/app/router/platform.routes.tsx`
- Modify: `frontend/src/features/dashboard/finance/FinancePage.tsx` (add `AI Phân tích kinh doanh` card)

**Interfaces:**
- Consumes: Task 4 ticket & AI insights REST endpoints.
- Produces: Reusable `TicketDetailDrawer` pattern, `ticketApi`, and complete Shop/Platform ticket workflows.

- [ ] **Step 1: Create `src/domains/support/support.types.ts` and `ticket.api.ts`**
  - Define strict TypeScript DTOs matching Backend responses (including `AiTriageResult` and `ShopAiInsightsResponse`).
- [ ] **Step 2: Build Shop Support UI (`ShopSupportPage`, `CreateTicketDialog`, `TicketDetailDrawer`)**
  - Allow uploading up to 3 screenshot attachments via `ticketApi.uploadMedia`, auto-populate `pageUrl`, filter tickets by status, reply in thread, display status badges in Modern Atelier design tokens.
- [ ] **Step 3: Build Platform Admin Tickets UI (`PlatformTicketsPage`, `PlatformTicketDetailDrawer`)**
  - Filter bar (status, priority, search), table with AI suggested priority pill, detail drawer showing:
    - Customer/shop description & clickable screenshot lightbox
    - **AI Auto-Triage Card**: summary, suspected root cause, confidence badge, *"Dùng nháp phản hồi AI"* button (fills reply box), *"Phân tích lại"* button
    - Toggle *"Ghi chú nội bộ (chỉ Admin thấy)"* vs *"Phản hồi công khai tới Shop"* + status/priority controls.
- [ ] **Step 4: Add AI Business Insights panel to `FinancePage.tsx` and wire routes + sidebar links**
  - On-demand button *"Phân tích bằng AI"* for the currently selected date range (`from`/`to`), renders headline, highlights, risks, and action checklist; shows graceful fallback banner when AI service is disabled.
- [ ] **Step 5: Verify TypeScript & Vite production build**
  - Run: `npm --prefix frontend run typecheck && npm --prefix frontend run build`
  - Expected: 0 errors, main chunk < 500 kB.
- [ ] **Step 6: Commit**
  - `git commit -m "feat(frontend): add support tickets UI for shop/platform admin and finance AI insights"`

---

## Milestone 2: Storefront AI Stylist Concierge Chat, Shop Inbox, SSE & Production Packaging

### Task 6: Storefront Chat & Shop Inbox Persistence + Guest Auth + SSE Broker (Strict Hexagonal)

**Files:**
- Create (Domain — pure Java): `backend/src/main/java/com/dipxinh/support/internal/domain/` (`ChatConversation`, `ChatMessage`, `StylistProductCard`, `ChatAiMode`, `ChatSenderType`)
- Create (Application Ports & Services): `backend/src/main/java/com/dipxinh/support/internal/application/port/out/` (`ChatConversationRepository`, `ChatMessageRepository`, `ChatEventStreamPort`), `internal/application/service/` (`StorefrontChatService`, `ShopInboxService`)
- Create (Infrastructure Adapters): `backend/src/main/java/com/dipxinh/support/internal/infrastructure/entity/` (`ChatConversationEntity`, `ChatMessageEntity`), `infrastructure/repository/` (`SpringDataChatConversationRepository`, `SpringDataChatMessageRepository`, `JpaChatConversationRepositoryAdapter`, `JpaChatMessageRepositoryAdapter`), `infrastructure/sse/` (`InMemoryChatSseBrokerAdapter`)
- Create (Web): `backend/src/main/java/com/dipxinh/support/internal/web/` (`StorefrontChatController`, `ShopInboxController` + DTOs)
- Modify: `backend/src/main/java/com/dipxinh/identity/internal/security/SecurityConfig.java` (permit `/v1/storefront/shops/*/chat/**`)
- Test: `backend/src/test/java/com/dipxinh/StorefrontChatIntegrationTest.java`

**Interfaces:**
- Produces HTTP endpoints:
  - Storefront (Guest via `X-Visitor-Token` OR logged-in Customer via JWT):
    - `POST /v1/storefront/shops/{slug}/chat/conversations` (`{ guestName?, guestPhone? }` → `{ conversation, visitorToken? }`)
    - `GET /v1/storefront/shops/{slug}/chat/conversations/{id}/messages`
    - `POST /v1/storefront/shops/{slug}/chat/conversations/{id}/messages` (`{ body, attachments[] }`)
    - `PATCH /v1/storefront/shops/{slug}/chat/conversations/{id}/contact` (`{ guestName, guestPhone }` → links/upserts `customer_profiles`)
    - `POST /v1/storefront/shops/{slug}/chat/conversations/{id}/handoff` (explicitly requests human staff)
    - `POST /v1/storefront/shops/{slug}/chat/media` (multipart style image upload, max 3MB, magic-bytes check, IP rate-limited)
    - `GET /v1/storefront/shops/{slug}/chat/conversations/{id}/stream` (`text/event-stream`, accepts `X-Visitor-Token` or `?visitorToken=` or JWT)
  - Shop Dashboard (`OWNER`/`MANAGER`/`STAFF`):
    - `GET /v1/shops/{shopId}/chat/conversations?filter=ALL|UNREAD|HANDOFF|AI_ACTIVE`
    - `GET /v1/shops/{shopId}/chat/conversations/{id}/messages`
    - `POST /v1/shops/{shopId}/chat/conversations/{id}/messages` (`{ body, attachments[] }` → auto sets `HUMAN_HANDOFF`)
    - `PATCH /v1/shops/{shopId}/chat/conversations/{id}/ai-mode` (`{ aiMode: AI_ACTIVE | HUMAN_HANDOFF | AI_DISABLED }`)
    - `PATCH /v1/shops/{shopId}/chat/conversations/{id}/status` (`{ status: OPEN | RESOLVED }`)
    - `GET /v1/shops/{shopId}/chat/stream` (`text/event-stream` for shop staff inbox updates)

- [ ] **Step 1: Write failing integration test `StorefrontChatIntegrationTest` (auth, isolation & persistence)**
  - Verify: (a) guest can create conversation, receives `visitorToken`, sends/reads messages; (b) wrong `visitorToken` or cross-shop `slug` returns `403`/`404`; (c) updating guest contact links/normalizes `customer_profiles`; (d) shop staff reply sets `ai_mode = HUMAN_HANDOFF`, resets `unread_for_shop = 0`, increments `unread_for_customer`; (e) IP rate limiter enforces burst limit on guest chat creation/uploads.
- [ ] **Step 2: Implement `ChatEventStreamPort` & `InMemoryChatSseBrokerAdapter` (thread-safe `ConcurrentHashMap` of `SseEmitter` per `shopId` and `conversationId`, 25s heartbeat comment `:keepalive` to survive proxies, auto-cleanup on completion/timeout/error)**
- [ ] **Step 3: Implement `StorefrontChatService`, `ShopInboxService`, `StorefrontChatController`, `ShopInboxController`, and update `SecurityConfig`**
  - Note: For `GET .../stream`, authenticate either via `SecurityContext` JWT or `X-Visitor-Token` / `?visitorToken=` (for browser `EventSource` compatibility when guest is not logged in). For shop SSE stream, support `fetch` streaming with `Authorization: Bearer` on FE so JWT is never leaked in URL query params!
- [ ] **Step 4: Run tests**
  - Run: `cd backend && ./mvnw test -Dtest=StorefrontChatIntegrationTest,ArchitectureTest`
  - Expected: PASS (0 failures).
- [ ] **Step 5: Commit**
  - `git commit -m "feat(support): add storefront guest/customer chat, shop inbox APIs and SSE broker"`

---

### Task 7: Connect Storefront Chat to `ai-service` (AI Stylist + Card Validation + Staff Copilot)

**Files:**
- Modify: `backend/src/main/java/com/dipxinh/support/internal/application/service/StorefrontChatService.java`
- Modify: `backend/src/main/java/com/dipxinh/support/internal/application/service/ShopInboxService.java`
- Modify: `backend/src/main/java/com/dipxinh/support/internal/web/ShopInboxController.java` (add `POST /v1/shops/{shopId}/chat/conversations/{id}/copilot`)
- Modify: `backend/src/test/java/com/dipxinh/StorefrontChatIntegrationTest.java`

**Interfaces:**
- Consumes: `AiServicePort.generateStylistReply(...)`, `AiServicePort.generateCopilotDraft(...)`, `CatalogQueryApi`, `ShopNotificationApi`.
- Produces:
  - Automatic AI Stylist reply message (`AI_STYLIST`) with tenant-verified `structured_cards` whenever `aiMode == AI_ACTIVE`, `shop.aiStylistEnabled`, and monthly/conversation turn limits are not exceeded.
  - `POST /v1/shops/{shopId}/chat/conversations/{id}/copilot` returning `{ conversationSummary, suggestedReplies[] }`.

- [ ] **Step 1: Add failing tests to `StorefrontChatIntegrationTest` covering AI Stylist, Card Sanitization, Human Handoff, and AI Outage**
  - Test 1: Customer sends message with `AI_ACTIVE` → mocked `AiServicePort` returns reply + 2 cards (1 valid `shopId` product, 1 foreign shop product) → only the valid `shopId` card is persisted & returned.
  - Test 2: Staff replies → `aiMode` becomes `HUMAN_HANDOFF` → next customer message does **not** invoke `AiServicePort` and dispatches `ShopNotificationApi`.
  - Test 3: `AiServicePort` throws timeout/500 → customer message still returns `201 Created`, no 500 error, shop receives `IN_APP` notification.
  - Test 4: `POST .../copilot` returns summary + suggested replies for staff.
- [ ] **Step 2: Implement AI Stylist orchestration in `StorefrontChatService`**
  - Cap conversation history sent to `ai-service` at last 12 messages; include base64 image if latest customer message has a local uploaded style attachment (< 3MB).
  - Enforce monthly shop AI turn count (query `COUNT(*)` of `AI_STYLIST` messages in current UTC month vs `shop.aiMonthlyTurnLimit`) and per-conversation cap (`20` AI turns).
  - Validate every returned `StylistCard.productId` exists and is published in `shopId` before persisting `structured_cards`.
  - Publish SSE `message.created` for the AI reply (and `conversation.updated` if `handoffSuggested == true`).
- [ ] **Step 3: Implement `generateCopilotDraft` in `ShopInboxService` + controller endpoint**
- [ ] **Step 4: Run full backend test suite**
  - Run: `cd backend && ./mvnw test`
  - Expected: All tests PASS (0 failures).
- [ ] **Step 5: Commit**
  - `git commit -m "feat(support): integrate AI Stylist Concierge, card tenant guardrails and staff Copilot"`

---

### Task 8: Frontend — Storefront Floating AI Stylist & Chat Widget

**Files:**
- Create: `frontend/src/domains/support/chat.api.ts`
- Create: `frontend/src/domains/support/useChatStream.ts`
- Modify: `frontend/src/domains/support/support.types.ts` & `index.ts`
- Create: `frontend/src/features/storefront/chat/StylistProductCard.tsx`
- Create: `frontend/src/features/storefront/chat/StorefrontChatWidget.tsx`
- Modify: `frontend/src/app/layouts/StorefrontLayout.tsx` (mount `<StorefrontChatWidget shop={shop} />`)

**Interfaces:**
- Consumes: Storefront chat REST + SSE endpoints from Task 6 & 7.
- Produces: Floating button + expandable chat panel respecting `<TenantThemeScope>`, mobile bottom nav clearance (`bottom-20 sm:bottom-5`), rich product cards, image upload, and human handoff controls.

- [ ] **Step 1: Add chat DTOs, `chatApi` (using `fetch` + `X-Visitor-Token` / JWT), and `useChatStream` hook**
  - `useChatStream`: uses native `fetch` readable stream (for authenticated requests with `Authorization: Bearer`) or `EventSource` (for guest `?visitorToken=`), auto-reconnects with exponential backoff, and falls back to 4-second polling if SSE disconnects.
- [ ] **Step 2: Build `StylistProductCard.tsx`**
  - Compact card inside chat bubble: thumbnail image, product title, size/color tag, rental price + deposit (formatted VND), availability pill (*"Còn trống lịch"* / *"Còn hàng bán"*), AI styling reason, and 2 action links: **"Xem & Đặt thuê"** (`/shop/${slug}/products/${productId}`) and **"Hẹn thử đồ"** (`/shop/${slug}/fitting?variantId=${variantId}`).
- [ ] **Step 3: Build `StorefrontChatWidget.tsx` and mount inside `StorefrontLayout.tsx`**
  - Persist `{ conversationId, visitorToken }` per `shop.slug` in `localStorage`.
  - Empty state with 3–4 quick prompt chips (*"Tư vấn đồ đi tiệc theo dáng & ngân sách"*, *"Kiểm tra lịch trống cuối tuần này"*, *"Giờ mở cửa & chính sách cọc"*, *"Tra cứu đơn hàng"*).
  - Support attaching 1 inspiration image (with preview + remove), inline collapsible *"Để lại Tên & SĐT để shop liên hệ"* bar for guests, status pill (*"AI Stylist đang hỗ trợ"* vs *"Nhân viên shop trực tiếp"*), and *"Gặp nhân viên shop"* handoff button.
- [ ] **Step 4: Verify TypeScript & build**
  - Run: `npm --prefix frontend run typecheck && npm --prefix frontend run build`
  - Expected: 0 errors.
- [ ] **Step 5: Commit**
  - `git commit -m "feat(frontend): add Storefront AI Stylist floating chat widget with rich product cards"`

---

### Task 9: Frontend — Shop Inbox Dashboard & AI Stylist Settings

**Files:**
- Create: `frontend/src/features/dashboard/inbox/ShopInboxPage.tsx`
- Modify: `frontend/src/app/layouts/components/DashboardSidebar.tsx` (add `Hộp thư Khách hàng` nav item with unread badge for all shop roles)
- Modify: `frontend/src/app/layouts/ShopDashboardLayout.tsx` (fetch unread chat count alongside notifications)
- Modify: `frontend/src/app/router/dashboard.routes.tsx` (register `/dashboard/:slug/inbox`)
- Modify: `frontend/src/features/dashboard/settings/ShopSettingsPage.tsx` (add AI Stylist toggle & persona textarea)
- Modify: `frontend/src/domains/tenant/tenant.types.ts` & `shop.api.ts` (map `aiStylistEnabled`, `aiStylistPersona`, `aiMonthlyTurnLimit`)

**Interfaces:**
- Consumes: `chatApi` shop inbox endpoints + `useChatStream` + `shopApi` settings endpoints.
- Produces: Split-pane realtime inbox for `OWNER`/`MANAGER`/`STAFF` and AI Stylist toggle in Shop Settings.

- [ ] **Step 1: Build `ShopInboxPage.tsx` (responsive split-view: list + active thread)**
  - Left pane: filter chips (`Tất cả`, `Chưa đọc`, `Cần người trực`, `AI đang trực`), conversation list with customer/guest name, phone, mode badge, last preview, unread badge.
  - Right pane: message timeline (rendering customer uploaded images + `StylistProductCard` previews sent by AI), top AI Context Strip displaying `ai_summary`, toggle button *"Tắt AI / Bật lại AI"* + *"Đánh dấu đã xong"*, and **AI Copilot bar** with *"Gợi ý câu trả lời AI"* button rendering 2–3 clickable draft reply chips.
  - Realtime updates via `useChatStream` (`GET /v1/shops/{shopId}/chat/stream` with Bearer token over `fetch` stream + polling fallback).
- [ ] **Step 2: Wire `ShopInboxPage` into `DashboardSidebar`, `ShopDashboardLayout`, and `dashboard.routes.tsx`**
- [ ] **Step 3: Add "Trợ lý AI Stylist" section to `ShopSettingsPage.tsx`**
  - Switch `Bật AI Stylist tự động tư vấn trên Storefront`, textarea `Phong cách tư vấn & lưu ý riêng của shop` (e.g., *"Xưng hô em/chị thân thiện, nhấn mạnh miễn phí chỉnh số đo cơ bản"*), and display monthly AI quota info.
- [ ] **Step 4: Verify TypeScript & build**
  - Run: `npm --prefix frontend run typecheck && npm --prefix frontend run build`
  - Expected: 0 errors.
- [ ] **Step 5: Commit**
  - `git commit -m "feat(frontend): add Shop Inbox with AI Copilot and AI Stylist shop settings"`

---

### Task 10: Docker Compose, Nginx SSE Config, Local Dev Proxy & End-to-End Verification

**Files:**
- Modify: `infra/docker/compose.prod.yaml` (add `ai-service` container + pass `AI_SERVICE_ENABLED`, `AI_SERVICE_URL`, `AI_INTERNAL_SERVICE_KEY` to `backend`)
- Modify: `infra/docker/.env.prod.example` (document `AI_SERVICE_ENABLED`, `AI_INTERNAL_SERVICE_KEY`, `GEMINI_API_KEY`, `GEMINI_MODEL`)
- Modify: `frontend/nginx.conf` (add dedicated SSE proxy location with `proxy_buffering off; proxy_cache off; proxy_read_timeout 3600s;`)
- Modify: `frontend/vite.config.ts` (verify `/v1` proxy supports SSE streaming locally)
- Modify: `.agents/memory/PROJECT_STATE.md` (update living memory after verification)

**Interfaces:**
- Produces: Single-command production deployment (`docker compose --env-file infra/docker/.env.prod -f infra/docker/compose.prod.yaml up -d --build`) with all 4 containers healthy.

- [ ] **Step 1: Update `infra/docker/compose.prod.yaml` and `.env.prod.example`**
  - Add `ai-service` built from `../../ai-service`, `restart: unless-stopped`, `depends_on: backend (service_healthy)` (or decoupled healthcheck without circular dependency — **avoid circular `depends_on`**: `backend` connects lazily to `http://ai-service:8000` with graceful fallback, while `ai-service` needs no `depends_on` on startup!).
  - Do NOT publish `ai-service` ports to host (`expose: ["8000"]` only).
- [ ] **Step 2: Update `frontend/nginx.conf` for SSE streaming**
  - Add regex location before `/v1/` for `/v1/.../stream$` with `proxy_http_version 1.1`, `proxy_set_header Connection ''`, `proxy_buffering off`, `proxy_cache off`, `chunked_transfer_encoding on`, `proxy_read_timeout 3600s`.
- [ ] **Step 3: Validate Docker Compose, Python tests, Backend tests, and Frontend build**
  - Run: `cd ai-service && pytest -v`
  - Run: `cd backend && ./mvnw test`
  - Run: `npm --prefix frontend run typecheck && npm --prefix frontend run build`
  - Run: `docker compose --env-file infra/docker/.env.prod.example -f infra/docker/compose.prod.yaml config -q`
  - Expected: All commands exit `0` with 0 failures.
- [ ] **Step 4: Manual E2E Smoke Test (with PostgreSQL + Backend + Python `ai-service` + Frontend)**
  - Test Flow A: Shop Owner creates bug ticket with screenshot → verify `AiTicketTriageWorker` populates AI triage in Platform Admin → Admin writes internal note (verify hidden from shop) → Admin sends public reply (verify shop notification + thread).
  - Test Flow B: Guest opens Storefront chat → sends occasion + date + budget + inspiration photo → verify AI Stylist calls tools & returns in-stock `StylistProductCard` → click *"Gặp nhân viên"* → Shop Inbox receives realtime message + AI summary + Copilot draft → Staff replies → verify AI stays silent on next guest message.
  - Test Flow C: FinancePage → click *"Phân tích bằng AI"* → verify structured insights render cleanly.
- [ ] **Step 5: Update `.agents/memory/PROJECT_STATE.md` and commit**
  - `git commit -m "chore(infra): add ai-service to compose.prod, configure Nginx SSE and verify E2E"`

---

## Self-Review Checklist (Completed)

- **Spec coverage:** Every requirement in `docs/superpowers/specs/2026-12-19-support-tickets-and-ai-stylist-service-design.md` maps to Tasks 1–10 (V19 schema, Internal Tool APIs, Python FastAPI `ai-service`, Support Tickets + Async AI Triage, Finance AI Insights, Storefront Guest/Customer Chat + AI Stylist + Human Handoff, Shop Inbox + Copilot, Docker Compose + Nginx SSE).
- **No circular Docker dependency:** Explicitly kept `ai-service` and `backend` decoupled in `depends_on` (lazy HTTP calls + graceful fallback).
- **No collision with `EmailOutboxWorker`:** AI Ticket Triage uses dedicated columns on `support_tickets` (`ai_triage_status`, `ai_triage_attempts`, `ai_triage_next_attempt_at`) with `FOR UPDATE SKIP LOCKED` inside the `support` module rather than mixing non-email rows into `outbox_events`.
- **Review Focus pinned:** All 5 high-risk failure modes are explicitly covered by automated test steps in Tasks 2, 3, 4, 6, and 7.
