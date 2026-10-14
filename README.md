# TERRANOVA Backend

REST API for **TERRANOVA – Smart EV Charging & Station Management System**.
Java 17 · Spring Boot 3.5 · Spring Data MongoDB · Spring Security (stateless JWT + BCrypt).

The API follows the shared contract in [`../API_CONTRACT.md`](../API_CONTRACT.md), which the web
(`terranova-web`) and mobile (`terranova-mobile`) clients also use.

---

## 1. Prerequisites

| Tool | Version | Notes |
|---|---|---|
| JDK | 17+ | `java -version` |
| Maven | not needed | use the bundled wrapper `./mvnw` (Windows: `mvnw.cmd`) |
| MongoDB | 6.x / 7.x / 8.x | local install, portable zip, Docker or MongoDB Atlas |

### Running MongoDB

**Option A – local MongoDB Community Server (Windows installer)**
Install from https://www.mongodb.com/try/download/community with "Run as a service" ticked.
It listens on `mongodb://localhost:27017`, which is the app's default.

**Option B – portable zip (no admin rights)**
```bash
# download mongodb-windows-x86_64-7.0.x.zip from https://fastdl.mongodb.org/windows/ and unzip it
mkdir -p ~/mongo-data
./mongodb-win32-x86_64-windows-7.0.25/bin/mongod.exe --dbpath ~/mongo-data --port 27017
```

**Option C – Docker**
```bash
docker run -d --name terranova-mongo -p 27017:27017 mongo:7
```

**Option D – MongoDB Atlas (cloud)**
Create a free cluster, add a database user and allow your IP, then set
`MONGODB_URI=mongodb+srv://<user>:<pass>@<cluster>.mongodb.net/terranova?retryWrites=true&w=majority`.

---

## 2. Configuration (`.env` file or environment variables)

Copy `.env.example` to `.env` in this folder (it is gitignored) and fill in what you need. The app loads it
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
| `CORS_ALLOWED_ORIGINS` | *(empty)* | Extra comma-separated origin patterns in addition to the contract's list |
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

## 3. Build, test and run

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

## 4. Demo credentials (seeded)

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

## 5. Endpoint overview

All paths are prefixed with `/api`. Full request and response shapes are in `API_CONTRACT.md`.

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

Errors always use the contract format:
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

## 6. Architecture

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

**Behaviour the contract leaves open**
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

## 7. Tests

`./mvnw test` runs 77 tests, none of which need MongoDB:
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

## Keeping the Render deployment awake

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
service kept awake all month uses ~744, so this is fine for one service — but other
free services in the same workspace share that allowance.
