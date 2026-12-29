# ridemitra-kyc-api

Spring Boot service for RideMitra driver KYC: Aadhaar / driving licence through DigiLocker and
vehicle RC lookup, using Cashfree Secure ID. Login, rides and bookings stay on the main backend.

## Run

Needs JDK 17+ and Maven (or open the folder in IntelliJ and run `KycApplication`).

    mvn test
    mvn spring-boot:run

Check: http://localhost:8080/api/health

## Modes

| Mode | What happens |
|---|---|
| `mock` (default) | No external calls, no cost. DigiLocker is a local Approve / Deny page. |
| `sandbox` | Cashfree test environment |
| `production` | Cashfree live. Needs `JWT_SECRET` and live keys. |

Switch with `kyc.mode=sandbox` in `config/secrets.properties`. Sandbox and production need your
public IP whitelisted in the Cashfree dashboard.

Mock mode: vehicle numbers ending in `0` fail. Set `KYC_MOCK_AUTO_APPROVE=true` to skip the
Approve page in automated tests.

## Endpoints

All except health and return need `Authorization: Bearer <token>`.

| Method | Path | Body |
|---|---|---|
| GET | `/api/health` | |
| POST | `/api/kyc/digilocker/start` | `{"consent":true,"documents":["AADHAAR"]}` |
| GET | `/api/kyc/digilocker/{verificationId}/status` | |
| GET | `/api/kyc/status` | |
| POST | `/api/verify/vehicle-rc` | `{"registration_number":"KA41MG0551"}` |
| GET | `/api/kyc/digilocker/return` | |

## Before production

- Set `JWT_SECRET` to the main backend's secret. Without it tokens are not verified.
- Serve over HTTPS.
- Verified flags live in this service's database. The main backend does not know about them, so
  other users will not see the badge until the two are connected.
- Switch from the H2 file database to MySQL with `DB_URL`, `DB_USER`, `DB_PASSWORD`.
