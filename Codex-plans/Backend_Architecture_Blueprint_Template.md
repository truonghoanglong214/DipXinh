# Backend Architecture Blueprint & Reusable Template

> **Nguồn tham chiếu:** Trích xuất trực tiếp từ cấu trúc backend thực tế của dự án **DịpXinh** (`backend/` & `infra/docker/`).
> **Mục đích:** Tài liệu đặc tả chi tiết để mang sang bất kỳ dự án Java/Spring Boot mới nào nhằm tái sử dụng nguyên vẹn kiến trúc, quy ước đặt tên, ranh giới module, bảo mật, xử lý lỗi và quy trình migration.

---

## 1. Tổng quan Kiến trúc & Tech Stack

### 1.1. Phong cách kiến trúc (Hybrid Architecture)
Backend áp dụng mô hình **2 lớp kiến trúc lồng nhau**:
1. **Cấp hệ thống — Modular Monolith (Spring Modulith):**
   - Chia hệ thống thành các **Application Modules** độc lập theo miền nghiệp vụ (`identity`, `catalog`, `booking`, `sales`, ...), cộng với 1 Open Module dùng chung là `shared` (Shared Kernel).
   - Mọi ranh giới giữa các module được **ép buộc bằng test tự động** (`ArchitectureTest` của Spring Modulith). Không thể "lỡ tay" import nội bộ module khác.
2. **Cấp bên trong mỗi Module — Hexagonal Architecture (Ports & Adapters):**
   - Tách bạch hoàn toàn **Domain thuần Java** khỏi **JPA/Database**, **Spring Web**, và **External Infrastructure**.
   - Dễ unit test nghiệp vụ mà không cần khởi động Spring Context hay Database.

### 1.2. Tech Stack & Phiên bản chuẩn
| Thành phần | Công nghệ / Thư viện | Phiên bản tham chiếu | Ghi chú |
|---|---|---|---|
| Ngôn ngữ | Java (LTS) | `21` | Dùng `record`, text blocks `"""`, pattern matching |
| Framework | Spring Boot | `4.1.1` | `spring-boot-starter-parent` |
| Modularity | Spring Modulith | `2.1.1` | BOM `spring-modulith-bom` |
| Build Tool | Maven + Maven Wrapper | `./mvnw` | Không phụ thuộc Maven cài sẵn trên máy |
| Web / Validation | `spring-boot-starter-webmvc`, `spring-boot-starter-validation` | Theo Spring Boot | Jakarta Validation (`@Valid`, `@NotBlank`, ...) |
| Persistence | Spring Data JPA (Hibernate) + JDBC (`JdbcTemplate`) | Theo Spring Boot | `ddl-auto: validate` (Schema-first) |
| Database | PostgreSQL | `17` | Chạy local qua Docker Compose |
| Migration | Flyway + `flyway-database-postgresql` | Theo Spring Boot | Append-only SQL migrations (`V1__...sql`) |
| Security & Auth | Spring Security + JJWT (`io.jsonwebtoken`) | JJWT `0.12.6` | Stateless JWT Access + Stateful HttpOnly Refresh Cookie |
| API Docs | SpringDoc OpenAPI (`springdoc-openapi-starter-webmvc-ui`) | `2.8.5` | Swagger UI tại `/swagger` |
| Observability | `spring-boot-starter-actuator` + SLF4J MDC | Theo Spring Boot | `/actuator/health`, `X-Request-Id` tracing |
| Testing | JUnit 5, Spring Modulith Test, Testcontainers PostgreSQL | Theo Spring Boot | `ArchitectureTest` + `FlywayMigrationTest` |

---

## 2. Cấu trúc Thư mục Chuẩn (Directory Tree)

Khi áp dụng cho dự án mới, thay `com.dipxinh` bằng `com.<ten_du_an>` và `DipXinh` bằng `<TenDuAn>`.

```text
<project-root>/
├── infra/
│   └── docker/
│       ├── compose.yaml                     # PostgreSQL 17 local + healthcheck
│       └── .env.example                     # Mẫu biến môi trường DB local
└── backend/
    ├── .mvn/wrapper/                        # Maven Wrapper
    ├── mvnw / mvnw.cmd
    ├── pom.xml                              # Dependencies & BOM quản lý tập trung
    └── src/
        ├── main/
        │   ├── java/com/<project>/
        │   │   ├── <Project>Application.java        # Entry point (@SpringBootApplication)
        │   │   │
        │   │   ├── shared/                          # [OPEN MODULE] Shared Kernel
        │   │   │   ├── package-info.java            # @ApplicationModule(type = Type.OPEN)
        │   │   │   ├── exception/                   # Base exceptions dùng chung toàn app
        │   │   │   │   ├── AppException.java        # (Abstract base: status + code + message)
        │   │   │   │   ├── BusinessRuleException.java
        │   │   │   │   ├── ConflictException.java
        │   │   │   │   ├── ForbiddenException.java
        │   │   │   │   ├── ResourceNotFoundException.java
        │   │   │   │   └── UnauthorizedException.java
        │   │   │   ├── money/
        │   │   │   │   └── MoneyUtils.java          # Helper BigDecimal tiền tệ
        │   │   │   ├── time/
        │   │   │   │   └── TimeConfig.java          # Bean Clock.systemUTC()
        │   │   │   └── internal/                    # Nội bộ của shared (không expose)
        │   │   │       └── web/
        │   │   │           ├── CorrelationIdFilter.java   # X-Request-Id + MDC traceId
        │   │   │           └── GlobalExceptionHandler.java# RFC 7807 ProblemDetail
        │   │   │
        │   │   ├── identity/                        # [MODULE MẪU ĐẦY ĐỦ] Auth, User, Tenant
        │   │   │   ├── package-info.java            # @ApplicationModule(displayName = "...")
        │   │   │   ├── api/                         # [PUBLIC API] Duy nhất thứ module khác được import
        │   │   │   │   ├── RoleCode.java            # Enum / DTO / Guard / Port công khai
        │   │   │   │   └── TenantGuard.java         # (Tùy dự án multi-tenant)
        │   │   │   └── internal/                    # [PRIVATE] Cấm module khác import trực tiếp
        │   │   │       ├── domain/                  # Tầng 1: Pure Java Domain Model (không JPA/Spring)
        │   │   │       │   ├── AppUser.java
        │   │   │       │   ├── AuthSession.java
        │   │   │       │   ├── AuthRefreshToken.java
        │   │   │       │   └── UserStatus.java
        │   │   │       ├── application/             # Tầng 2: Use Cases & Outbound Ports
        │   │   │       │   ├── dto/
        │   │   │       │   │   └── LoginResult.java
        │   │   │       │   ├── exception/
        │   │   │       │   │   ├── EmailAlreadyExistsException.java
        │   │   │       │   │   └── InvalidCredentialsException.java
        │   │   │       │   ├── port/
        │   │   │       │   │   └── out/
        │   │   │       │   │       ├── AppUserRepository.java
        │   │   │       │   │       ├── AuthSessionRepository.java
        │   │   │       │   │       └── AuthRefreshTokenRepository.java
        │   │   │       │   └── service/
        │   │   │       │       └── AuthService.java
        │   │   │       ├── infrastructure/          # Tầng 3: JPA Entities, Adapters, Seeder
        │   │   │       │   ├── DataInitializer.java
        │   │   │       │   ├── entity/
        │   │   │       │   │   ├── AppUserEntity.java
        │   │   │       │   │   ├── AuthSessionEntity.java
        │   │   │       │   │   └── AuthRefreshTokenEntity.java
        │   │   │       │   └── repository/
        │   │   │       │       ├── SpringDataAppUserRepository.java
        │   │   │       │       ├── JpaAppUserRepositoryAdapter.java
        │   │   │       │       └── Jdbc<Something>Adapter.java
        │   │   │       ├── security/                # Spring Security, JWT, OpenAPI
        │   │   │       │   ├── SecurityConfig.java
        │   │   │       │   ├── JwtAuthenticationFilter.java
        │   │   │       │   ├── JwtTokenService.java
        │   │   │       │   ├── TokenHashUtils.java
        │   │   │       │   ├── UserPrincipal.java
        │   │   │       │   └── OpenApiConfig.java
        │   │   │       └── web/                     # Tầng 4: REST Controllers & Web DTOs
        │   │   │           ├── AuthController.java
        │   │   │           ├── MeController.java
        │   │   │           └── dto/
        │   │   │               ├── LoginRequest.java
        │   │   │               ├── LoginResponse.java
        │   │   │               ├── RegisterRequest.java
        │   │   │               └── UserProfileResponse.java
        │   │   │
        │   │   └── <domain_module>/                 # [MẪU MODULE NGHIỆP VỤ KHÁC] VD: catalog, orders...
        │   │       ├── package-info.java
        │   │       ├── api/                         # (Chỉ tạo khi module khác cần gọi sang)
        │   │       └── internal/
        │   │           ├── domain/
        │   │           ├── application/
        │   │           │   ├── dto/
        │   │           │   ├── exception/
        │   │           │   ├── port/out/
        │   │           │   └── service/
        │   │           ├── infrastructure/
        │   │           │   ├── entity/
        │   │           │   └── repository/
        │   │           └── web/
        │   │               ├── *Controller.java
        │   │               └── dto/
        │   │
        │   └── resources/
        │       ├── application.yaml                 # Config tổng + env fallback
        │       └── db/migration/                    # Flyway SQL migrations (append-only)
        │           ├── V1__enable_extensions.sql
        │           ├── V2__identity_auth.sql
        │           └── V3__<next_domain>.sql
        │
        └── test/java/com/<project>/
            ├── ArchitectureTest.java                # Kiểm tra biên giới Spring Modulith
            └── FlywayMigrationTest.java             # Kiểm tra migration sạch trên Postgres 17 thật
```

---

## 3. Quy tắc Biên giới Module (Spring Modulith)

### 3.1. Khai báo Module bằng `package-info.java`
Mỗi package cấp 1 ngay dưới `com.<project>` là một **Application Module** và bắt buộc có `package-info.java`:

**Module nghiệp vụ chuẩn (đóng mặc định):**
```java
@org.springframework.modulith.ApplicationModule(
    displayName = "Product Catalog"
)
package com.<project>.catalog;
```

**Module `shared` (mở toàn cục — Shared Kernel):**
```java
@org.springframework.modulith.ApplicationModule(
    displayName = "Shared Kernel",
    type = org.springframework.modulith.ApplicationModule.Type.OPEN
)
package com.<project>.shared;
```

### 3.2. Quy tắc Visibility & Giao tiếp giữa các Module
1. **Mọi implementation phải nằm trong `internal/`:**
   - `com.<project>.<module>.internal.**` bị Spring Modulith khóa kín. Nếu module A import bất kỳ class nào trong `moduleB.internal.*`, `ArchitectureTest` sẽ **FAIL** ngay lập tức.
2. **Chỉ expose hợp đồng tối thiểu qua `api/` (hoặc root package của module):**
   - Đặt các Enum, DTO, Interface/Facade, Guard, hoặc Domain Event cần chia sẻ tại `com.<project>.<module>.api.*` (ví dụ: `com.dipxinh.identity.api.ShopRoleCode`).
   - Lưu ý: Spring Modulith mặc định chỉ expose **root package** của module (`com.<project>.<module>.*`). Nếu muốn expose sub-package `api/`, cần gắn `@NamedInterface("api")` trong `api/package-info.java` (hoặc đặt class public trực tiếp ở root package nếu không dùng `@NamedInterface`).
3. **Không chia sẻ JPA Entity hay Repository giữa các module:**
   - Module `booking` **không được** inject `SpringDataProductRepository` hay map `@ManyToOne` tới `ProductEntity` của module `catalog`.
   - Liên kết giữa các module chỉ lưu **ID (`UUID`)** và truy vấn thông qua Public Port/Facade của module kia hoặc dùng JDBC/Query read-model khi cần tổng hợp báo cáo.
4. **Cấm Circular Dependency (phụ thuộc vòng):**
   - Ví dụ `A -> B -> A` sẽ bị `ApplicationModules.verify()` chặn ngay.

---

## 4. Kiến trúc 4 tầng bên trong mỗi Module (Hexagonal / Ports & Adapters)

### 4.1. Quy tắc chiều phụ thuộc (Dependency Rule)
```text
[ web (Controller, Request/Response DTO) ]
                 │ gọi
                 ▼
[ application (Service, Outbound Port Interface) ] ──▶ [ domain (Pure POJO, Enum, Business Logic) ]
                 ▲
                 │ implements (Dependency Inversion)
[ infrastructure (JPA Entity, SpringDataRepo, JpaAdapter / JdbcAdapter) ]
```

### 4.2. Chi tiết & Code Template từng tầng

#### Tầng 1: `internal/domain/` — Pure Domain Model
- **Quy tắc:** Không `@Entity`, không `@Table`, không `@Component`, không Jackson annotation. Chỉ chứa Java thuần, trạng thái hợp lệ và các hàm nghiệp vụ cốt lõi (`canLogin()`, `isActive(Instant now)`, `hasAtLeast(...)`).
- **Template:**
```java
package com.<project>.identity.internal.domain;

import java.util.UUID;

public final class AppUser {
    private final UUID id;
    private final String email;
    private final String passwordHash;
    private final String displayName;
    private final UserStatus status;

    public AppUser(UUID id, String email, String passwordHash, String displayName, UserStatus status) {
        this.id = id;
        this.email = email;
        this.passwordHash = passwordHash;
        this.displayName = displayName;
        this.status = status;
    }

    public boolean canLogin() {
        return status == UserStatus.ACTIVE;
    }

    // Getters...
}
```

#### Tầng 2: `internal/application/` — Ports, Services, Exceptions
- **`port/out/*Repository.java` (Outbound Port):** Interface thuần Java, nhận và trả về **Domain Model** (tuyệt đối không trả `*Entity`).
```java
package com.<project>.identity.internal.application.port.out;

import com.<project>.identity.internal.domain.AppUser;
import java.util.Optional;
import java.util.UUID;

public interface AppUserRepository {
    Optional<AppUser> findByEmail(String email);
    Optional<AppUser> findById(UUID id);
    boolean existsByEmail(String email);
    AppUser save(AppUser user);
}
```
- **`service/*Service.java`:**
  - Dùng `@Service` và constructor injection (không dùng `@Autowired` trên field).
  - Quản lý transaction bằng `@Transactional` (và `@Transactional(readOnly = true)` cho truy vấn đọc).
  - Inject `java.time.Clock` để lấy thời gian `Instant.now(clock)` — **không gọi `Instant.now()` trực tiếp** để đảm bảo testable và đồng nhất UTC.
- **`exception/*Exception.java`:** Kế thừa exception từ `shared.exception` kèm mã lỗi machine-readable dạng `UPPER_SNAKE_CASE`:
```java
package com.<project>.identity.internal.application.exception;

import com.<project>.shared.exception.ConflictException;

public class EmailAlreadyExistsException extends ConflictException {
    public EmailAlreadyExistsException(String message) {
        super("EMAIL_ALREADY_EXISTS", message);
    }
}
```

#### Tầng 3: `internal/infrastructure/` — Persistence & External Adapters
Tách rõ 3 thành phần cho mỗi bảng:
1. **`entity/*Entity.java`:**
   - Mapping `@Entity`, `@Table(name = "...")`, `@Id @GeneratedValue(strategy = GenerationType.UUID)`.
   - Khai báo rõ `name`, `nullable`, `length`, `@Enumerated(EnumType.STRING)` khớp chính xác với Flyway SQL (vì Hibernate chạy `ddl-auto: validate`).
   - Có constructor `protected Entity() {}` cho JPA và các method cập nhật có chủ đích (`update(...)`) thay vì mở `set*` tràn lan.
2. **`repository/SpringData*Repository.java`:**
   - Interface kế thừa `JpaRepository<*Entity, UUID>`, chỉ làm việc với `*Entity`.
3. **`repository/Jpa*RepositoryAdapter.java`:**
   - Gắn `@Repository`, `implements` Outbound Port (`*Repository`).
   - Chịu trách nhiệm gọi `SpringData*Repository` và map `Entity ↔ Domain` qua hàm private `toDomain(...)`.
   - Khi `save(domain)`: nếu `id == null` thì tạo entity mới; nếu `id != null` thì load entity hiện có và cập nhật trường thay đổi trước khi `save`.
4. **`repository/Jdbc*Adapter.java` (khi cần SQL thuần):**
   - Dùng `JdbcTemplate` cho các thao tác bulk insert, `ON CONFLICT DO NOTHING`, query báo cáo phức tạp hoặc khởi tạo dữ liệu cross-table mà không cần tạo JPA entity thừa.
5. **`DataInitializer.java` (Dev Seed):**
   - `implements CommandLineRunner`, kiểm tra tồn tại trước khi tạo (idempotent). Khuyến nghị gắn `@Profile("!prod")` khi lên production.

#### Tầng 4: `internal/web/` — REST Controllers & DTOs
- **URL Versioning:** Luôn prefix bằng `/v1/...` (ví dụ `/v1/auth/**`, `/v1/me/**`, `/v1/shops/**`).
- **DTOs:** Dùng Java `record` + Jakarta Bean Validation (`@NotBlank`, `@Email`, `@Size`, `@Min`, ...). Tách rõ `*Request` và `*Response`, **không trả Domain hay JPA Entity trực tiếp ra JSON**.
- **Controller mỏng:** Chỉ làm 4 việc:
  1. Nhận & validate input (`@Valid @RequestBody`, `@AuthenticationPrincipal UserPrincipal`).
  2. Gọi Application Service.
  3. Map kết quả sang `*Response` DTO.
  4. Trả `ResponseEntity` với HTTP Status chuẩn (`200 OK`, `201 Created`, `204 No Content`) và Header/Cookie nếu cần.

---

## 5. Tầng `shared` (Shared Kernel) — Chuẩn hóa toàn hệ thống

Mọi dự án mới nên giữ nguyên 4 khối nền tảng này trong `shared/`:

### 5.1. Hệ thống Exception phân cấp (`shared/exception/`)
- **`AppException`** (abstract extends `RuntimeException`): mang `HttpStatus status`, `String code`, `String message`.
- **5 Subclass chuẩn ánh xạ 1–1 với HTTP Status:**
  | Exception | HTTP Status | Mục đích |
  |---|---|---|
  | `BusinessRuleException` | `400 Bad Request` / `422` | Vi phạm quy tắc nghiệp vụ (số lượng âm, sai trạng thái...) |
  | `UnauthorizedException` | `401 Unauthorized` | Chưa đăng nhập, token/session hết hạn hoặc sai mật khẩu |
  | `ForbiddenException` | `403 Forbidden` | Đã đăng nhập nhưng không đủ quyền / sai tenant / sai Origin |
  | `ResourceNotFoundException` | `404 Not Found` | Không tìm thấy tài nguyên |
  | `ConflictException` | `409 Conflict` | Trùng email/slug, trùng lịch, xung đột dữ liệu đồng thời |

### 5.2. Xử lý lỗi tập trung chuẩn RFC 7807 (`GlobalExceptionHandler`)
Đặt trong `shared/internal/web/GlobalExceptionHandler.java` với `@RestControllerAdvice`. Mọi lỗi trả về định dạng `application/problem+json` (`org.springframework.http.ProblemDetail`) đồng nhất để Frontend dễ parse:

```json
{
  "type": "about:blank",
  "title": "Bad Request",
  "status": 400,
  "detail": "Dữ liệu đầu vào không hợp lệ.",
  "instance": "/v1/auth/register",
  "code": "VALIDATION_ERROR",
  "timestamp": "2026-12-11T05:00:00Z",
  "traceId": "c6f8e2b4-7a21-4d8e-9b10-1a2b3c4d5e6f",
  "fieldErrors": {
    "email": "must be a well-formed email address"
  }
}
```
- Bắt đầy đủ: `AppException`, `MethodArgumentNotValidException` (`VALIDATION_ERROR` + `fieldErrors`), `HttpMessageNotReadableException` (`MALFORMED_REQUEST`), `AuthenticationException` (`UNAUTHORIZED`), `AccessDeniedException` (`FORBIDDEN`), và fallback `Exception` (`INTERNAL_ERROR` — ghi log stacktrace kèm `traceId`, không lộ chi tiết nội bộ ra client).

### 5.3. Request Correlation ID (`CorrelationIdFilter`)
- `extends OncePerRequestFilter`, gắn `@Component` + `@Order(Ordered.HIGHEST_PRECEDENCE)`.
- Đọc header `X-Request-Id` từ client (nếu hợp lệ và `<= 64` ký tự), nếu không có thì sinh `UUID.randomUUID()`.
- Gắn vào `MDC.put("traceId", traceId)` và set response header `X-Request-Id`. Luôn `MDC.remove("traceId")` trong khối `finally`.

### 5.4. Thời gian & Tiền tệ (`TimeConfig`, `MoneyUtils`)
- **`TimeConfig`:** Khai báo `@Bean public Clock clock() { return Clock.systemUTC(); }`. Toàn bộ DB lưu `TIMESTAMPTZ` ở UTC; FE tự format theo múi giờ người dùng.
- **`MoneyUtils`:** Dùng `BigDecimal` với `RoundingMode.HALF_UP` (VD: VND dùng scale `0`). Tuyệt đối không dùng `float`/`double` cho tiền.

---

## 6. Kiến trúc Security, Authentication & Session

Đây là mô hình **Stateless Access Token + Stateful Revocable Session + HttpOnly Refresh Cookie**, an toàn cho cả SPA (React/Vue/Next) và Mobile:

### 6.1. Cơ chế Dual-Token & Session Lifecycle
1. **Access Token (JWT - HS256 qua JJWT `0.12.6`):**
   - Thời hạn ngắn: **15 phút** (`app.security.jwt.expiration-minutes`).
   - Payload claims: `sub` (`userId`), `sid` (`sessionId`), `email`, `iss` (issuer), `aud` (audience), `iat`, `exp`.
   - **Prod Safety Check:** Trong constructor `JwtTokenService`, nếu active profile có `prod` mà secret rỗng, vẫn là default dev secret, hoặc `< 32 bytes` → ném `IllegalStateException` fail-fast khi khởi động app.
2. **Refresh Token (Opaque Random Token):**
   - Lưu bản gốc trong cookie: `HttpOnly`, `SameSite=Lax`, `Path=/v1/auth`, `Secure` (bật ở prod qua `COOKIE_SECURE=true`).
   - Trong DB (`auth_refresh_tokens`) **chỉ lưu SHA-256 hash** (`TokenHashUtils`), không bao giờ lưu plain token.
   - Hỗ trợ **Refresh Token Rotation** (mỗi lần `/refresh` sinh token mới, vô hiệu hóa token cũ).
   - Hỗ trợ **2 mốc hết hạn độc lập** (`auth_sessions`):
     - `idle-days: 7` (không hoạt động 7 ngày hết hạn).
     - `absolute-days: 30` (tối đa 30 ngày bắt buộc đăng nhập lại).
   - Bảo vệ CSRF cho cookie endpoints (`/refresh`, `/logout`): Kiểm tra header `Origin` nằm trong danh sách `allowed-origins` khi `app.security.csrf.require-origin=true`.

### 6.2. Luồng xác thực mỗi Request (`JwtAuthenticationFilter`)
1. Đọc header `Authorization: Bearer <token>`. Nếu không có → cho đi tiếp (Spring Security sẽ chặn nếu endpoint yêu cầu authenticated).
2. Verify chữ ký, `issuer`, `audience`, `expiration` bằng `JwtTokenService` (dùng `Clock`).
3. Trích xuất `userId`, `sessionId`, `email`.
4. **Kiểm tra trạng thái thực (Instant Revocation):**
   - Tra `authSessionRepository.findById(sessionId)` → `session.isActive(now)`.
   - Tra `appUserRepository.findById(userId)` → `user.canLogin()`.
   - Nhờ kiểm tra `sessionId`, khi user bấm **Đăng xuất / Đổi mật khẩu / Thu hồi thiết bị**, Access Token cũ lập tức mất hiệu lực ngay mà không phải đợi hết 15 phút.
5. Tạo `UserPrincipal(UUID userId, UUID sessionId, String email)` (`record implements Principal`) và đặt vào `SecurityContextHolder`.

### 6.3. Bộ Endpoint Auth chuẩn (`/v1/auth/*` & `/v1/me`)
- **Public (`permitAll`):**
  - `POST /v1/auth/register`
  - `POST /v1/auth/login`
  - `POST /v1/auth/refresh`
  - `POST /v1/auth/logout`
  - `POST /v1/auth/forgot-password`
  - `POST /v1/auth/reset-password`
  - `GET /actuator/health/**`, `/swagger`, `/swagger-ui/**`, `/v3/api-docs/**`
- **Authenticated:**
  - `GET /v1/auth/sessions` — Xem danh sách phiên đăng nhập trên các thiết bị
  - `DELETE /v1/auth/sessions/{sessionId}` — Thu hồi 1 phiên cụ thể
  - `POST /v1/auth/logout-all` — Đăng xuất mọi thiết bị
  - `POST /v1/auth/change-password` — Đổi mật khẩu & thu hồi phiên khác
  - `GET /v1/me` — Lấy thông tin profile hiện tại

### 6.4. CORS & OpenAPI
- **CORS (`SecurityConfig`):** Đọc `app.security.cors.allowed-origins` từ config; cho phép `GET, POST, PUT, PATCH, DELETE, OPTIONS`; headers `Authorization, Content-Type, Accept, X-Requested-With, Idempotency-Key`; `allowCredentials = true`.
- **OpenAPI (`OpenApiConfig`):** Cấu hình sẵn `SecurityScheme` kiểu `HTTP bearer JWT` (`BearerAuth`) để test trực tiếp mọi API có khóa trên `/swagger`.

---

## 7. Database, Flyway Migration & Local Docker Infra

### 7.1. Nguyên tắc Schema-First
- **Flyway làm chủ hoàn toàn schema:** `spring.flyway.enabled: true`, `baseline-on-migrate: false`.
- **Hibernate chỉ kiểm tra, KHÔNG tự sửa DB:** `spring.jpa.hibernate.ddl-auto: validate`. Nếu Entity lệch kiểu dữ liệu/tên cột so với SQL migration, ứng dụng sẽ fail ngay lúc boot.
- **Quy tắc Append-Only:** Một khi file `V<n>__*.sql` đã commit/chạy, **tuyệt đối không sửa lại nội dung** (tránh lệch checksum Flyway). Mọi thay đổi đều tạo file mới `V<n+1>__*.sql`.

### 7.2. Quy ước đặt tên Migration & Bảng SQL
- File migration: `V1__enable_extensions.sql`, `V2__identity_auth.sql`, `V3__...sql`.
- Tên bảng & cột: `snake_case`, tên bảng số nhiều (`app_users`, `auth_sessions`, `products`).
- Khóa chính: `UUID PRIMARY KEY DEFAULT gen_random_uuid()`.
- Thời gian: luôn dùng `TIMESTAMPTZ` (timezone-aware, lưu UTC).
- Multi-tenant (nếu dự án là SaaS): Mọi bảng nghiệp vụ đều có cột `shop_id` (hoặc `tenant_id`) `NOT NULL REFERENCES ...` và đánh composite index bắt đầu bằng `(tenant_id, ...)`.

### 7.3. Local Infrastructure (`infra/docker/compose.yaml`)
```yaml
name: <project>-dev

services:
  postgres:
    image: postgres:17
    restart: unless-stopped
    environment:
      POSTGRES_DB: ${POSTGRES_DB:?POSTGRES_DB is required}
      POSTGRES_USER: ${POSTGRES_USER:?POSTGRES_USER is required}
      POSTGRES_PASSWORD: ${POSTGRES_PASSWORD:?POSTGRES_PASSWORD is required}
    ports:
      - "127.0.0.1:5433:5432"   # Bind localhost để tránh xung đột Postgres cài sẵn cổng 5432
    volumes:
      - postgres_data:/var/lib/postgresql/data
    healthcheck:
      test: [ "CMD-SHELL", "pg_isready -U $$POSTGRES_USER -d $$POSTGRES_DB" ]
      interval: 5s
      timeout: 3s
      retries: 10
      start_period: 10s

volumes:
  postgres_data:
```

---

## 8. Cấu hình Chuẩn (`application.yaml` & `pom.xml`)

### 8.1. Template `src/main/resources/application.yaml`
Mọi thông số nhạy cảm đều đọc qua biến môi trường `${ENV_VAR:default_dev_value}`:

```yaml
spring:
  application:
    name: <project>-backend

  jpa:
    hibernate:
      ddl-auto: validate

  datasource:
    url: ${DB_URL:jdbc:postgresql://localhost:5433/<project_db>}
    username: ${DB_USERNAME:<project>_app}
    password: ${DB_PASSWORD:<project>-local-db-2026}

  flyway:
    enabled: true
    locations: classpath:db/migration
    baseline-on-migrate: false

server:
  port: 8080

management:
  endpoints:
    web:
      exposure:
        include: health,info
  endpoint:
    health:
      show-details: never

app:
  security:
    jwt:
      secret: ${JWT_SECRET:replace-with-at-least-32-bytes-dev-secret-key-for-local-only}
      expiration-minutes: 15
      issuer: ${JWT_ISSUER:<project>-api}
      audience: ${JWT_AUDIENCE:<project>-web}
    session:
      idle-days: 7
      absolute-days: 30
    cookie:
      secure: ${COOKIE_SECURE:false}
    cors:
      allowed-origins: ${CORS_ALLOWED_ORIGINS:http://localhost:3000,http://127.0.0.1:3000,http://localhost:5173,http://127.0.0.1:5173}
    csrf:
      require-origin: ${AUTH_REQUIRE_ORIGIN:false}

springdoc:
  swagger-ui:
    path: /swagger
    operationsSorter: method
    tagsSorter: alpha
```

### 8.2. Danh sách Dependencies cốt lõi trong `pom.xml`
- **Parent:** `org.springframework.boot:spring-boot-starter-parent:4.1.1`
- **BOM:** `org.springframework.modulith:spring-modulith-bom:2.1.1`
- **Runtime:**
  - `spring-boot-starter-webmvc`
  - `spring-boot-starter-validation`
  - `spring-boot-starter-security`
  - `spring-boot-starter-data-jpa`
  - `spring-boot-starter-jdbc`
  - `spring-boot-starter-flyway` + `org.flywaydb:flyway-database-postgresql`
  - `org.postgresql:postgresql` (`runtime`)
  - `spring-modulith-starter-core`
  - `spring-boot-starter-actuator`
  - `io.jsonwebtoken:jjwt-api`, `jjwt-impl` (`runtime`), `jjwt-jackson` (`runtime`) `0.12.6`
  - `org.springdoc:springdoc-openapi-starter-webmvc-ui:2.8.5`
  - `spring-boot-devtools` (`runtime`, `optional`)
- **Test:**
  - `spring-boot-starter-webmvc-test`, `spring-boot-starter-validation-test`, `spring-boot-starter-actuator-test`
  - `spring-modulith-starter-test`
  - `org.testcontainers:testcontainers-postgresql`, `testcontainers-junit-jupiter`

---

## 9. Guardrail Tests (Kiểm thử Kiến trúc & Migration)

Hai bài test bắt buộc có ngay từ ngày đầu khởi tạo dự án mới:

### 9.1. `ArchitectureTest.java` — Khóa ranh giới Module
```java
package com.<project>;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ArchitectureTest {

    @Test
    void shouldVerifyModuleBoundaries() {
        var modules = ApplicationModules.of(<Project>Application.class);
        modules.verify(); // Fail nếu vi phạm internal/ hoặc circular dependency

        int count = 0;
        for (var module : modules) {
            count++;
        }
        assertEquals(/* số module hiện có */, count);
    }
}
```

### 9.2. `FlywayMigrationTest.java` — Kiểm chứng Migration trên PostgreSQL thật
- Sử dụng `@Testcontainers` + `PostgreSQLContainer("postgres:17")`.
- Kịch bản kiểm chứng 4 bước:
  1. Xác nhận DB trống (0 bảng).
  2. Chạy `flyway.migrate()` (với `cleanDisabled(true)`, `validateOnMigrate(true)`) → xác nhận số migration đã chạy thành công.
  3. Kiểm tra các bảng cốt lõi (`to_regclass('public.app_users') IS NOT NULL`), extension, constraint quan trọng đã tồn tại.
  4. Gọi `flyway.validate()` và chạy `flyway.migrate()` lần 2 → xác nhận `migrationsExecuted == 0` (idempotent).

---

## 10. Checklist Khởi tạo Dự án Mới (Bootstrap Guide)

Khi copy kiến trúc này sang một dự án mới, thực hiện lần lượt 8 bước:

1. **Khởi tạo Repo & Infra:**
   - Tạo `infra/docker/compose.yaml` + `.env.example`, đổi tên project/DB/port nếu cần.
   - Chạy `docker compose -f infra/docker/compose.yaml up -d` và đảm bảo PostgreSQL 17 `healthy`.
2. **Khởi tạo Maven Project (`backend/`):**
   - Copy `pom.xml` + Maven Wrapper (`.mvn/`, `mvnw`, `mvnw.cmd`).
   - Đổi `groupId` (`com.<project>`), `artifactId`, `name`.
3. **Tạo Entry Point & Cấu hình:**
   - Tạo `com.<project>.<Project>Application`.
   - Copy `application.yaml`, thay đổi `spring.application.name`, `DB_URL`, `JWT_ISSUER`, `JWT_AUDIENCE`, `JWT_SECRET`.
4. **Dựng Module `shared` (Open Module):**
   - Tạo `shared/package-info.java` (`Type.OPEN`).
   - Tạo bộ `exception/` (`AppException` + 5 subclass), `time/TimeConfig`, `money/MoneyUtils`, `internal/web/CorrelationIdFilter`, `internal/web/GlobalExceptionHandler`.
5. **Dựng Migration nền tảng (`V1`, `V2`):**
   - `V1__enable_extensions.sql` (VD: `pgcrypto` hoặc `btree_gist` nếu cần).
   - `V2__identity_auth.sql` (`app_users`, `auth_sessions`, `auth_refresh_tokens`).
6. **Dựng Module `identity` (Auth + Security + OpenAPI):**
   - Copy cấu trúc `identity/internal/{domain,application,infrastructure,security,web}`.
   - Cập nhật whitelist URL trong `SecurityConfig` và thông tin app trong `OpenApiConfig`.
   - (Tùy chọn) Giữ phần `Shop/Tenant` nếu dự án mới là SaaS multi-tenant, hoặc lược bỏ nếu là ứng dụng single-tenant.
7. **Cài Guardrail Tests & Verify lần đầu:**
   - Tạo `ArchitectureTest.java` (cập nhật đúng số lượng module ban đầu, VD: `2` cho `shared` + `identity`).
   - Tạo `FlywayMigrationTest.java`.
   - Chạy `./mvnw test` để đảm bảo cả kiến trúc module lẫn Flyway migration đều xanh.
8. **Thêm Module nghiệp vụ mới (lặp lại cho từng Domain):**
   - Tạo package `com.<project>.<domain>/` + `package-info.java` (`@ApplicationModule`).
   - Viết SQL migration `V<n>__<domain>.sql`.
   - Code theo đúng thứ tự 4 tầng: `domain` → `application/port/out` → `infrastructure/{entity,repository}` → `application/service` → `web/{dto,Controller}`.
   - Nếu module khác cần dùng chung enum/DTO/service của module này → đặt ở `<domain>/api/` (hoặc root package).
   - Cập nhật số module trong `ArchitectureTest` và chạy `./mvnw test`.
