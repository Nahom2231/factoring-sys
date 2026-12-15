# FIEP — Factoring Intelligence & Enterprise Platform

[![Java 21](https://img.shields.io/badge/Java-21-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white)](https://openjdk.org/)
[![Spring Boot](https://img.shields.io/badge/Spring_Boot-4.2-6DB33F?style=for-the-badge&logo=spring-boot&logoColor=white)](https://spring.io/projects/spring-boot)
[![React 19](https://img.shields.io/badge/React-19-20232a?style=for-the-badge&logo=react&logoColor=61DAFB)](https://react.dev/)
[![Vite 8](https://img.shields.io/badge/Vite-8-646CFF?style=for-the-badge&logo=vite&logoColor=white)](https://vitejs.dev/)
[![Tailwind CSS 4](https://img.shields.io/badge/Tailwind_CSS-4-38B2AC?style=for-the-badge&logo=tailwind-css&logoColor=white)](https://tailwindcss.com/)
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-18-316192?style=for-the-badge&logo=postgresql&logoColor=white)](https://www.postgresql.org/)

---

## 1. Contextual Meaning (What FIEP Is)

**FIEP (Factoring Intelligence & Enterprise Platform)** is a full-stack **freight & invoice factoring operations system** built for financial institutions and factoring teams.

In freight factoring, a transport **Carrier** delivers goods for a corporate **Shipper (Buyer)** and issues an invoice with 30–90 day payment terms. Instead of waiting months to get paid, the Carrier sells that verified invoice to the financier (factor) at a discount—receiving an immediate cash **advance** (e.g., 85% upfront minus a 3% factoring fee), while the financier later collects the full repayment from the Shipper.

FIEP digitizes that entire lifecycle under role-based access control, credit assessment tracking, configurable pricing rules, document/receipt storage, external invoice verification, and audit logging.

---

## 2. Overall Integration & Architecture Flow

```mermaid
flowchart TD
    U["Users: Admin / Credit / Factoring / Finance"] -->|"HTTPS"| FE
    EXT["External Partner Systems (X-API-Key)"] -->|"HTTPS JSON"| SEC

    subgraph FE["Frontend Workspace - React 19 + Vite 8 on Vercel"]
        FE_AUTH["Auth Screens + Pre-Warm Ping (/api/auth/health)"]
        FE_CTX["AuthProvider (JWT) + LanguageContext (EN / አማ / OM)"]
        FE_MOD["9 Role-Scoped Modules + CSV Export (Axios 140s Timeout)"]
    end

    subgraph SEC["Backend Security Gateway - Spring Boot on Render (Docker)"]
        F1["PrivateNetworkAccessFilter + CorsConfig (*.vercel.app / localhost)"]
        F2["JwtAuthenticationFilter (Bearer JWT) & ApiKeyAuthenticationFilter (X-API-Key)"]
        F3["Method RBAC (@PreAuthorize) + DataInitializer + PricingRuleService Seeder"]
    end

    subgraph BIZ["Core Backend Modules (Spring Boot REST API)"]
        M1["Companies & Users (/api/companies, /api/auth)"]
        M2["Invoices & Uploads (/api/invoices) + External Verification Client"]
        M3["Credit Assessments (/api/credit-assessments: BUY / NO_BUY)"]
        M4["Pricing Rules & Factoring Deals (/api/pricing-rules, /api/factoring-deals)"]
        M5["Payments, Receipts & Overdue Sweep (/api/payments)"]
        M6["Dashboard KPIs, Audit Logs & API Keys (/api/dashboard, /api/audit-logs, /api/api-keys)"]
    end

    subgraph DATA["Persistence, Files & External Services"]
        DB[("PostgreSQL Database (10 JPA Repositories)")]
        FS["DocumentStorageService (PDF/PNG/JPEG <= 10 MB)"]
        EXT_V["External Invoice Verification API (RestClient + API Key)"]
        MAIL["SMTP Mail / Direct Reset URL Fallback"]
    end

    FE -->|"REST JSON + Bearer JWT"| SEC
    SEC --> BIZ
    M1 --> MAIL
    M2 --> EXT_V
    M2 --> FS
    M5 --> FS
    BIZ -->|"Hibernate / HikariCP"| DB
```

---

## 3. Frontend Architecture (`frontend-app/`)

Hosted on **Vercel** (`factoring-sys.vercel.app`, with SPA routing configured in [`frontend-app/vercel.json`](./frontend-app/vercel.json)):

* **API Client & Cold-Start Resilience (`src/api/axios.js`)**:
  * Targets `VITE_API_BASE_URL` if set, `/api` via Vite proxy on localhost, or `https://factoring-backend-jhdm.onrender.com/api` in production.
  * Configured with a `140s` request timeout and `wakeUpBackend()`, which pings `GET /api/auth/health` when opening auth pages or returning to a workspace tab (`MainLayout.jsx`) so Render free-tier containers wake up cleanly.
* **Authentication & Route Protection (`src/context/AuthProvider.jsx`, `src/routes/AppRoutes.jsx`)**:
  * Stores the JWT in `localStorage` and reads user profile data directly from `POST /api/auth/login` (falling back to `GET /api/auth/me` on page reload).
  * `ProtectedPage` guards every workspace route by role, and `Sidebar.jsx` renders only the modules permitted for the signed-in role.
* **Multilingual Support (`src/context/LanguageContext.jsx`, `src/components/LanguageSwitcher.jsx`)**:
  * Supports **English (`EN`)**, **Amharic (`አማ`)**, and **Afaan Oromo (`OM`)** on both auth and workspace pages, persisted in `localStorage` (`fiep-language`) without altering stored database values.
* **Pages & Utilities (`src/pages/`, `src/components/`)**:
  * Dedicated modules for Dashboard, Companies, Invoices (with dropdown + manual Carrier/Shipper entry and optional company creation), Credit Assessments, Factoring Deals (with Pricing Rules modal and deal details preview), Payments & Collections, Audit Logs, API Keys, User Management, Forgot/Reset Password, dark/light theme toggle, and client-side CSV exports (`CsvExportButton.jsx`).

---

## 4. Backend Architecture (`src/main/java/com/fiep/factoring_sys/`)

Containerized via [`Dockerfile`](./Dockerfile) (Eclipse Temurin Java 21 JRE Alpine with `-Xms128m -Xmx352m -XX:+TieredCompilation -XX:TieredStopAtLevel=1`) and deployed on **Render** (`render.yaml`):

* **Security & Filter Pipeline (`auth/`, `config/`, `apikey/`)**:
  1. `PrivateNetworkAccessFilter` adds `Access-Control-Allow-Private-Network: true` for Chrome PNA preflight checks.
  2. `CorsConfig` permits cross-origin requests from `https://*.vercel.app` and `http://localhost:*`.
  3. `SecurityConfig` configures stateless sessions (`SessionCreationPolicy.STATELESS`), permits `/api/auth/health`, `/login`, `/register`, `/password/forgot`, `/password/reset`, and Swagger docs, and chains:
     * `JwtAuthenticationFilter` (`Authorization: Bearer <token>`, signed with `JWT_SECRET`)
     * `ApiKeyAuthenticationFilter` (`X-API-Key` hashed secrets for external integrations)
  4. Role enforcement via `@PreAuthorize` (`ADMIN`, `CREDIT_ANALYST`, `FACTORING_OFFICER`, `FINANCE_OFFICER`).
* **Startup Initializers**:
  * `DataInitializer` seeds/promotes the configured Admin account (`app.bootstrap-admin.*`).
  * `PricingRuleService` (`@PostConstruct`) seeds 4 default rules (`Standard Freight` 85%/3%, `Prime` 90%/2%, `Spot` 80%/4%, `Accelerated` 92%/3.5%) if empty.
* **Persistence & External Integrations**:
  * **PostgreSQL + Spring Data JPA (`10` repositories)** with SQL migrations in [`database/migrations/`](./database/migrations/) (`V2`–`V6`).
  * **`DocumentStorageService`**: Validates and stores uploaded PDF, JPEG, and PNG documents (max `10 MB`).
  * **`InvoiceVerificationClient`**: Calls a configured external HTTPS verification service via `RestClient` with an API key header.
  * **`PasswordResetService`**: Issues single-use 20-minute SHA-256 reset tokens and emails via `JavaMailSender` when SMTP is configured, or returns a direct `resetUrl` fallback.

---

## 5. End-to-End Operational Flow

1. **Pre-Warm & Authenticate**: Opening Login/Register calls `GET /api/auth/health`. Signing in via `POST /api/auth/login` verifies the BCrypt password hash and returns a JWT + user profile (`name`, `email`, `role`). Public registration allows selecting a role; Admin accounts can also be managed in User Management.
2. **Register Companies (Admin)**: Admins create business records (`FIEP #`, `Legal Name`, `Trade Name`, `Kind`, `TIN`, `Email`, `Phone`, and address) used across downstream modules.
3. **Register & Verify Invoices**: Staff create freight invoices with `invoiceNumber`, `carrier` (registered company or manual entry), `shipper` (different company, manual entry, or Admin quick-save to Companies), `amount`, `issueDate`, and `dueDate`. Supporting PDFs/images can be uploaded, and `POST /api/invoices/{id}/verify` queries the external verification API (`VERIFIED` / `REJECTED`; editing an invoice resets status to `NOT_CHECKED`).
4. **Assess Credit (`CREDIT_ANALYST` / `ADMIN`)**: Analysts record a company's credit score, rationale remarks, and `BUY` or `NO_BUY` decision.
5. **Price & Create Factoring Deals (`FACTORING_OFFICER` / `FINANCE_OFFICER` / `ADMIN`)**: Officers link an invoice, choose a preset Pricing Rule or enter custom `advanceRatePercent` and `feeRatePercent`, calculate `financedAmount`, `fee`, and `netDisbursement` (`financedAmount - fee`), and track deal status (`PENDING` → `APPROVED` → `DISBURSED` → `CLOSED`).
6. **Collect Payments & Sweep Overdue (`FINANCE_OFFICER` / `ADMIN`)**: Finance records partial or full repayments (`PENDING`, `RECEIVED`, `OVERDUE`) and uploads receipts. The backend caps total `RECEIVED` payments at the deal's `financedAmount`. Clicking **Sweep overdue** (`POST /api/payments/sweep-overdue`) flags `PENDING` payments past their invoice due date as `OVERDUE` and writes an audit log.
7. **Monitor Dashboard & Audit Trail**: `DashboardPage` shows role-scoped counts and actionable alerts (`invoices-needing-review`, `pending-factoring-deals`, `overdue-payments`); Admins review recorded actions in Audit Logs and issue/revoke `X-API-Key` credentials (30–365 day expiry).

---

## 6. Modules & Role Access

| Module | Allowed Roles | Purpose |
| --- | --- | --- |
| **Overview** (`/dashboard`) | All signed-in roles | Role-scoped statistics and "Needs attention" action queue. |
| **Companies** (`/companies`) | `ADMIN` | Business directory (`FIEP #`, `TIN`, legal/trade names, contact info). |
| **Invoices** (`/invoices`) | All signed-in roles | Freight invoice intake (Carrier & Shipper), document uploads, external verification. |
| **Credit Assessments** (`/credit`) | `ADMIN`, `CREDIT_ANALYST` | Company credit scores, analyst remarks, and `BUY` / `NO_BUY` decisions. |
| **Factoring Deals** (`/factoring`) | `ADMIN`, `FACTORING_OFFICER`, `FINANCE_OFFICER` | Pricing rule calculation, net disbursement, and deal lifecycle stages. |
| **Payments** (`/payments`) | `ADMIN`, `FINANCE_OFFICER` | Collections ledger, receipt uploads, balance validation, and overdue sweeps. |
| **Audit Logs** (`/audit`) | `ADMIN` | Traceability log of company changes, API key events, and overdue sweeps. |
| **API Keys** (`/api-keys`) | `ADMIN` | Issue and revoke role-scoped `X-API-Key` machine credentials. |
| **User Management** (`/users`) | `ADMIN` | Create accounts and view/manage workspace users. |

---

## 7. API Endpoints Outline

| Controller Base / Route | Methods & Purpose |
| --- | --- |
| `/api/auth` | `GET /health`, `POST /register`, `POST /login`, `GET /me`, `POST /password/forgot`, `POST /password/reset`, `GET/POST /admin/users` |
| `/api/dashboard` | `GET /statistics`, `GET /attention` |
| `/api/companies` | `GET`, `GET /options`, `GET /{id}`, `POST`, `PUT /{id}`, `DELETE /{id}` |
| `/api/invoices` | `GET`, `POST`, `PUT /{id}`, `DELETE /{id}`, `POST /{id}/upload`, `POST /{id}/verify` |
| `/api/credit-assessments` | `GET`, `POST`, `PUT /{id}`, `DELETE /{id}` |
| `/api/pricing-rules` | `GET`, `GET /{id}`, `POST`, `PUT /{id}`, `DELETE /{id}` |
| `/api/factoring-deals` | `GET`, `POST`, `PUT /{id}`, `DELETE /{id}` |
| `/api/payments` | `GET`, `GET /collections`, `POST`, `PUT /{id}`, `DELETE /{id}`, `POST /{id}/receipt`, `POST /sweep-overdue` |
| `/api/audit-logs` | `GET` (Admin governance log entries) |
| `/api/api-keys` | `GET`, `POST`, `DELETE /{id}` (revoke) |

---

## 8. Running Locally & Cloud Deployment

### Local Development (Windows PowerShell)

* **Prerequisites**: Java 21, PostgreSQL (database `factoring_db`), Node.js 20.19+ / 22.12+.
* **Backend**:
  ```powershell
  $env:SPRING_DATASOURCE_URL = "jdbc:postgresql://localhost:5432/factoring_db"
  $env:SPRING_DATASOURCE_USERNAME = "postgres"
  $env:SPRING_DATASOURCE_PASSWORD = "<your-db-password>"
  $env:JWT_SECRET = "<random-secret-at-least-32-bytes>"
  .\run-backend.ps1   # or .\mvnw.cmd spring-boot:run
  ```
* **Frontend**:
  ```powershell
  Set-Location .\frontend-app
  npm install
  npm run dev         # Runs at http://localhost:5173
  ```
* **Optional Environment Variables**:
  * `BOOTSTRAP_ADMIN_NAME`, `BOOTSTRAP_ADMIN_EMAIL`, `BOOTSTRAP_ADMIN_PASSWORD` (default admin seeding)
  * `INVOICE_VERIFICATION_URL`, `INVOICE_VERIFICATION_API_KEY`, `INVOICE_VERIFICATION_API_KEY_HEADER` (external invoice check; returns `503` if unconfigured)
  * `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_SMTP_AUTH`, `MAIL_SMTP_STARTTLS`, `APP_MAIL_FROM`, `APP_FRONTEND_URL` (SMTP password reset; falls back to direct reset link if SMTP is unset)
  * `VITE_API_BASE_URL` (override frontend API target)

### Cloud Deployment (Vercel + Render)

* **Backend & DB (Render)**: [`render.yaml`](./render.yaml) + [`Dockerfile`](./Dockerfile) deploy the Spring Boot API (`factoring-backend`) connected to managed PostgreSQL (`factoring-db-new`) via `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, and `SPRING_DATASOURCE_PASSWORD`.
* **Frontend (Vercel)**: Deploy with **Root Directory** set to `frontend-app`, Framework **Vite**, and `VITE_API_BASE_URL=https://<your-render-service>.onrender.com/api`.

### Validation Commands

```powershell
# Frontend lint & production build
Set-Location .\frontend-app
npm run lint
npm run build

# Backend compilation & test suite (35 tests)
Set-Location ..
.\mvnw.cmd test
```

---

## 9. Important Operational Notes

* **Ephemeral Uploads on Free Containers**: Invoice documents and payment receipts are written via `DocumentStorageService` to the container filesystem (`uploads/`). Use persistent object storage (S3/R2) for permanent cloud retention across container restarts.
* **Multiple Payments Cap**: Only `RECEIVED` payments count toward a deal's `financedAmount` cap; `PENDING` and `OVERDUE` records do not consume the cap.
* **Render Free Tier**: Free web services sleep after 15 minutes of inactivity (mitigated by `/api/auth/health` pre-warming and `140s` timeout), and Render free PostgreSQL instances expire after 30 days unless upgraded or migrated.
