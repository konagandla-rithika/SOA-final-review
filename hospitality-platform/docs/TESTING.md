# Manual test plan

Run `scripts/demo.sh` for the happy path, or work through these by hand.

| # | Scenario | Steps | Expected |
|---|---|---|---|
| T-01 | Login issues a token | POST `/api/auth/login` as `admin` | 200, `accessToken` present, `role: ADMIN` |
| T-02 | Wrong password | Same with a bad password | 401, message identical to unknown-user case |
| T-03 | No token | GET `/api/rooms` with no header | 401 from the gateway |
| T-04 | Tampered token | Change one character of the signature | 401 "Invalid token" |
| T-05 | Expired token | Set `expiry-seconds: 1`, wait, retry | 401 "Token has expired" |
| T-06 | Role enforcement | POST `/api/rooms` with a GUEST token | 403 |
| T-07 | Inventory is back-of-house | GET `/api/inventory` with a GUEST token | 403 |
| T-08 | Header spoofing | Send `X-User-Role: ADMIN` with a GUEST token | 403 — the gateway strips it |
| T-09 | Self-service escalation | POST `/api/auth/register` with `"role":"ADMIN"` | 201 but the account is GUEST |
| T-10 | Availability | GET availability for a future range | Only sellable, unbooked rooms |
| T-11 | Booking | POST a reservation for a free room | 201, `totalAmount` > 0, status CONFIRMED |
| T-12 | Double booking | Repeat T-11 with an overlapping range | 409 |
| T-13 | Adjacent booking | Book `checkIn` = previous `checkOut` | 201 — half-open interval |
| T-14 | Past date | Book with `checkIn` = yesterday | 400 |
| T-15 | Over capacity | Book a SINGLE for 4 guests | 400 |
| T-16 | Check-in / check-out | Check in, then out | Room goes OCCUPIED then CLEANING |
| T-17 | Illegal transition | Check out a CONFIRMED booking | 409 |
| T-18 | Guest isolation | GET another guest's reservation id | 404 |
| T-19 | Cancellation frees dates | Cancel, then rebook the same range | 201 |
| T-20 | Stock consume | Consume 5 towels | Quantity drops, movement recorded |
| T-21 | Negative stock | Consume more than on hand | 409 |
| T-22 | Low stock report | GET `/api/inventory/low-stock` | Disinfectant (14 ≤ 20) is listed |
| T-23 | Dynamic pricing | Quote a Friday night vs a Tuesday night | Friday is dearer |
| T-24 | Pricing outage | Stop pricing-service, then book | 201 at base rate; warning logged |
| T-25 | Discovery | Open `http://localhost:8761` | Five instances listed UP |
| T-26 | Stock automation | Check a guest out, then GET `/api/inventory` | Towels, soap, shampoo, water drop by guests x nights; movements carry reason `Stay <code> check-out` |
| T-27 | Idempotency | POST the same `consume-stay` twice | Second call returns `alreadyProcessed: true`, stock unchanged |
| T-28 | Replenishment | GET `/api/inventory/replenishment?onlyActionable=true` | Low items listed with days of cover, order quantity and cost |

## Automated tests (`mvn test`)

| Module | Test class | Kind | What it proves |
|---|---|---|---|
| pricing-service | `PricingEngineTest` | unit | rate rules, bounds, invalid ranges |
| api-gateway | `RouteAuthorizationTest` | unit | role matrix per route |
| api-gateway | `JwtValidatorTest` | unit | good, forged, wrong-issuer, expired, short-secret tokens |
| api-gateway | `JwtAuthenticationFilterTest` | unit (mock exchange) | 401 missing/expired/garbage, 403 wrong role, identity headers, spoof stripping, public paths, CORS pre-flight |
| api-gateway | `InternalTokenFilterTest` | unit | internal token stamped and overwritten |
| auth-service | `JwtTokenProviderTest` | unit | claims round trip, expiry, issuer, tampering |
| auth-service | `AuthApiIntegrationTest` | `@SpringBootTest` + MockMvc | register, login, role escalation guard, 401/409/400, admin-only user creation, token validation, direct-call 403 |
| room-service | `RoomServiceApiIntegrationTest` | `@SpringBootTest` + MockMvc | room CRUD, validation, duplicates, stock receive/consume, negative stock, low-stock, movement audit, delete |
| room-service | `RoomResponseContractTest` | contract (provider) | `RoomResponse` still provides every field in `contracts/room-response.json` |
| room-service | `StayConsumptionServiceTest` | unit (Mockito) | per-stay quantities, rounding, shortfall without negative stock, idempotent repeat, unknown SKUs |
| room-service | `ReplenishmentServiceTest` | unit (Mockito) | days of cover, WARNING before reorder level, order quantity and cost, filtering and ordering |
| room-service | `StockAutomationApiIntegrationTest` | `@SpringBootTest` + MockMvc | check-out deduction end to end, retry changes nothing, audit trail reason, 400 validation, 403 without token, replenishment report |
| reservation-service | `RoomClientContractTest` | contract (consumer) | `RoomDto` reads the agreed payload |
| reservation-service | `ReservationServiceTest` | unit | date validation, ownership, check-out triggers the stock deduction, check-out survives a stock-service failure |
| reservation-service | `ReservationApiIntegrationTest` | `@SpringBootTest` + MockMvc | booking, pricing fallback, overlap 409, half-open stays, 400/403/404/503, cancel releases dates, concurrent double-booking yields one 201 and one 409 |

Integration tests run with Eureka disabled and the outbound Feign clients mocked, so
nothing else has to be running.

## Extra manual checks

- Calling `http://localhost:8082/api/rooms` directly (bypassing the gateway) returns 403.
- Two simultaneous `POST /api/reservations` for the same room and dates: exactly one 201, one 409.
