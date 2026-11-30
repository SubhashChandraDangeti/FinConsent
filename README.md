# FinConsent

FinConsent is a full-stack demo of consent-based financial data sharing. A lender requests access, a customer decides what to share, and a separate mock bank processes approved requests asynchronously. All financial data is synthetic.

**Stack:** Java 21, Spring Boot, Spring Security, PostgreSQL, Flyway, React, Vite, and Docker Compose.

## Run locally

Install Docker Desktop or Docker Engine with Compose v2, then run these commands in PowerShell:

```powershell
git clone https://github.com/SubhashChandraDangeti/FinConsent.git
cd FinConsent
Copy-Item .env.example .env
docker compose up --build -d
```

On macOS or Linux, use `cp .env.example .env` in place of `Copy-Item`. Keep the example values for an isolated local demo or set your own values in `.env`.

| Service | URL |
| --- | --- |
| Dashboard | [localhost:3000](http://localhost:3000) |
| Swagger UI | [localhost:8080/swagger-ui.html](http://localhost:8080/swagger-ui.html) |
| Backend health | [localhost:8080/actuator/health](http://localhost:8080/actuator/health) |

Wait for the backend to start before signing in. Use `docker compose ps` and `docker compose logs -f backend` to check startup. If a port is occupied, change the host port on the left side of its `ports` entry in [docker-compose.yml](docker-compose.yml). Stop the services with `docker compose down`. The database volume persists between runs.

### Demo accounts

Set `SEED_DEMO=true` in `.env` to create these accounts on a fresh database. All accounts use the `DEMO_PASSWORD` value from that file. The default local demo password is `FinConsentDemo123!`.

| Role | Email |
| --- | --- |
| Customer | `customer@finconsent.demo` |
| Lender | `lender@finconsent.demo` |
| Administrator | `admin@finconsent.demo` |
| Second lender | `other-lender@finconsent.demo` |

## Try the consent flow

1. Sign in as the customer and copy the customer ID.
2. As the lender, create a consent using that ID, a past data range, and a future expiry.
3. Approve the request as the customer. Refresh the lender dashboard and choose **Fetch data**.
4. Wait for **COMPLETED**, then select **View data** to see the synthetic balance and transactions.
5. Revoke the consent as the customer. A new report read by the lender is blocked.
6. Sign in as the administrator to inspect request statuses and audit entries. Use the bank simulation modes to demonstrate duplicate callbacks, request failures, or timeouts.

## Architecture

```mermaid
flowchart LR
    UI[React dashboard] --> API[Spring Boot API]
    API --> DB[(PostgreSQL)]
    API -->|Submit request and fetch report| Bank[Mock bank]
    Bank -->|HMAC-signed callback| API
```

- [`backend/`](backend/) authenticates users with JWTs, checks role and ownership, and enforces consent status, expiry, scope, and date range. PostgreSQL uniqueness constraints and row locks coordinate concurrent requests and duplicate callbacks.
- [`mock-bank/`](mock-bank/) processes requests asynchronously, generates synthetic reports, and sends signed HTTP callbacks. Retries are bounded.
- [`frontend/`](frontend/) contains the customer, lender, and administrator dashboards. nginx proxies API requests in Compose, and Vite proxies them during development.

## Build and test

The backend requires Java 21. The frontend requires Node.js 22.12 or later. From the repository root in PowerShell:

```powershell
.\mvnw.cmd verify
cd frontend
npm ci
npm run build
```

On macOS or Linux, use `./mvnw verify`. To include the PostgreSQL integration tests from the repository root, enable them with `.\mvnw.cmd '-Dit.db=true' verify` on Windows or `./mvnw -Dit.db=true verify` on macOS and Linux. By default those tests start a PostgreSQL Testcontainer, so Docker must be running. Alternatively, set `TEST_DB_URL`, `TEST_DB_USER`, and `TEST_DB_PASSWORD` for a dedicated PostgreSQL test database.

The clean Java build passed 37 tests, including 14 PostgreSQL integration tests. The React build and the HTTP workflow through Vite, both Java services, and local PostgreSQL also passed. The Compose file was reviewed statically.

## Scope

The mock bank keeps work in memory, so restarts can interrupt processing. Consent revocation blocks new report reads. Reports a lender has already received remain outside the application's control. This project demonstrates backend design using synthetic data and makes no production or regulatory compliance claims.
