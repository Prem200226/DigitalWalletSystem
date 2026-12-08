# Digital Wallet Management System — How to Test

This document describes the APIs and behavior implemented in the existing Spring Boot project. It does not assume any endpoint or field that is not present in the source code.

## 1. Project Overview

### 1.1 Purpose

The Digital Wallet Management System provides:

- User registration and login.
- JWT-based authentication.
- Role-based authorization for `USER` and `ADMIN` users.
- One automatically assigned wallet per registered user.
- Wallet balance retrieval.
- Money addition to a user's own wallet.
- Transfers between different users.
- Transaction history for an authenticated user.
- Paginated wallet and transaction views for administrators.

Registration currently creates users with the `USER` role. The source code does not implement an API for creating an `ADMIN` account or changing a user's role.

### 1.2 Technologies

- Java 21
- Spring Boot 4.2.0
- Spring Web MVC
- Spring Data JPA and Hibernate
- Spring Security
- JJWT 0.12.6
- H2 file-based database
- Bean Validation
- Maven
- Postman

### 1.3 Architecture

The application follows a Controller → Service → Repository → JPA/Hibernate → H2 Database flow:

```text
Postman
  → Controller
  → Service
  → Repository
  → H2 Database
  → Response DTO or ApiError
```

Important packages:

```text
controller/  REST endpoints
service/     business rules and transactions
repository/  Spring Data JPA database operations
dto/         request and response structures
entity/      JPA database entities
enums/       USER/ADMIN, ADD/TRANSFER, SUCCESS/FAILED
security/    JWT generation, JWT filtering, user-details loading
config/      Spring Security configuration
exception/   centralized API error handling
```

### 1.4 Security and JWT

- Passwords are encoded with BCrypt.
- Login uses Spring's `AuthenticationManager` and the custom `UserDetailsService`.
- The login and registration responses contain a JWT.
- The JWT filter reads `Authorization: Bearer <token>` for protected requests.
- The JWT contains the email subject, `userId`, and `role` claims.
- Protected requests use stateless Spring Security.
- `401 Unauthorized` means authentication failed or the JWT is absent/invalid.
- `403 Forbidden` means authentication succeeded but the role is not authorized.

## 2. Application Workflow

### 2.1 Registration

1. Post an email and password to `/auth/register`.
2. The email is trimmed and converted to lowercase.
3. The service checks whether the email is already registered.
4. Spring encodes the password with BCrypt.
5. A `User` is saved with role `USER`.
6. A `Wallet` is created with a starting balance of `0.00` and linked to the user.
7. A JWT is generated and returned with the user details.

### 2.2 Login

1. Post email and password to `/auth/login`.
2. Spring authenticates the normalized email and password.
3. The user is loaded from the database.
4. A JWT is generated and returned.

### 2.3 Wallet and Transactions

- `GET /wallet` uses the email from the authenticated JWT and retrieves that user's wallet.
- `POST /wallet/add` adds money only to the authenticated user's wallet.
- `POST /wallet/transfer` subtracts money from the authenticated sender and adds it to the specified receiver.
- A sender cannot transfer to themselves.
- The transfer amount must be greater than zero and less than or equal to the sender's available balance.
- `GET /wallet/transactions` returns transactions where the authenticated wallet is the sender or receiver.
- The add-money and transfer APIs require an `Idempotency-Key` header.
- Reusing an idempotency key replay protection is implemented.

### 2.4 Controller-to-database flow

- Controllers validate request bodies with `@Valid`.
- Services perform business rules and mark database operations transactional where required.
- Repositories execute JPA queries and pessimistic locking for money operations.
- Entities map to the `users`, `wallets`, and `transactions` tables.
- `GlobalExceptionHandler` converts exceptions into JSON `ApiError` responses.

### 2.5 Implemented and not implemented

Implemented:

- Registration and login.
- Automatic wallet creation.
- JWT authentication.
- Balance retrieval.
- Add money.
- Transfer money.
- Wallet transaction history.
- Admin wallet and transaction lists.
- Pagination.
- Idempotency keys.

Not implemented in the controllers:

- Logout or token revocation.
- Refresh tokens.
- Password reset or change password.
- Email verification.
- User profile update or deletion.
- Public admin registration.
- A direct endpoint to create another wallet.
- A direct endpoint to retrieve a wallet by arbitrary wallet ID.
- A direct endpoint to retrieve another user's transaction details.

## 3. Before Testing in Postman

### 3.1 Start the application

Because the project uses Java 21 and Spring Boot 4.2.0, set Maven/your shell to Java 21 if needed.

From the project root:

```powershell
Set-Location "E:\CDAC\Projects\Spring Boot\JForce\Task1\WalletSystem"
$env:JWT_SECRET="<your-configured-JWT-secret>"
.\mvnw.cmd spring-boot:run
```

Alternatively, build and run the JAR:

```powershell
.\mvnw.cmd "-Dmaven.test.skip=true" package
java -jar .\target\WalletSystem-0.0.1-SNAPSHOT.jar
```

Do not run the application twice. The file-based H2 database permits only one application process to own the file database at a time.

Wait until Tomcat reports port `8080` and the application reports a started state.

### 3.2 Base URL

```text
http://localhost:8080
```

No context path or alternate server port is configured in the inspected properties.

### 3.3 Install and open Postman

1. Download Postman for Windows.
2. Open Postman.
3. Sign in or use it locally.
4. Create a new collection named `Digital Wallet Management System`.

### 3.4 Create a Postman environment

Create an environment and add:

| Variable | Initial value | Purpose |
|---|---|---|
| `baseUrl` | `http://localhost:8080` | API host |
| `token` | blank | JWT returned by registration or login |
| `userEmail` | a test email | Optional reused test value |
| `receiverEmail` | another test email | Transfer recipient |
| `idempotencyKey` | blank | Required for add and transfer |

Select the environment before testing.

### 3.5 Save the JWT

After registration or login, copy `response.token` and set the `token` environment variable manually. The project does not require a Postman script for authentication.

For protected requests:

- Authorization type: **Bearer Token**
- Token: `{{token}}`

This produces:

```http
Authorization: Bearer <JWT>
```

For JSON requests:

```text
Content-Type: application/json
Accept: application/json
```

## 4. Complete API Endpoint Documentation

### 4.1 Welcome Endpoint

#### Purpose

Confirms that the application is running.

- Method: `GET`
- URL: `{{baseUrl}}/`
- Authentication: No
- Role: None
- Headers: None required
- Path/query parameters: None
- Body: None
- Success status: `200 OK`
- Response:

```text
Welcome to Digital Wallet Management System. Application is running successfully.
```

Postman steps:

1. Create a GET request.
2. Enter `{{baseUrl}}/`.
3. Send.
4. Confirm the welcome text.

This endpoint was added to the existing project and is explicitly permitted in Spring Security.

### 4.2 Register User

- Controller: `AuthController`
- Method: `POST`
- URL: `{{baseUrl}}/auth/register`
- Authentication: No
- Role: No role required
- Required headers:

```text
Content-Type: application/json
Accept: application/json
```

Request body:

```json
{
  "email": "user1@example.com",
  "password": "password123"
}
```

Validation:

- `email` is required.
- `email` must match an email format.
- `email` cannot exceed 254 characters.
- `password` is required.
- `password` must contain 8–72 characters.
- Email is trimmed and converted to lowercase.

Success status: `201 Created`

Success response:

```json
{
  "token": "<JWT>",
  "tokenType": "Bearer",
  "userId": 1,
  "email": "user1@example.com",
  "role": "USER"
}
```

Business behavior:

- A wallet is created automatically.
- Initial wallet balance is `0.00`.
- The JWT is immediately usable, but registration can also be followed by login.

Postman steps:

1. Create a POST request.
2. Enter `{{baseUrl}}/auth/register`.
3. Set JSON headers.
4. Enter the body in raw JSON.
5. Send.
6. Copy `token` into the `token` environment variable.
7. Copy `userId` and `email` for later testing.

Possible errors:

- `400 Bad Request` — missing, invalid, or too-long fields.
- `409 Conflict` — email already registered.
- `500 Internal Server Error` — unexpected server/database failure.

### 4.3 Login

- Controller: `AuthController`
- Method: `POST`
- URL: `{{baseUrl}}/auth/login`
- Authentication: No
- Role: No role required
- Headers: JSON headers

Request body:

```json
{
  "email": "user1@example.com",
  "password": "password123"
}
```

Validation:

- `email` is required and must be valid.
- `password` is required and cannot exceed 72 characters.
- Login does not use a registration-only minimum password check.
- Email is trimmed and converted to lowercase.

Success status: `200 OK`

Success response:

```json
{
  "token": "<JWT>",
  "tokenType": "Bearer",
  "userId": 1,
  "email": "user1@example.com",
  "role": "USER"
}
```

Postman steps:

1. Create a POST request.
2. Enter `{{baseUrl}}/auth/login`.
3. Set JSON headers.
4. Enter the same credentials used during registration.
5. Send.
6. Save `response.token` as the `token` environment variable.

Possible errors:

- `400 Bad Request` — malformed JSON or validation failure.
- `401 Unauthorized` — invalid email or password.

### 4.4 Get Authenticated Wallet

- Controller: `WalletController`
- Method: `GET`
- URL: `{{baseUrl}}/wallet`
- Authentication: Required
- Role: `USER`
- Headers:

```text
Authorization: Bearer {{token}}
Accept: application/json
```

Path/query parameters: None

Body: None

Success status: `200 OK`

Success response:

```json
{
  "id": 1,
  "balance": 0.00
}
```

Postman steps:

1. Create a GET request.
2. Enter `{{baseUrl}}/wallet`.
3. Select Authorization → Bearer Token.
4. Set Token to `{{token}}`.
5. Send.

Rules:

- The wallet belongs to the email extracted by the JWT filter.
- You cannot request another user's wallet through this endpoint.
- The wallet should already exist after registration.

Possible errors:

- `401 Unauthorized` — no JWT or invalid JWT.
- `403 Forbidden` — authenticated account does not have `USER` role.
- `404 Not Found` — user or wallet is missing.

### 4.5 Add Money

- Controller: `WalletController`
- Method: `POST`
- URL: `{{baseUrl}}/wallet/add`
- Authentication: Required
- Role: `USER`
- Required headers:

```text
Authorization: Bearer {{token}}
Idempotency-Key: add-user1-001
Content-Type: application/json
Accept: application/json
```

Body:

```json
{
  "amount": 1000.00
}
```

Validation and rules:

- `amount` is required.
- `amount` must be greater than zero.
- `Idempotency-Key` is required and cannot be blank.
- The amount is stored with two decimal places.
- This adds money to the JWT-authenticated user's wallet.

Success status: `200 OK`

Success response:

```json
{
  "id": 1,
  "amount": 1000.00,
  "type": "ADD",
  "status": "SUCCESS",
  "idempotencyKey": "add-user1-001",
  "createdAt": "2026-12-08T10:15:30Z"
}
```

Postman steps:

1. Register and log in as `user1`.
2. Set the Bearer token.
3. Create a POST request.
4. Enter `{{baseUrl}}/wallet/add`.
5. Add `Authorization` and `Idempotency-Key` headers.
6. Send JSON with a positive amount.
7. Call `GET /wallet` again to confirm the balance.

Idempotency behavior:

- Send the same key and same amount again: the original transaction is replayed.
- Send the same key with a different amount: `409 Conflict`.
- For a new operation, use a unique idempotency key.

Possible errors:

- `400 Bad Request` — missing amount/key or amount is zero or negative.
- `401 Unauthorized` — no valid JWT.
- `403 Forbidden` — wrong role.
- `404 Not Found` — user or wallet missing.
- `409 Conflict` — key reused with a different payload or database conflict.
- `409 Conflict` — concurrent state changed or wallet locked.
- `500 Internal Server Error` — unexpected failure.

### 4.6 Transfer Money

- Controller: `WalletController`
- Method: `POST`
- URL: `{{baseUrl}}/wallet/transfer`
- Authentication: Required
- Role: `USER`
- Required headers:

```text
Authorization: Bearer {{token}}
Idempotency-Key: transfer-user1-001
Content-Type: application/json
Accept: application/json
```

Body:

```json
{
  "receiverEmail": "user2@example.com",
  "amount": 250.00
}
```

Validation and rules:

- `receiverEmail` is required and must be valid.
- `amount` is required and greater than zero.
- `Idempotency-Key` is required and cannot be blank.
- Receiver email is trimmed and converted to lowercase.
- Sender and receiver must be different users.
- Sender must have enough balance.
- Sender and receiver wallet balances are updated transactionally.
- The amount is stored with two decimal places.

Success status: `200 OK`

Success response:

```json
{
  "id": 2,
  "amount": 250.00,
  "type": "TRANSFER",
  "status": "SUCCESS",
  "idempotencyKey": "transfer-user1-001",
  "createdAt": "2026-12-08T10:20:30Z"
}
```

Postman prerequisite:

1. Register `user1` and save its JWT.
2. Add enough balance to `user1`.
3. Register `user2` and save its email.
4. Use `user1`'s JWT for the transfer.

Postman steps:

1. Create a POST request.
2. Enter `{{baseUrl}}/wallet/transfer`.
3. Set Bearer Token to `user1`'s token.
4. Set a unique `Idempotency-Key`.
5. Send the receiver email and positive amount.
6. Call `/wallet` as `user1` and `/wallet` as `user2` to verify balances.

Idempotency behavior:

- Reusing the same key with the same transfer returns the original transaction.
- Reusing it with a different amount or recipient returns `409 Conflict`.

Possible errors:

- `400 Bad Request` — missing fields/key or invalid amount.
- `400 Bad Request` — insufficient balance.
- `401 Unauthorized` — no valid JWT.
- `403 Forbidden` — wrong role.
- `404 Not Found` — receiver or wallet not found.
- `409 Conflict` — sender/receiver same, idempotency conflict, concurrent lock issue.
- `500 Internal Server Error` — unexpected failure.

### 4.7 Transaction History

- Controller: `WalletController`
- Method: `GET`
- URL: `{{baseUrl}}/wallet/transactions`
- Authentication: Required
- Role: `USER`
- Required headers:

```text
Authorization: Bearer {{token}}
Accept: application/json
```

Query parameters:

| Parameter | Example | Default | Purpose |
|---|---|---|---|
| `page` | `0` | `0` | Page number |
| `size` | `20` | `20` | Transactions per page |
| `sort` | `createdAt,desc` | `createdAt,desc` | Overrides or adds sorting |

The controller also forces descending `createdAt` in its service.

Success status: `200 OK`

Success response:

```json
{
  "content": [
    {
      "id": 2,
      "amount": 250.00,
      "type": "TRANSFER",
      "status": "SUCCESS",
      "idempotencyKey": "transfer-user1-001",
      "createdAt": "2026-12-08T10:20:30Z"
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "totalPages": 1
}
```

Postman steps:

1. Create a GET request.
2. Enter `{{baseUrl}}/wallet/transactions?page=0&size=20&sort=createdAt,desc`.
3. Set Bearer Token.
4. Send.

The service includes transactions where the authenticated wallet is the sender or receiver.

Possible errors:

- `401 Unauthorized` — no valid JWT.
- `403 Forbidden` — wrong role.
- `404 Not Found` — user or wallet missing.

### 4.8 Admin: List Wallets

- Controller: `AdminController`
- Method: `GET`
- URL: `{{baseUrl}}/admin/wallets`
- Authentication: Required
- Role: `ADMIN`
- Headers:

```text
Authorization: Bearer {{token}}
Accept: application/json
```

Query parameters:

| Parameter | Example | Default | Purpose |
|---|---|---|---|
| `page` | `0` | `0` | Page number |
| `size` | `20` | `20` | Wallets per page |
| `sort` | `id,asc` | `id,asc` | Wallet sorting |

The service forces ascending `id` sorting.

Success status: `200 OK`

Success response:

```json
{
  "content": [
    {
      "walletId": 1,
      "userId": 1,
      "email": "user1@example.com",
      "role": "USER",
      "balance": 750.00
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "totalPages": 1
}
```

Postman steps:

1. Obtain a JWT for a user with role `ADMIN`.
2. The source code provides no public API to create or promote an administrator.
3. Set Authorization → Bearer Token.
4. Request `{{baseUrl}}/admin/wallets?page=0&size=20&sort=id,asc`.

Possible errors:

- `401 Unauthorized` — no valid JWT.
- `403 Forbidden` — token belongs to a `USER`.

### 4.9 Admin: List Transactions

- Controller: `AdminController`
- Method: `GET`
- URL: `{{baseUrl}}/admin/transactions`
- Authentication: Required
- Role: `ADMIN`
- Headers:

```text
Authorization: Bearer {{token}}
Accept: application/json
```

Query parameters:

| Parameter | Example | Default | Purpose |
|---|---|---|---|
| `page` | `0` | `0` | Page number |
| `size` | `20` | `20` | Transactions per page |
| `sort` | `createdAt,desc` | `createdAt,desc` | Sorting |

The service forces descending `createdAt` sorting.

Success status: `200 OK`

Success response:

```json
{
  "content": [
    {
      "id": 2,
      "fromWalletId": 1,
      "toWalletId": 2,
      "initiatingUserId": 1,
      "initiatingUserEmail": "user1@example.com",
      "amount": 250.00,
      "type": "TRANSFER",
      "status": "SUCCESS",
      "idempotencyKey": "transfer-user1-001",
      "createdAt": "2026-12-08T10:20:30Z"
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "totalPages": 1
}
```

For an add transaction, `fromWalletId` and `toWalletId` behavior comes from `AdminTransactionResponse`: `toWalletId` is used for the wallet in the transaction constructor, while `fromWalletId` is null.

Postman steps:

1. Obtain an `ADMIN` token through an account already configured in the database or existing test setup.
2. Set Authorization → Bearer Token.
3. Request `{{baseUrl}}/admin/transactions?page=0&size=20&sort=createdAt,desc`.

Possible errors:

- `401 Unauthorized` — no valid JWT.
- `403 Forbidden` — wrong role.

### 4.10 H2 Console

The H2 Console is a browser tool, not a REST API.

- URL: `{{baseUrl}}/h2-console`
- Authentication: Permit-all in Spring Security.
- CSRF: H2 Console paths are ignored.
- Frame mode: `SAMEORIGIN`.

Important: The inspected `pom.xml` does not currently include the Spring Boot 4 H2 Console support module. If `/h2-console` returns a no-static-resource warning or 404, add the support dependency documented for Spring Boot 4 and rebuild. Do not treat this as a JWT failure when the page itself is missing.

## 5. Complete Testing Sequence

### 5.1 Test public endpoints

1. Open `http://localhost:8080/` in Chrome.
2. Confirm the welcome message.
3. Continue to registration.

### 5.2 Register User 1

1. POST `/auth/register` with `user1@example.com`.
2. Confirm `201`.
3. Save the JWT to `{{token}}`.
4. Note `userId` and wallet ID returned later by `GET /wallet`.

### 5.3 Log in User 1

1. POST `/auth/login`.
2. Confirm `200`.
3. Replace `{{token}}` with the new token.

### 5.4 Retrieve User 1 wallet

1. GET `/wallet` with the User 1 token.
2. Confirm balance is `0.00`.
3. Save `id` as the wallet ID only as a local reference.

### 5.5 Add money

1. POST `/wallet/add` with a unique idempotency key.
2. Example amount: `1000.00`.
3. Confirm `200` and transaction type `ADD`.
4. GET `/wallet` and confirm `1000.00`.

### 5.6 Register User 2

1. Register `user2@example.com` in a separate request.
2. Keep User 2 credentials for login.
3. Get User 2 wallet with User 2 token and confirm initial `0.00`.

### 5.7 Transfer money

1. Set `{{token}}` to User 1 token.
2. POST `/wallet/transfer` with User 2 email and a unique key.
3. Example: `250.00`.
4. Check User 1 wallet; expected balance is `750.00`.
5. Change token to User 2 token.
6. Check User 2 wallet; expected balance is `250.00`.

### 5.8 Check transaction history

1. As User 1, GET `/wallet/transactions`.
2. Confirm the add and transfer transactions are present.
3. As User 2, GET `/wallet/transactions`.
4. Confirm the transfer is visible as the recipient.

### 5.9 Test admin endpoints only if an ADMIN exists

1. Obtain or configure an existing `ADMIN` token.
2. GET `/admin/wallets`.
3. GET `/admin/transactions`.
4. Confirm pages and total values.

There is no project-provided registration, login, or database seeding endpoint that explicitly creates an administrator.

## 6. Negative Testing and Security Testing

### 6.1 Missing registration fields

POST `/auth/register`:

```json
{}
```

Expected `400 Bad Request` with `validationErrors` containing:

- `email`: Email is required
- `password`: Password is required

### 6.2 Invalid registration email

```json
{
  "email": "not-an-email",
  "password": "password123"
}
```

Expected `400` for invalid email.

### 6.3 Short registration password

```json
{
  "email": "short@example.com",
  "password": "123"
}
```

Expected `400` because the password requires at least 8 characters.

### 6.4 Duplicate registration

Register the same email twice.

Expected `409 Conflict`:

```json
{
  "timestamp": "<timestamp>",
  "status": 409,
  "error": "Conflict",
  "message": "Email is already registered",
  "path": "/auth/register",
  "validationErrors": {}
}
```

### 6.5 Invalid login

```json
{
  "email": "user1@example.com",
  "password": "wrong-password"
}
```

Expected `401 Unauthorized`:

```json
{
  "timestamp": "<timestamp>",
  "status": 401,
  "error": "Unauthorized",
  "message": "Invalid email or password",
  "path": "/auth/login",
  "validationErrors": {}
}
```

### 6.6 Protected API without JWT

Send `GET /wallet` with no Authorization header.

Expected `401 Unauthorized` with:

```json
{
  "status": 401,
  "error": "Unauthorized",
  "message": "Authentication required or JWT is invalid"
}
```

### 6.7 Invalid JWT

Send:

```http
Authorization: Bearer invalid-token
```

to `GET /wallet`.

The JWT filter clears the authentication context. Spring Security then rejects the request with `401`.

### 6.8 Wrong role

Use a normal `USER` token on:

- `GET /admin/wallets`
- `GET /admin/transactions`

Expected `403 Forbidden`.

### 6.9 Missing idempotency key

POST `/wallet/add` with no `Idempotency-Key` header.

Expected `400 Bad Request`:

```json
{
  "message": "Idempotency-Key header is required"
}
```

### 6.10 Invalid add amount

```json
{
  "amount": 0
}
```

Expected `400 Bad Request` with validation or `Amount must be greater than zero`.

### 6.11 Insufficient balance

With a wallet balance of `100.00`, transfer `500.00`.

Expected `400 Bad Request`:

```json
{
  "message": "Insufficient balance in the wallet"
}
```

### 6.12 Invalid recipient

Transfer to an email that is not registered.

Expected `404 Not Found`:

```json
{
  "message": "Receiver not found"
}
```

### 6.13 Sender and receiver are the same

Transfer to your own email.

Expected `409 Conflict`:

```json
{
  "message": "Sender and receiver must be different users"
}
```

### 6.14 Reused idempotency key with different payload

Use an existing key once. Repeat add with the same key and different amount.

Expected `409 Conflict`:

```json
{
  "message": "Idempotency key was reused with a different payload"
}
```

For transfer, a different recipient or amount is also rejected as a conflict.

### 6.15 Malformed JSON

Send invalid JSON or a non-numeric amount.

Expected `400 Bad Request`:

```json
{
  "message": "Malformed JSON request body or invalid amount"
}
```

### 6.16 Concurrent wallet operation

The application handles locking/concurrency with `409` responses:

- Optimistic lock: wallet state changed concurrently; retry.
- Pessimistic lock: wallet is temporarily locked; retry.

These are supported in `GlobalExceptionHandler`; deterministic reproduction is difficult unless concurrent requests are sent.

## 7. Postman Collection Organization

Create this folder structure:

```text
Digital Wallet Management System
├── 01 Public
│   └── Welcome
├── 02 Authentication
│   ├── Register User 1
│   ├── Login User 1
│   ├── Register User 2
│   └── Login User 2
├── 03 Wallet
│   ├── Get My Wallet
│   ├── Add Money
│   ├── Transfer Money
│   └── Transaction History
├── 04 Admin
│   ├── List All Wallets
│   └── List All Transactions
└── 05 Negative Tests
    ├── Missing Fields
    ├── Duplicate Registration
    ├── Invalid Login
    ├── No JWT
    ├── Invalid JWT
    ├── Wrong Role
    ├── Missing Idempotency Key
    ├── Invalid Amount
    ├── Insufficient Balance
    └── Invalid Recipient
```

For every request:

1. Add it to the correct folder.
2. Set `{{baseUrl}}` in the URL.
3. Add JSON headers where a body is used.
4. Add the Bearer token to protected requests.
5. Save the request with a clear name.

Example protected URL:

```text
{{baseUrl}}/wallet/transactions?page=0&size=20
```

Example token configuration:

```text
Authorization → Bearer Token → {{token}}
```

## 8. Database Verification

### 8.1 H2 configuration

The application uses a file-based H2 database:

```text
Database location: ./data/walletdb
JDBC URL: jdbc:h2:file:./data/walletdb
Database name: WALLETDB
Schema: PUBLIC
Username: sa
Password: use the locally configured database password; never commit or publish it
```

The project configuration uses Hibernate `ddl-auto=update`.

### 8.2 Open H2 Console

1. Start the application.
2. Open `http://localhost:8080/h2-console`.
3. Use the configured driver `org.h2.Driver`.
4. Enter the JDBC URL and username.
5. Enter the local database password.
6. Click Connect.

The H2 Console can be unavailable until the Spring Boot 4 H2 Console support module is added to the project. The Spring Security rules permit the console path, but the console servlet must be registered.

### 8.3 Tables

The JPA entities map to:

| Entity | Table |
|---|---|
| `User` | `USERS` |
| `Wallet` | `WALLETS` |
| `Transaction` | `TRANSACTIONS` |

### 8.4 Registration verification

```sql
SELECT ID, EMAIL, ROLE
FROM USERS;
```

Note: passwords are stored as BCrypt hashes in the `PASSWORD` column. Do not copy or expose them.

### 8.5 Wallet verification

```sql
SELECT ID, USER_ID, BALANCE, VERSION
FROM WALLETS;
```

### 8.6 Transaction verification

```sql
SELECT
    ID,
    FROM_WALLET_ID,
    TO_WALLET_ID,
    AMOUNT,
    TYPE,
    STATUS,
    IDEMPOTENCY_KEY,
    INITIATING_USER_ID,
    CREATED_AT
FROM TRANSACTIONS
ORDER BY CREATED_AT DESC;
```

### 8.7 Joined wallet verification

```sql
SELECT
    U.ID AS USER_ID,
    U.EMAIL,
    U.ROLE,
    W.ID AS WALLET_ID,
    W.BALANCE
FROM USERS U
JOIN WALLETS W ON W.USER_ID = U.ID;
```

## 9. Troubleshooting

### Connection refused

- Confirm the application is running.
- Confirm no other Java process is using port `8080`.
- Test `http://localhost:8080/` in Chrome.
- Restart from the project root.

### 401 Unauthorized

- Confirm the endpoint requires authentication.
- Confirm a valid, unexpired JWT is in the Authorization header.
- Confirm the token is not surrounded by extra quotes or spaces.
- Login again if the token is expired or invalid.

### 403 Forbidden

- Confirm whether the endpoint requires `ADMIN` or `USER`.
- Registration creates `USER` accounts.
- A `USER` token cannot access `/admin/**`.

### 404 Not Found

- Confirm the exact HTTP method and URL.
- Confirm `/wallet/transactions` uses `GET`, not `POST`.
- Confirm `/auth/register` and `/auth/login` use `POST`.
- Confirm `/wallet/add` and `/wallet/transfer` use `POST`.
- Confirm the receiver email exists for transfers.

### 400 Bad Request

- Confirm JSON field names exactly match the DTO fields.
- Confirm the amount is positive.
- Confirm registration password length.
- Confirm required `Idempotency-Key` headers are present.

### 409 Conflict

- Duplicate email registration.
- Reused idempotency key with changed data.
- Sender and receiver are the same.
- Database constraint or concurrent lock conflict.

### 500 Internal Server Error

- Inspect the Spring Boot console for the first exception and `Caused by:` section.
- Check database lock and startup errors.
- Confirm the JWT secret is configured and at least 32 bytes.
- Confirm the H2 database file is not held open by two application instances.

### Invalid or expired JWT

- Login again.
- Save only `token`, not the complete JSON response.
- Use `Bearer {{token}}` in Postman.
- Confirm `JWT_EXPIRATION_MS` is valid.

### H2 Console not opening

- Confirm `spring.h2.console.enabled=true`.
- Confirm `spring.h2.console.path=/h2-console`.
- Confirm the Spring Boot 4 H2 Console support dependency is present if the servlet is not registered.
- Confirm `/h2-console` is permitted in `SecurityConfig`.
- Confirm the application is running on port `8080`.

### Database connection or database lock issues

- Stop duplicate Java/application processes.
- Use only one running instance.
- Start the application again.
- Confirm the JDBC URL points to the same file-based database:

```text
jdbc:h2:file:./data/walletdb
```

### Insufficient balance

- Check `/wallet` first.
- Add money with `/wallet/add`.
- Transfer only an amount that is not greater than the current balance.

## 10. Final API Checklist

- [ ] `GET /` — public welcome endpoint.
- [ ] `POST /auth/register` — public registration.
- [ ] `POST /auth/login` — public login.
- [ ] `GET /wallet` — authenticated `USER` wallet lookup.
- [ ] `POST /wallet/add` — authenticated `USER` add-money operation.
- [ ] `POST /wallet/transfer` — authenticated `USER` transfer operation.
- [ ] `GET /wallet/transactions` — authenticated `USER` transaction history.
- [ ] `GET /admin/wallets` — authenticated `ADMIN` wallet list.
- [ ] `GET /admin/transactions` — authenticated `ADMIN` transaction list.
- [ ] `GET /h2-console` — public H2 browser console, if the Spring Boot 4 console module is available.

## 11. Discovered Implementation Details

The controller inventory is complete:

- `HomeController`: welcome endpoint.
- `AuthController`: registration and login.
- `WalletController`: wallet lookup, add money, transfer, and transaction history.
- `AdminController`: paginated wallet and transaction listings.

No controller endpoint was found for:

- logout;
- refresh token;
- password reset/change;
- user deletion/profile update;
- wallet creation separate from registration;
- public/REST-based administrator creation; or
- retrieving a wallet or transaction by an arbitrary path ID.

The `H2 Console` URL and security permissions are implemented, but the current inspected `pom.xml` does not show `spring-boot-h2console`. The guide marks that configuration as a troubleshooting prerequisite rather than inventing a REST endpoint or hiding the current limitation.
