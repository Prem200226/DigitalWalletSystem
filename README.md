# Wallet Management System

A secure RESTful wallet management system built with Spring Boot. It supports user registration and login, JWT authentication, role-based access, wallet creation, money deposits, wallet-to-wallet transfers, transaction history, idempotent operations, concurrency-safe transfers, and administrator reporting.

## 1. Project Overview

The system provides:

- JWT-based authentication and BCrypt password hashing
- One automatically created wallet for every registered user
- Add-money transactions
- Transfers between different users
- Duplicate and concurrent request protection
- Insufficient-balance validation
- Transaction rollback and atomic wallet updates
- User transaction history with pagination
- Administrator wallet and transaction reports
- Role-based access for `USER` and `ADMIN`
- H2 database support for local development and automated testing

## 2. Technologies Used

| Area | Technology |
|---|---|
| Language | Java 21 |
| Framework | Spring Boot 4.2.0 |
| Web | Spring MVC, Spring Validation |
| Security | Spring Security, JJWT 0.12.6 |
| Passwords | BCrypt via `BCryptPasswordEncoder` |
| Persistence | Spring Data JPA, Hibernate 7 |
| Database | H2 2.5.252 |
| Testing | JUnit 5, Mockito, Spring Boot Test, MockMvc |
| Coverage | JaCoCo 0.8.12 |
| Build | Maven Wrapper |
| API Testing | Postman |

## 3. Project Architecture

The application follows a layered architecture:

```text
HTTP Request
    ↓
Controller
    ↓
Service
    ↓
Repository
    ↓
JPA/Hibernate
    ↓
H2 Database
```

Supporting components include:

- JWT filter for bearer-token authentication
- Spring Security filter chain for route authorization
- Custom user details service for login and role loading
- DTO records for request and response validation
- JPA entities for persistence
- Global exception handling with JSON error responses
- `@Transactional` service boundaries for atomic operations

## 4. Package Structure

```text
src/main/java/com/example/walletsystem/
├── config/                 # Security configuration
├── controller/             # REST controllers
├── dto/
│   ├── auth/               # Authentication request/response DTOs
│   ├── wallet/             # Wallet request/response DTOs
│   └── admin/              # Administrator response DTOs
├── entity/                 # JPA entities
├── enums/                  # Role and transaction enums
├── exception/              # Domain exceptions and global handler
├── repository/             # Spring Data JPA repositories
├── security/               # JWT filter/service and user details
└── service/                # Business logic

src/test/java/com/example/walletsystem/
├── admin/                  # Administrator integration tests
├── controller/             # Auth REST integration tests
├── coverage/               # Security and entity branch tests
├── security/               # JWT integration tests
├── service/                # Auth, wallet, and transaction unit tests
└── wallet/                 # Wallet REST and concurrency integration tests

src/test/resources/
└── application.properties  # H2 test database and JWT test configuration
```

## 5. Database Design and Entity Relationships

### `users`

| Column | Constraints |
|---|---|
| `id` | Primary key, generated identity |
| `email` | Unique, required, maximum 254 characters |
| `password` | Required BCrypt password hash |
| `role` | Required enum: `USER` or `ADMIN` |

### `wallets`

| Column | Constraints |
|---|---|
| `id` | Primary key, generated identity |
| `user_id` | Required, unique foreign key to `users` |
| `balance` | Required decimal, scale 2, minimum zero |
| `version` | JPA optimistic-lock version |

### `transactions`

| Column | Constraints |
|---|---|
| `id` | Primary key, generated identity |
| `from_wallet_id` | Nullable foreign key |
| `to_wallet_id` | Nullable foreign key |
| `amount` | Required decimal, scale 2 |
| `type` | `ADD` or `TRANSFER` |
| `status` | `SUCCESS` or `FAILED` |
| `idempotency_key` | Required, unique, maximum 128 characters |
| `initiating_user_id` | Required foreign key to `users` |
| `created_at` | Required creation timestamp |

### Relationships

- `User 1 -- 1 Wallet`
- `Wallet 1 -- N Transaction` as source wallet
- `Wallet 1 -- N Transaction` as destination wallet
- `User 1 -- N Transaction` as initiating user

Database constraints enforce unique users, unique wallets per user, non-negative wallet balances, unique idempotency keys, and required transaction initiators.

## 6. API Endpoint Documentation

Base URL: `http://localhost:8080`

### Authentication

| Method | Endpoint | Authentication | Role | Description |
|---|---|---|---|---|
| `POST` | `/auth/register` | Public | — | Register user and create wallet |
| `POST` | `/auth/login` | Public | — | Authenticate and receive JWT |

### Wallet

| Method | Endpoint | Authentication | Role | Description |
|---|---|---|---|---|
| `POST` | `/wallet/add` | Bearer JWT | `USER` | Add money |
| `POST` | `/wallet/transfer` | Bearer JWT | `USER` | Transfer money |
| `GET` | `/wallet` | Bearer JWT | `USER` | Get authenticated user's wallet |
| `GET` | `/wallet/transactions?page=0&size=20` | Bearer JWT | `USER` | Paginated transaction history |

### Administration

| Method | Endpoint | Authentication | Role | Description |
|---|---|---|---|---|
| `GET` | `/admin/wallets?page=0&size=20` | Bearer JWT | `ADMIN` | Paginated wallets |
| `GET` | `/admin/transactions?page=0&size=20` | Bearer JWT | `ADMIN` | Paginated transactions |

Protected endpoints require:

```http
Authorization: Bearer <jwt-token>
```

Add-money and transfer requests require:

```http
Idempotency-Key: <unique-request-key>
```

## 7. Sample Request and Response JSON

### Register

Request:

```http
POST /auth/register
Content-Type: application/json
```

```json
{
  "email": "user@example.com",
  "password": "password123"
}
```

Response: `201 Created`

```json
{
  "token": "eyJ...",
  "tokenType": "Bearer",
  "userId": 1,
  "email": "user@example.com",
  "role": "USER"
}
```

### Login

```json
{
  "email": "user@example.com",
  "password": "password123"
}
```

### Add Money

```http
POST /wallet/add
Authorization: Bearer <token>
Idempotency-Key: add-2026-0001
Content-Type: application/json
```

```json
{
  "amount": 1000.00
}
```

Response:

```json
{
  "id": 1,
  "amount": 1000.00,
  "type": "ADD",
  "status": "SUCCESS",
  "idempotencyKey": "add-2026-0001",
  "createdAt": "2026-12-08T02:15:00Z"
}
```

### Transfer Money

```http
POST /wallet/transfer
Authorization: Bearer <sender-token>
Idempotency-Key: transfer-2026-0001
Content-Type: application/json
```

```json
{
  "receiverEmail": "receiver@example.com",
  "amount": 250.00
}
```

### Wallet

```json
{
  "id": 1,
  "balance": 750.00
}
```

### Paginated Transaction History

```json
{
  "content": [],
  "page": 0,
  "size": 20,
  "totalElements": 0,
  "totalPages": 0
}
```

### Validation Error

```json
{
  "timestamp": "2026-12-08T02:15:00Z",
  "status": 400,
  "error": "Bad Request",
  "message": "Request validation failed",
  "path": "/wallet/add",
  "validationErrors": {
    "amount": "Amount must be greater than zero"
  }
}
```

## 8. JWT Authentication Flow

1. The user sends credentials to `/auth/register` or `/auth/login`.
2. Login uses `AuthenticationManager` and `CustomUserDetailsService`.
3. A successful login produces a signed JWT containing:
   - Subject: normalized email
   - `userId` claim
   - `role` claim
   - Issued-at and expiration timestamps
4. The client sends `Authorization: Bearer <token>`.
5. `JwtAuthenticationFilter` parses the token and loads the current user's authorities.
6. Spring Security applies route and role authorization.

The local JWT secret must contain at least 32 bytes. If neither `JWT_SECRET` nor a valid test fallback is available, the application throws an explicit configuration error.

## 9. Password Hashing using BCrypt

- Registration hashes passwords using `BCryptPasswordEncoder`.
- Plain-text passwords are never stored or returned.
- Login delegates credential verification to Spring Security authentication.
- The encoded hash is stored in `users.password`.

Example behavior:

```text
Plain: password123
Stored: $2a$10$...bcrypt-generated-salt-and-hash...
Verification: password123 matches stored hash
Wrong password: authentication rejected
```

## 10. Idempotency Implementation and Database Constraints

For `POST /wallet/add` and `POST /wallet/transfer`, clients provide `Idempotency-Key`.

Behavior:

- Missing or blank key: `400 Bad Request`
- Same key and same payload: original result is replayed
- Same key and different payload: `409 Conflict`
- Concurrent duplicate requests: database unique constraint and locking prevent duplicate balance updates

The `transactions.idempotency_key` column is unique at the JPA and database levels. The service also checks existing transactions before and after locking, protecting against duplicate inserts and races.

The same idempotency key is scoped consistently by the initiated transaction/user for add-money operations and must describe the same complete transfer payload for transfers.

## 11. Concurrency Strategy and Database Locking

The implementation combines:

- Pessimistic write locks on sender and receiver wallets
- Consistent ordering of wallet IDs before locking
- A JPA `@Version` field on `Wallet`
- Database unique constraints for idempotency
- Database non-negative balance constraint
- Transactional service boundaries

Transfers obtain the sender and receiver wallets in a deterministic order, reducing deadlock risk. Two concurrent transfers cannot both apply inconsistent wallet modifications.

## 12. `@Transactional` Boundaries and Atomic Transfers

- `AuthService.register()` is transactional so user and wallet creation remain atomic.
- `WalletService.addMoney()` is transactional.
- `WalletService.transferMoney()` is transactional.
- Transfer balance debit and credit plus transaction insertion occur in one database transaction.
- Insufficient balance is validated before modifications.
- If saving the transaction or any database operation fails, Spring rolls back all wallet and transaction changes.
- Admin and read-history operations use `@Transactional(readOnly = true)`.

## 13. H2 Database Configuration

### Local file database

The default configuration uses a persistent local H2 database:

```ini
spring.datasource.url=jdbc:h2:file:./data/walletdb
spring.datasource.username=sa
spring.datasource.password=
spring.jpa.hibernate.ddl-auto=update
```

H2 console is enabled in the local profile:

```text
URL: http://localhost:8080/h2-console
JDBC URL: jdbc:h2:file:./data/walletdb
Username: sa
Password: (empty)
```

Set the required JWT secret:

```powershell
$env:JWT_SECRET="replace-with-a-secret-at-least-32-bytes"
```

Optionally override expiry:

```powershell
$env:JWT_EXPIRATION_MS="3600000"
```

### Test database

Tests use an in-memory H2 database:

```text
jdbc:h2:mem:wallet-test-db
DB_CLOSE_DELAY=-1
DB_CLOSE_ON_EXIT=FALSE
```

Schema is recreated for tests with `create-drop`.

## 14. Steps to Run the Application Locally

### Prerequisites

- JDK 21
- Maven, only if not using the included Maven Wrapper
- Postman, optional
- Git, optional

### Windows PowerShell

```powershell
cd "E:\CDAC\Projects\Spring Boot\JForce\Task1\WalletSystem"

$env:JWT_SECRET="replace-with-a-secret-at-least-32-bytes"
.\mvnw.cmd spring-boot:run
```

The application starts on:

```text
http://localhost:8080
```

To run the packaged JAR:

```powershell
.\mvnw.cmd clean package
java -jar target\WalletSystem-0.0.1-SNAPSHOT.jar
```

## 15. Steps to Run Automated Tests

Run the complete clean verification:

```powershell
.\mvnw.cmd clean verify
```

Run tests only:

```powershell
.\mvnw.cmd test
```

Run one test class:

```powershell
.\mvnw.cmd -Dtest=TransferIntegrationTests test
```

Test report locations:

```text
target/surefire-reports/
target/site/jacoco/index.html
target/jacoco.exec
```

## 16. JaCoCo Coverage Report Instructions

JaCoCo is configured in `pom.xml` with 80% minimum line and branch coverage.

1. Run:

   ```powershell
   .\mvnw.cmd clean verify
   ```

2. Open:

   ```text
   target/site/jacoco/index.html
   ```

3. Review package, class, method, line, and branch coverage.

The final executed verification result was:

- 56 tests
- 0 failures
- 0 errors
- 92.77% line coverage
- 80.43% branch coverage
- 84.25% method coverage
- 92.35% instruction coverage
- JaCoCo coverage checks passed

## 17. Postman Testing Instructions

### Setup

1. Create a collection named `Wallet Management System`.
2. Add an environment variable:
   - `baseUrl` = `http://localhost:8080`
3. Add an environment variable:
   - `token`

### Register

1. Create `POST {{baseUrl}}/auth/register`.
2. Set JSON body with email and password.
3. Copy `token` from the response.
4. Set `{{token}}` in the environment.

### Login

1. Create `POST {{baseUrl}}/auth/login`.
2. Send valid or invalid credentials and confirm expected status.

### Protected Wallet Requests

Set for every wallet request:

```text
Authorization: Bearer {{token}}
```

For add and transfer requests, add a unique header:

```text
Idempotency-Key: add-postman-001
```

Repeat the exact request twice to verify idempotency. Change the amount while retaining the key to verify a conflict.

### Admin Requests

1. Register or configure a user with role `ADMIN`.
2. Login as that administrator.
3. Set the returned admin token.
4. Test:
   - `GET /admin/wallets`
   - `GET /admin/transactions`
5. Confirm a normal `USER` token receives `403 Forbidden`.

## Complete API Testing Checklist

### Authentication

- [ ] Register creates `201` response
- [ ] Password is stored BCrypt encoded
- [ ] Duplicate registration returns `409 Conflict`
- [ ] Registration creates wallet with zero balance
- [ ] Login with valid credentials returns JWT
- [ ] Login with invalid password returns `401 Unauthorized`
- [ ] Email is normalized to lowercase
- [ ] Email and password validation errors return `400`

### JWT Security

- [ ] Protected endpoint without JWT returns `401`
- [ ] Invalid JWT returns `401`
- [ ] Valid JWT reaches permitted user route
- [ ] Expired JWT is rejected
- [ ] User cannot access `/admin/**`
- [ ] Admin cannot access `/wallet/**`
- [ ] Admin can access paginated admin endpoints

### Add Money

- [ ] Valid add returns `200`
- [ ] Wallet balance increases correctly
- [ ] Transaction is recorded
- [ ] Missing idempotency key returns `400`
- [ ] Zero or negative amount returns `400`
- [ ] Duplicate same-key/same-payload returns original transaction
- [ ] Duplicate same-key/different-payload returns `409`
- [ ] Concurrent duplicate requests create one transaction

### Transfer

- [ ] Valid transfer debits sender
- [ ] Valid transfer credits receiver
- [ ] Total wallet money remains conserved
- [ ] Transfer to missing user returns `404`
- [ ] Transfer to self returns `409`
- [ ] Insufficient balance returns `400`
- [ ] Insufficient balance does not create transaction
- [ ] Concurrent same-wallet transfers are serialized
- [ ] Duplicate transfer key and payload return original result
- [ ] Changed payload under reused key returns `409`

### History and Pagination

- [ ] Authenticated wallet balance is returned
- [ ] User sees only wallet-related transactions
- [ ] Another user's history is restricted
- [ ] `page` and `size` return expected values
- [ ] History is sorted newest first
- [ ] Invalid or out-of-range page handling is observed

### Admin

- [ ] Admin retrieves paginated wallets
- [ ] Admin retrieves paginated transactions
- [ ] Admin response excludes user passwords
- [ ] User receives `403` on admin endpoints
- [ ] Unauthenticated admin request receives `401`

### Automated Testing

- [ ] `mvnw clean verify` passes
- [ ] 56 tests pass in the verified build
- [ ] JaCoCo branch coverage is at least 80%
- [ ] JaCoCo line coverage is at least 80%

## GitHub Upload Instructions

### Initialize and Commit

```powershell
cd "E:\CDAC\Projects\Spring Boot\JForce\Task1\WalletSystem"
git init
git add .
git commit -m "Complete Wallet Management System with tests"
```

Create a repository on GitHub, then run:

```powershell
git branch -M main
git remote add origin https://github.com/<username>/<repository>.git
git push -u origin main
```

### Recommended Repository Files

- `README.md`
- `pom.xml`
- `.gitignore`
- `src/`
- Any Postman collection and environment files

Do not upload:

- Local JWT secrets
- IDE-generated metadata
- Maven `target/` build output
- Local H2 database files under `data/`

Recommended `.gitignore` entries:

```gitignore
HELP.md
target/
data/
.idea/
.vscode/
*.iml
*.log
.env
```

## Five-Minute Presentation Script

### 0:00–0:40 — Introduction

"Good morning. My project is a Wallet Management System developed using Spring Boot and Java 21. The application provides secure authentication, individual wallets, deposits, transfers, transaction history, role-based admin access, and concurrency-safe operations."

### 0:40–1:20 — Architecture and Stack

"The project follows a layered architecture: REST controllers receive requests, services implement business rules, repositories access H2 through JPA, and Hibernate manages persistence. I used Spring Security for authorization, JJWT for signed tokens, and BCrypt for password protection."

### 1:20–2:00 — Authentication and Security

"Public registration and login endpoints return JWT bearer tokens. Protected wallet endpoints require authentication, while admin endpoints require the ADMIN role. Passwords are encoded and verified using BCrypt rather than stored as plain text."

### 2:00–2:55 — Wallet Operations

"Registration creates a one-to-one wallet for the user. Add-money validates the amount and idempotency key, updates the balance, and creates a transaction. Transfers validate the receiver and balance, then debit the sender and credit the receiver in the same transaction."

### 2:55–3:35 — Concurrency and Idempotency

"The system uses unique idempotency keys and database constraints to replay duplicates safely. Transfers lock both wallets in a consistent order and use pessimistic locking. Insufficient balance, duplicate payload conflicts, and database constraint violations are handled explicitly."

### 3:35–4:10 — Testing

"The test suite uses JUnit 5 and Mockito for service unit tests. Spring Boot Test and MockMvc cover REST APIs, JWT, role authorization, and H2 integration. It includes duplicate concurrent requests, concurrent transfers, rollback behavior, pagination, and cross-user restrictions."

### 4:10–4:40 — Build and Coverage

"The project uses Maven Wrapper and JaCoCo. The final clean verification ran 56 tests with zero failures or errors. Actual line coverage is 92.77%, and branch coverage is 80.43%, both above the configured 80% thresholds."

### 4:40–5:00 — Demonstration and Closing

"The live demonstration shows registration, login, wallet retrieval, add-money, transfer, history pagination, insufficient balance, idempotency, and admin access. The final project is ready for local execution and GitHub submission."

## Final Requirement-by-Requirement Assignment Compliance Checklist

| Requirement | Implementation | Verification |
|---|---|---|
| Java/Spring Boot wallet application | Spring Boot 4.2.0 application with controllers, services, repositories | Verified by application build |
| User registration and login | Auth controller and AuthService | Auth integration and unit tests pass |
| BCrypt password hashing | BCryptPasswordEncoder registration flow | Password hashing tests pass |
| JWT authentication | JJWT token generation and JWT filter | JWT integration tests pass |
| Role-based authorization | `USER` and `ADMIN` security rules | Role integration tests pass |
| Wallet creation | Wallet created during registration | Integration test passes |
| Add money | Wallet add-money service/controller | Integration tests pass |
| Wallet transfer | Sender debit and receiver credit | Integration and unit tests pass |
| Insufficient balance | Service validation and exception handling | Integration tests pass |
| Idempotency | Idempotency header, payload checks, unique constraint | Duplicate and conflict tests pass |
| Duplicate concurrent request protection | Locking plus unique database key | Concurrent integration tests pass |
| Concurrent wallet transfer protection | Pessimistic locks and consistent ordering | Concurrent transfer tests pass |
| Transaction rollback | Transactional service boundaries and exception handling | Insufficient-balance and conflict tests pass |
| Pagination | Pageable wallet history and admin results | Pagination integration tests pass |
| Cross-user access restriction | Authentication-scoped wallet/history queries | Integration tests pass |
| REST API testing | MockMvc | REST integration tests pass |
| Unit testing | JUnit 5 and Mockito | Auth, wallet, and transaction unit tests pass |
| H2 testing | In-memory H2 test database | Test configuration and integration suite pass |
| JaCoCo coverage | Maven report and 80% threshold | Line 92.77%, branch 80.43% |
| Maven clean verification | Maven Wrapper clean verify | 56 tests pass, BUILD SUCCESS |
| Submission documentation | This README | Present |

## Reference Paths

- JaCoCo HTML report: `target/site/jacoco/index.html`
- Maven Surefire reports: `target/surefire-reports/`
- Main application: `src/main/java/com/example/walletsystem/WalletSystemApplication.java`
- Security rules: `src/main/java/com/example/walletsystem/config/SecurityConfig.java`
- Wallet business logic: `src/main/java/com/example/walletsystem/service/WalletService.java`