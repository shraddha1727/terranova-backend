# TERRANOVA Backend

**REST API for TERRANOVA, a smart EV charging and station management platform: station discovery, slot booking, payments, wallet, QR check-in and simulated charging sessions.**

[![Java 17](https://img.shields.io/badge/Java-17-ED8B00?logo=openjdk&logoColor=white)](https://adoptium.net/)
[![Spring Boot 3.5](https://img.shields.io/badge/Spring_Boot-3.5-6DB33F?logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![Spring Security](https://img.shields.io/badge/Spring_Security-JWT_%2B_BCrypt-6DB33F?logo=springsecurity&logoColor=white)](https://spring.io/projects/spring-security)
[![MongoDB](https://img.shields.io/badge/MongoDB-Spring_Data-47A248?logo=mongodb&logoColor=white)](https://www.mongodb.com/)
[![Razorpay](https://img.shields.io/badge/Razorpay-test_mode-0C2451?logo=razorpay&logoColor=white)](https://razorpay.com/)
[![Docker](https://img.shields.io/badge/Docker-multi--stage-2496ED?logo=docker&logoColor=white)](./Dockerfile)
[![Deployed on Render](https://img.shields.io/badge/Render-live-46E3B7?logo=render&logoColor=black)](https://terranova-backend-61q4.onrender.com/api/public/stats)

**Live API:** <https://terranova-backend-61q4.onrender.com/api/public/stats> (free Render instance; the first request after idle can take about a minute)
**Frontend:** [terranova-frontend](https://github.com/shraddha1727/terranova-frontend) (React + Vite, live at <https://terranova-frontend-wheat.vercel.app>)

---

## Contents

- [Overview](#overview)
- [Features](#features)
- [Tech stack](#tech-stack)
- [Key engineering decisions](#key-engineering-decisions)
- [Screenshots](#screenshots)
- [Prerequisites](#prerequisites)
- [Configuration](#configuration)
- [Build, test and run](#build-test-and-run)
- [Demo credentials](#demo-credentials)
- [API reference](#api-reference)
- [Architecture](#architecture)
- [Tests](#tests)
- [Deployment](#deployment)
- [Limitations and roadmap](#limitations-and-roadmap)
- [Author](#author)

---

## Overview

EV drivers need to know which charging point is free, reserve it for a specific window, pay for
it and prove at the station that the slot is theirs; operators need to manage stations and
points, see utilisation and revenue, and handle complaints. Doing this with phone calls or a
first-come-first-served queue wastes both the driver's time and the operator's capacity.

This service is the backend for that workflow. It exposes a stateless JSON API consumed by the
React web app (and designed for a mobile client): drivers search stations by city or distance,
book 30 to 240 minute slots with server-side conflict detection, pay through Razorpay, a
paise-denominated wallet or a mock gateway, check in with an 8-character code or QR, and run a
time-accelerated charging session. A one-minute scheduler expires unpaid holds, completes
finished bookings and sends reminders; admins get dashboards, aggregation-based reports and a
PDF GST invoice per booking. The codebase is layered Controller -> Service -> Repository with
constructor injection, and the business rules are covered by unit and MockMvc tests that run
without a database.

---

## Features

- Station and charging-point discovery with status, city, text and lat/lng (Haversine) filters
- Per-point daily availability and slot booking with overlap detection (409 on conflict)
- Booking lifecycle `PENDING_PAYMENT -> CONFIRMED -> CHECKED_IN -> CHARGING -> COMPLETED`, plus cancellation and refunds
- Three payment paths: Razorpay Checkout (order + HMAC signature verification), wallet debit, mock UPI/card
- Wallet with atomic debits, top-ups and a full transaction ledger
- QR / code check-in for owners and admins, with a 15-minute pre-start window
- Simulated charging sessions with live kWh, state of charge and ETA
- Notifications (stored) and optional asynchronous e-mail
- PDF GST tax invoice per booking (OpenPDF), with a REFUNDED watermark where applicable
- Admin: dashboard KPIs, stations/points CRUD, users, bookings, payments, complaints, feedback, revenue and utilisation reports
- Demo data seeder and a Render keep-alive pinger

---

## Tech stack

| Layer | Technology |
|---|---|
| Language / runtime | Java 17 |
| Framework | Spring Boot 3.5.7 (Web, Validation, Mail, Scheduling) |
| Persistence | Spring Data MongoDB, `MongoTemplate` aggregations, auto-created indexes |
| Security | Spring Security, stateless JWT (JJWT 0.12, HS256), BCrypt |
| Payments | Razorpay REST API via Spring `RestClient` (no SDK), pluggable `PaymentGateway` interface |
| Documents | OpenPDF for invoices |
| Tests | JUnit 5, Mockito, `@WebMvcTest` + `spring-security-test` |
| Build / deploy | Maven wrapper, multi-stage Dockerfile (Temurin 17 JRE), Render blueprint (`render.yaml`), GitHub Actions keep-alive |

---

## Key engineering decisions

- **Stateless JWT with per-request user re-check (`security/`).** `SecurityConfig` sets
  `SessionCreationPolicy.STATELESS`, whitelists only register/login, `/public/**` and `GET`
  station/point reads, and requires `ADMIN` for `/admin/**`. `JwtAuthenticationFilter` validates
  the HS256 token (24 h expiry, claims `sub`, `email`, `role`) and then reloads the user from
  MongoDB, so deactivating an account cuts off access on the very next request rather than at
  token expiry. 401/403 bodies are JSON in the same error format as every other error.
- **Payment providers behind interfaces (`service/payment/`).** `PaymentGateway` is specialised
  into `DirectChargeGateway` (`MockPaymentGateway`) and `CheckoutGateway`
  (`RazorpayPaymentGateway`). Services depend only on the interfaces, so adding Stripe or PayU is
  one new class. Razorpay signatures are verified with `hex(HMAC-SHA256(orderId|paymentId))`
  using a constant-time comparison in `RazorpaySignature`, and a stored `GatewayOrder` ties each
  order to its owner and purpose before `verify` is accepted.
- **Overdraft-proof wallet.** Balances are stored as integer paise and every debit is a single
  `findAndModify` with the condition `balancePaise >= amount`, so concurrent requests cannot take
  the balance negative. Each change is also written to `wallet_transactions`.
- **Booking conflicts and refunds as pure domain rules.** `Booking.overlaps()` and
  `Booking.holdsSlot()` live on the entity; `BookingService` treats a `PENDING_PAYMENT` booking
  as holding its slot for 15 minutes, and `RefundService` routes a refund to the wallet, to
  Razorpay (falling back to the wallet if the gateway call fails) or to a mock `REFUNDED` mark
  depending on how the booking was paid.
- **Charging simulation that stores inputs, not state.** `ChargingSessionCalculator` is a pure,
  unit-tested class; a session persists only its start time, SoC and power, and every read
  recomputes `energyKwh = min(powerKw x 0.9 x realHours x SESSION_SPEED, capacity x (100 - startSoc)/100)`.
  There is no background loop to drift out of sync.
- **A single `@Scheduled` job for lifecycle housekeeping (`scheduler/BookingScheduler`).** Every
  60 seconds it auto-stops finished sessions, cancels unpaid holds older than 15 minutes, completes
  bookings whose slot ended and sends one 30-minute reminder per booking. Each sub-job is wrapped
  so one failure does not stop the others.
- **Reads without joins.** Booking and payment documents snapshot user, station and point names at
  write time, and the dashboard and report endpoints are `MongoTemplate` aggregation pipelines
  (`$group`, `$cond`, `$dateToString`), with indexes declared on the documents and auto-created.
- **Keeping a free Render instance warm.** `KeepAliveScheduler` pings the service's own
  `RENDER_EXTERNAL_URL` every 10 minutes, and `.github/workflows/keep-alive.yml` does the same from
  outside so the service also wakes after a redeploy. See [Deployment](#deployment).

---

## Screenshots

Screenshots coming soon.

<!-- add images under docs/screenshots and reference them here -->

---

## Prerequisites

| Tool | Version | Notes |
|---|---|---|
| JDK | 17+ | `java -version` |
| Maven | not needed | use the bundled wrapper `./mvnw` (Windows: `mvnw.cmd`) |
| MongoDB | 6.x / 7.x / 8.x | any one of the options below |

Pick one way to run MongoDB:

- **Local install:** [MongoDB Community Server](https://www.mongodb.com/try/download/community) on `mongodb://localhost:27017` (the app's default).
- **Docker:** `docker run -d --name terranova-mongo -p 27017:27017 mongo:7`
- **Atlas:** create a free cluster and set `MONGODB_URI=mongodb+srv://<user>:<pass>@<cluster>.mongodb.net/terranova?retryWrites=true&w=majority`.

---

## Configuration

Settings come from a `.env` file or from environment variables. Copy `.env.example` to `.env` in this folder (it is gitignored) and fill in what you need. The app loads it
through `spring.config.import=optional:file:.env[.properties]`. Real environment variables override it.
Run the app from the `terranova-backend` folder so the `.env` file is found.

| Variable | Default | Purpose |
|---|---|---|
| `MONGODB_URI` | `mongodb://localhost:27017/terranova` | MongoDB connection string (database name included) |
| `JWT_SECRET` | built-in development secret | HMAC-SHA256 key, **at least 32 characters**. Set your own in any shared deployment |
| `RAZORPAY_KEY_ID` / `RAZORPAY_KEY_SECRET` | *(empty)* | Razorpay test keys. Razorpay is enabled only when **both** are set |
| `SESSION_SPEED` | `10` | Charging simulation speed-up (10 simulated hours per real hour) |
| `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM` | *(empty)*, 587 | Optional SMTP e-mail. Without `MAIL_HOST`, e-mails are skipped and logged |
| `PORT` | `8080` | HTTP port. The server binds to `0.0.0.0` so phones on the same Wi-Fi can reach it |
| `CORS_ALLOWED_ORIGINS` | *(empty)* | Extra comma-separated origin patterns in addition to the built-in list (see Security below) |
| `SEED_ENABLED` | `true` | Seed demo data on start-up (only when the `users` collection is empty) |

All settings are in `src/main/resources/application.properties`. Secrets are never sent to clients;
`GET /api/payments/config` exposes only `razorpayKeyId`.

### Razorpay (test mode) setup
1. Sign up or log in at https://dashboard.razorpay.com and switch the dashboard to **Test Mode**.
2. Go to **Account & Settings → API Keys → Generate Test Key**. Copy the Key Id (`rzp_test_...`) and the Key Secret.
3. Put both in `terranova-backend/.env`:
   ```
   RAZORPAY_KEY_ID=rzp_test_xxxxxxxxxxxx
   RAZORPAY_KEY_SECRET=xxxxxxxxxxxxxxxxxxxx
   ```
4. Restart the backend. The log shows `Razorpay enabled`, and `GET /api/payments/config` returns `razorpayEnabled: true`.
5. Test payments in Checkout (no real money is charged):
   - UPI: `success@razorpay` (succeeds) or `failure@razorpay` (fails)
   - Card: `4111 1111 1111 1111` (Visa) or `5267 3181 8797 5449` (Mastercard), any future expiry, any CVV, any OTP on the test page
   - Netbanking: pick any bank and choose "Success" on the test page

   Razorpay's current list of test instruments is at https://razorpay.com/docs/payments/payments/test-card-details/

Without keys, Razorpay endpoints return 503; wallet and mock payments keep working.

### E-mail setup (optional)
Set `MAIL_HOST` and the other `MAIL_*` keys. Gmail example: `MAIL_HOST=smtp.gmail.com`, `MAIL_PORT=587`,
`MAIL_USERNAME=you@gmail.com`, `MAIL_PASSWORD=<Google App Password>` (2-step verification is required for an App Password).
E-mails are sent asynchronously for PAYMENT_SUCCESS, REMINDER, BOOKING_CANCELLED, REFUND and COMPLAINT_UPDATE. Failures are only logged.

---

## Build, test and run

```bash
cd terranova-backend

# build + run all tests (unit and MockMvc tests; they do NOT need MongoDB)
./mvnw clean package

# run (MongoDB must be running)
./mvnw spring-boot:run
# or
java -jar target/terranova-backend-0.0.1-SNAPSHOT.jar

# with custom settings (Git Bash)
MONGODB_URI="mongodb+srv://..." JWT_SECRET="a-long-random-secret-of-32+chars..." ./mvnw spring-boot:run
```

The API is then available at `http://localhost:8080/api`.
From a phone on the same network use `http://<your-PC-LAN-IP>:8080/api` (for example `http://192.168.1.20:8080/api`).
On Windows you may need to allow Java through the firewall for private networks.

To reset the demo data, drop the `terranova` database (or just the `users` collection) and restart.

---

## Demo credentials

These accounts are created by `DataSeeder` on first start-up (when `SEED_ENABLED=true` and the `users` collection is empty). They are development defaults published in this repository; change or disable them before any real deployment.

| Role | Email | Password |
|---|---|---|
| Admin | `admin@terranova.com` | `admin123` |
| User | `shraddha@terranova.com` | `shraddha123` (Shraddha, Tata Nexon EV) |
| Extra users | `priya.nair@example.com`, `rahul.verma@example.com`, ... | `password123` |

Seed data: 8 users, 8 stations (Mumbai, Pune, Bengaluru, Delhi; one under MAINTENANCE), 32 charging
points with mixed connectors (some OCCUPIED / OUT_OF_SERVICE), ~60 historical bookings over the last
30 days (mostly COMPLETED with SUCCESS payments and recorded charging sessions; some CANCELLED / REFUNDED),
6 upcoming CONFIRMED bookings (3 for the demo user), 12 feedback entries, 5 complaints, a ₹500
"Welcome bonus" in the demo user's wallet, and a few notifications. Every booking has a `checkInCode`.

**Check-in demo:** the seeder also creates a CONFIRMED booking for the demo user at Andheri P3 that starts
**about 10 minutes after the first start-up**. Its check-in window is already open, so you can scan or enter its
code right away. The code is printed in the log line `Check-in demo: ... check-in code XXXXXXXX`.
After check-in, start a session and watch it progress (with `SESSION_SPEED=10`, a 1-hour charge takes 6 real minutes).
The 30-minute REMINDER notification for this booking is sent by the scheduler within the first minute.

---

## API reference

All paths are prefixed with `/api`. The request and response shapes (field names, enums, error format) are the
shared contract between this service and the [terranova-frontend](https://github.com/shraddha1727/terranova-frontend)
client; the DTO records in `src/main/java/com/terranova/dto/` are the source of truth, and the frontend mirrors the
enums in its `src/lib/constants.js`.

| Area | Endpoints | Access |
|---|---|---|
| Auth | `POST /auth/register`, `POST /auth/login` | public |
| Profile | `GET/PUT /auth/me`, `PUT /auth/change-password` | authenticated |
| Public | `GET /public/stats` | public |
| Stations | `GET /stations?status&city&q&lat&lng`, `GET /stations/{id}`, `/stations/{id}/points`, `/stations/{id}/feedback` | public |
| Availability | `GET /points/{pointId}/availability?date=YYYY-MM-DD` | public |
| Bookings | `POST /bookings`, `GET /bookings/my?type=upcoming\|past\|all`, `GET /bookings/{id}`, `PUT /bookings/{id}/cancel`, `GET /bookings/{id}/invoice` (PDF), `POST /bookings/{id}/checkin` | authenticated (owner) |
| Charging session | `POST /bookings/{id}/session/start`, `GET /bookings/{id}/session`, `POST /bookings/{id}/session/stop` | authenticated (owner) |
| Payments | `GET /payments/config`, `POST /payments/mock`, `POST /payments/wallet`, `POST /payments/razorpay/order`, `POST /payments/razorpay/verify`, `GET /payments/my` | authenticated |
| Wallet | `GET /wallet`, `POST /wallet/topup/mock`, `POST /wallet/topup/order`, `POST /wallet/topup/verify` | authenticated |
| Notifications | `GET /notifications`, `GET /notifications/unread-count`, `PATCH /notifications/{id}/read`, `PATCH /notifications/read-all` | authenticated |
| Feedback / complaints | `POST /feedback`, `POST /complaints`, `GET /complaints/my` | authenticated |
| Admin | `/admin/dashboard`, `/admin/stations/**`, `/admin/points/**`, `/admin/users`, `/admin/bookings`, `POST /admin/bookings/checkin`, `GET /admin/sessions/active`, `/admin/payments`, `/admin/complaints`, `/admin/feedback`, `/admin/reports/revenue`, `/admin/reports/utilization` | ADMIN |

Booking lifecycle: `PENDING_PAYMENT → CONFIRMED → CHECKED_IN → CHARGING → COMPLETED`, or `CANCELLED` (only from PENDING_PAYMENT or CONFIRMED).

Errors always use one JSON format:
```json
{ "timestamp": "2026-10-09T13:00:00", "status": 409, "error": "Conflict", "message": "Slot already booked" }
```
(`details` is added only for validation errors: field name to message.)

Quick check:
```bash
curl -s -X POST http://localhost:8080/api/auth/login -H "Content-Type: application/json" \
     -d '{"email":"shraddha@terranova.com","password":"shraddha123"}'
curl -s "http://localhost:8080/api/stations?lat=19.07&lng=72.87"
```

---

## Architecture

```
com.terranova
├── controller/   REST controllers (thin: validation + HTTP status only)
├── service/      business logic (BookingService, PaymentService, ReportService, ...)
│   └── payment/  PaymentGateway interface + MockPaymentGateway
├── repository/   Spring Data MongoDB repositories
├── model/        MongoDB documents (BaseDocument superclass) + enums
├── dto/          request / response records (entities are never exposed directly)
├── security/     SecurityConfig, JwtService, JwtAuthenticationFilter, JSON 401/403 writer
├── exception/    ApiException hierarchy + @RestControllerAdvice GlobalExceptionHandler
├── config/       Clock, Jackson date format, @EnableScheduling
├── scheduler/    BookingScheduler (every minute)
├── seed/         DataSeeder (CommandLineRunner)
└── util/         Haversine distance, money rounding, time helpers
```

Layering is strictly Controller → Service → Repository, using constructor injection throughout.

**OOP concepts used**
- *Inheritance and abstraction*: `BaseDocument` (id, createdAt) is extended by every document;
  `ApiException` is an abstract base for `BadRequest` / `Unauthorized` / `Forbidden` / `NotFound` / `Conflict`.
- *Encapsulation*: domain rules live on the entities (`Booking.overlaps()`, `Booking.holdsSlot()`,
  `Station.isBookable()`); DTO records keep internals such as the password hash private.
- *Polymorphism / interfaces*: payment providers sit behind the `PaymentGateway` interface (`providerName`, `isEnabled`, `refund`).
  There are two specialisations:
  - `DirectChargeGateway` (`charge`), implemented by `MockPaymentGateway`;
  - `CheckoutGateway` (`createOrder`, `verifySignature`, `keyId`), implemented by `RazorpayPaymentGateway`.

  `RazorpayPaymentGateway` calls Razorpay's REST API with `RestClient`, so no SDK is needed. Services depend only on these interfaces,
  so another provider (Stripe, PayU, ...) is one more class.

**Payments, wallet, refunds**
- Razorpay: `POST /payments/razorpay/order` creates a Razorpay order (amount in paise) and stores a `GatewayOrder`
  so that verify can check ownership and purpose. The client opens Checkout with `keyId` and `orderId`.
  `POST /payments/razorpay/verify` checks `hex(HMAC-SHA256(orderId + "|" + paymentId, keySecret))` with a
  constant-time comparison (`RazorpaySignature`). A wrong signature records a FAILED payment and returns 400.
- Wallet: one `wallets` document per user, with the balance stored in **integer paise**. Debits are a single atomic
  `findAndModify` with the condition `balancePaise >= amount`, so the wallet can never be overdrawn, even with concurrent requests.
  Every change is also written to `wallet_transactions`.
- Refund routing (`RefundService`) when a booking is cancelled:
  - WALLET payment: credited back to the wallet.
  - RAZORPAY payment: refunded through the Razorpay refund API. If that fails, the amount is credited to the wallet instead and the notification says so.
  - Mock UPI/CARD payment: marked REFUNDED.

  In every case the payment and the booking's `paymentStatus` become REFUNDED.
- Invoice: `GET /bookings/{id}/invoice` returns an A4 GST tax invoice generated with OpenPDF. Prices are GST-inclusive, split into CGST 9% and SGST 9%.
  A refunded booking's invoice carries a REFUNDED watermark. If the booking had a charging session, the energy delivered is shown.

**QR check-in and charging simulation**
- Each booking gets a unique 8-character `checkInCode`. Check-in is allowed only for CONFIRMED bookings, from 15 minutes before the start until the end of the slot.
  An admin checks in with `POST /admin/bookings/checkin {code}`; the owner can check in with `POST /bookings/{id}/checkin {code}`.
- A session stores only its inputs. Every read computes `energyKwh = min(powerKw × 0.9 × realHours × SESSION_SPEED, capacity × (100 − startSoc)/100)`
  (`ChargingSessionCalculator`, a pure and unit-tested class). The point is OCCUPIED while a session runs and returns to AVAILABLE when it stops.
  A session stops when the user stops it, when the target state of charge is reached (on the next read or scheduler tick), or when the slot ends.

**Scheduler (every 60 s):**
- auto-stop CHARGING sessions that reached the target or whose slot ended;
- cancel PENDING_PAYMENT bookings older than 15 minutes;
- mark CONFIRMED or CHECKED_IN bookings whose slot has ended as COMPLETED;
- send one REMINDER notification 30 minutes before each CONFIRMED booking.

**Notifications:** stored in the `notifications` collection for every booking, payment, refund, check-in, charging, complaint and wallet event.
E-mails are optional and asynchronous.

**Booking rules** (`BookingService`)
- Duration 30–240 minutes in 15-minute steps; the start time must be in the future.
- Amount = `pricePerHour × durationMinutes / 60`, rounded half-up to 2 decimals.
- Conflict check: any booking on the same point with status PENDING_PAYMENT (less than 15 minutes old) or CONFIRMED
  whose interval overlaps `[start, end)` returns 409 `Slot already booked`.
- Cancel: only PENDING_PAYMENT or CONFIRMED bookings, and only more than 30 minutes before the start. A paid booking is refunded
  through the gateway (payment and booking `paymentStatus` both become REFUNDED).
- Scheduled jobs (every 60 s): PENDING_PAYMENT older than 15 minutes becomes CANCELLED; CONFIRMED with `endTime` in the past becomes COMPLETED.
- Mock payment: success makes the booking CONFIRMED / SUCCESS. `simulateFailure: true` stores a FAILED payment and the booking
  stays PENDING_PAYMENT (paymentStatus FAILED), so the user can retry. References look like `TNV-20261009-8F3K2A`.

**MongoDB features**
- Indexes created automatically (`spring.data.mongodb.auto-index-creation=true`): unique `users.email`;
  compound `bookings{pointId, startTime}`, `bookings{userId, startTime}`, `bookings{status, createdAt}`;
  `stations{status, city}`; unique `charging_points{stationId, pointNumber}`; unique `payments.transactionRef`.
- Aggregation pipelines (`MongoTemplate`) for:
  - per-station `totalPoints` / `availablePoints` (`$group` + `$cond`) and `averageRating` / `ratingCount` (`$avg`);
  - dashboard `bookingsByStatus` and `totalRevenue`;
  - revenue per day (`$match` → `$project` with `$dateToString` in server-local time → `$group`, then zero-filled);
  - station utilization (`$group` with conditional `$sum`s for completed, cancelled, paid revenue and booked minutes).
- Booking and payment documents store snapshots of user, station and point names, so reads and aggregations need no joins.

**Security**
- Stateless JWT (HS256 via JJWT 0.12), 24 h expiry, claims `sub` = userId, `email`, `role`; BCrypt password hashes.
- On every request the filter re-checks the user in the database, so a deactivated account loses access immediately (401);
  deactivated users get 403 on login.
- Public: `POST /auth/register|login`, `/public/**`, `GET /stations/**`, `GET /points/**`.
  `/admin/**` requires ADMIN. Everything else requires authentication.
- CORS: `http://localhost:5173`, `http://localhost:8081`, `http://localhost:19006`, `http://192.168.*.*:*`.

**Edge-case behaviour (decided in this service)**
- `GET /stations` without a `status` filter hides INACTIVE stations (ACTIVE and MAINTENANCE are shown). `GET /admin/stations` returns all.
- Bookings can only be made on ACTIVE stations and on points that are not OUT_OF_SERVICE (400 otherwise).
- `GET /bookings/{id}` or cancelling another user's booking returns 403.
- `DELETE /admin/points/{id}` returns 409 if the point still has upcoming active bookings. Duplicate point numbers in a station return 409.
- `todayBookings` on the dashboard counts bookings whose `startTime` is today. `openComplaints` counts OPEN and IN_PROGRESS.
- `totalUsers` and `users` (public stats) count USER-role accounts.
- `POST /payments/mock` with method `WALLET` (kept for backwards compatibility) does not debit the wallet. Its refund
  therefore goes through the mock gateway. Only payments made with `POST /payments/wallet`, which are recorded as wallet debits,
  are refunded to the wallet. Method `RAZORPAY` is rejected on `/payments/mock` (400).
- `/payments/razorpay/verify` and `/wallet/topup/verify` also return 503 when Razorpay is not configured. Verifying a top-up order twice returns 400.
- Session start and stop are also allowed for admins (owner or admin). `GET /bookings/{id}/session` returns 404 when the booking has no session.
- `estimatedMinutesLeft` and `elapsedMinutes` are in real minutes. The starting charge level comes from `startSocPercent` (a random 15–40% if omitted); the target is always 100%.
- Admin `PATCH /admin/bookings/{id}/status` away from CHARGING stops the session and frees the point first.

---

## Tests

`./mvnw test` runs the unit and MockMvc suites below; none of them need MongoDB:
- `BookingServiceTest` (Mockito): amount calculation and rounding; overlap conflicts (including CHECKED_IN and CHARGING); adjacent slots allowed;
  expired-pending slots freed; duration and start-time validation; cancel rules (30-minute cutoff, refund routing, ownership, admin override);
  check-in window, wrong code, unknown code returns 404, and notifications.
- `WalletServiceTest`: atomic debit, insufficient balance returns 400 with nothing recorded, credit, paise conversion.
- `RazorpaySignatureTest`: HMAC against an independently computed vector, tampered inputs, gateway with fake keys or without keys.
- `ChargingSessionCalculatorTest`: energy, state of charge, ETA, cap at target, frozen energy after stop.
- `RefundServiceTest`: refund routing to wallet, Razorpay, Razorpay failure falling back to the wallet, and mock.
- `NotificationServiceTest`: creation, e-mail types, storage failures do not propagate, ownership.
- `AuthServiceTest` (Mockito): register (hashing, normalised email, duplicate returns 409), login (bad credentials return 401, deactivated returns 403),
  change password.
- `SecurityWebMvcTest` (`@WebMvcTest`): no token returns 401, user calling an admin API returns 403, admin returns 200, public stations, validation `details`,
  deactivated-user token rejected, CORS preflight for a LAN origin.
- `KeepAliveSchedulerTest`: the Render keep-alive pinger.

---

## Deployment

The API is deployed on Render as a Docker web service, described by `render.yaml`:

- `Dockerfile` is a two-stage build: Maven + Temurin 17 compiles the jar (`-DskipTests`; tests run in CI or locally), and a slim `eclipse-temurin:17-jre` image runs it with `-XX:MaxRAMPercentage=75 -XX:+UseSerialGC` to fit the free tier's memory.
- `render.yaml` sets the health check to `/api/public/stats`, auto-generates `JWT_SECRET`, and marks `MONGODB_URI`, `CORS_ALLOWED_ORIGINS` and the Razorpay keys as dashboard-only secrets (`sync: false`), so nothing sensitive is committed.
- `server.port=${PORT:8080}` lets Render inject the port.

### Keeping the Render deployment awake

Render's free plan spins a web service down after 15 minutes without traffic, and the
next request then waits about a minute for a cold start. Two pingers prevent that:

| | What | Setup |
|---|---|---|
| **In the app** | `KeepAliveScheduler` calls `GET /api/public/ping` on the service's own public URL every 10 minutes | None on Render — it uses `RENDER_EXTERNAL_URL`, which Render sets automatically. Locally it is off |
| **GitHub Actions** | `.github/workflows/keep-alive.yml` calls the same endpoint every 10 minutes — this also wakes the service after a redeploy or restart, which the app can't do for itself | None — it pings `https://terranova-backend-61q4.onrender.com` by default. To change it, add a repository variable `BACKEND_URL` (Settings → Secrets and variables → Actions → Variables) |

`/api/public/ping` is public and touches no database, so it is cheap to call.

Overrides: `KEEPALIVE_URL` (ping a different address) and `KEEPALIVE_INTERVAL_MS`
(default `600000`, keep it under 15 minutes).

Free-plan limit: Render gives 750 free instance hours per month per workspace. One
service kept awake all month uses ~744, so this is fine for one service, but other
free services in the same workspace share that allowance.

---

## Limitations and roadmap

- **Charging is simulated.** There is no OCPP or hardware integration; `ChargingSessionCalculator` models energy delivery from the point's rated power and `SESSION_SPEED`. Talking to real chargers is the obvious next step.
- **Razorpay is test-mode only.** Live keys would work with the same code, but webhooks are not handled; payment state depends on the client calling `verify`. Adding a webhook endpoint would make confirmation independent of the browser.
- **Single-instance scheduler.** `BookingScheduler` and `KeepAliveScheduler` assume one running instance. Horizontal scaling would need a distributed lock (for example ShedLock) or a leader election.
- **Development JWT secret fallback.** When `JWT_SECRET` is unset the app uses a built-in development key. It must be set in any shared deployment (Render generates one automatically via `render.yaml`).
- **Seeded demo credentials** are public in this repository and should be disabled (`SEED_ENABLED=false`) or rotated outside of demos.
- **Tests cover services and security, not repositories.** Aggregation pipelines in `ReportService` and `StationService` are exercised manually; Testcontainers-based integration tests would close that gap.
- **No OpenAPI document yet.** The endpoint table above is maintained by hand; `springdoc-openapi` would generate it from the controllers.

---

## Author

Built by [Shraddha](https://github.com/shraddha1727).
