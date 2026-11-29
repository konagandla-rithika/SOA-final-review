# Hospitality Inventory Control & Dynamic Room Reservation Platform

A Spring Boot / Spring Cloud microservices backend for a hotel: room catalogue and
consumable stock control, a double-booking-proof reservation calendar, a dynamic rate
engine, JWT authentication and an API gateway with service discovery.

## Services

| Module | Port | Responsibility |
|---|---|---|
| `discovery-server` | 8761 | Eureka registry |
| `api-gateway` | 8080 | Single entry point: routing, JWT verification, role rules, CORS |
| `auth-service` | 8081 | Users, BCrypt credentials, roles, token issuance |
| `room-service` | 8082 | Room catalogue, housekeeping state, stock items and movements |
| `reservation-service` | 8083 | Booking calendar, availability, check-in/out, cancellation |
| `pricing-service` | 8084 | Nightly dynamic rate engine |

Only port 8080 is meant to be called by clients.

## Requirements

- JDK 17 or newer
- Maven 3.8+
- `curl` and `jq` for the demo script (optional)

## Run it

```bash
mvn clean install -DskipTests     # build all six modules
./scripts/run-all.sh              # start in dependency order, logs land in ./logs
./scripts/demo.sh                 # end-to-end walkthrough
./scripts/stop-all.sh
```

Or start modules individually, registry first:

```bash
cd discovery-server && mvn spring-boot:run
cd auth-service     && mvn spring-boot:run
cd room-service     && mvn spring-boot:run
cd pricing-service  && mvn spring-boot:run
cd reservation-service && mvn spring-boot:run
cd api-gateway      && mvn spring-boot:run
```

Check `http://localhost:8761` — five clients should show as UP before you call the API.

## Run it in Docker, or deploy it to AWS

```bash
docker compose up --build                       # whole stack + PostgreSQL on http://localhost:8080
cd infra/terraform && terraform init && terraform apply   # ECR + RDS PostgreSQL + EC2 + Elastic IP
./scripts/aws-deploy.sh                         # build, push to ECR, restart on EC2 via SSM
```

Full guide, architecture and limitations: `docs/DEPLOYMENT.md`.

## New in Review 3: stay-driven stock automation

Closes the gap between the two halves of the platform (reservations and inventory):

- **Automatic deduction at check-out.** `reservation-service` calls `room-service`
  (`POST /api/inventory/consume-stay`, Feign + circuit breaker fallback) with the stay's guests and
  nights. Linen, toiletries, minibar water and cleaning supplies are deducted using a configurable
  consumption profile, each as an auditable stock movement. The call is idempotent per reservation
  and a stock problem never blocks the check-out.
- **Replenishment forecasting.** `GET /api/inventory/replenishment` turns real consumption into
  days of cover, an urgency level and a suggested order quantity and cost, so staff are warned
  *before* the fixed reorder level is crossed.

## Seeded demo accounts

| Username | Password | Role |
|---|---|---|
| `admin` | `Admin@12345` | ADMIN |
| `frontdesk` | `Staff@12345` | STAFF |
| `guest1` | `Guest@12345` | GUEST |

Five rooms and five stock items are seeded too (one item is deliberately below its
reorder level so the low-stock report has something in it).

## Quick start with curl

```bash
TOKEN=$(curl -s -X POST http://localhost:8080/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"guest1","password":"Guest@12345"}' | jq -r .accessToken)

curl "http://localhost:8080/api/reservations/availability?checkIn=2026-10-02&checkOut=2026-10-05" \
  -H "Authorization: Bearer $TOKEN"

curl -X POST http://localhost:8080/api/reservations \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"roomId":2,"checkIn":"2026-10-02","checkOut":"2026-10-05","guests":2}'
```

## How this maps to the assessment rubric (Review 2)

| # | Criterion | Where it is evidenced |
|---|---|---|
| 1 | Microservice implementation, service discovery and configuration | Six modules (`discovery-server`, `api-gateway`, `auth-service`, `room-service`, `reservation-service`, `pricing-service`). Eureka server and clients, `lb://` routing, Feign clients addressed by service name, all hosts/ports/secrets externalised (`EUREKA_URL`, `JWT_SECRET`, `INTERNAL_TOKEN`), pricing rules in config, a `GlobalExceptionHandler` in every service. |
| 2 | JWT authentication and security | `JwtTokenProvider` (HS256, issuer, expiry, role and user-id claims, BCrypt 12 passwords), gateway `JwtValidator` + `JwtAuthenticationFilter` (distinct 401 for missing / expired / invalid, 403 for wrong role), `RouteAuthorization` role matrix, role and ownership re-checks inside services, spoofed `X-User-*` headers stripped, `InternalAuthFilter` blocks direct calls that bypass the gateway, explicit CORS. |
| 3 | API gateway and service integration | Five explicit gateway routes with Eureka load balancing, global auth filter ahead of routing, internal-token stamping, Feign calls with timeouts, Resilience4j circuit breaker with fallback factories (`RoomClientFallbackFactory`, `PricingClientFallbackFactory`), base-rate fallback when pricing is down, 503 when room-service is down. |
| 4 | Testing, validation and demonstration | JUnit 5 + AssertJ + Spring Boot Test + MockMvc. Unit tests (pricing engine, JWT, route rules, gateway filters, reservation rules), integration tests for auth, room/inventory and reservation APIs (positive and negative cases, including a concurrent double-booking test), contract tests between room-service and reservation-service, Bean Validation on every request DTO, and `scripts/demo.sh` for the end-to-end demo. See `docs/TESTING.md`. |
| 5 | Implementation of Review 1 tasks | Map each Review 1 task to a module and its commits in the table below. |

## How this maps to the Review 3 rubric

| Criterion | Where it is evidenced |
|---|---|
| Complete implementation and functionality | Six services plus PostgreSQL persistence (`application-postgres.yml`, one schema per service), full booking, stay and inventory workflows, `scripts/demo.sh` runs them end to end |
| New feature and integration | Stay-driven stock automation and replenishment forecasting (above): reservation-service to room-service over Feign with resilience, exposed through the existing gateway and role rules |
| Code quality, testing, validation | Bean Validation on the new request, idempotency and clamping rules, exception-safe integration, new unit + integration tests (`docs/TESTING.md`), CI runs `mvn verify` |
| Cloud deployment and infrastructure | `Dockerfile`, `docker-compose.yml`, Terraform for ECR/RDS/EC2/EIP/IAM/security groups (`infra/terraform`), `scripts/aws-deploy.sh`, GitHub Actions workflows, public URL from `terraform output app_url` |
| Demonstration, GitHub, viva | `docs/DEPLOYMENT.md`, `docs/API.md`, `docs/ARCHITECTURE.md`; fill in the team table below with real commits per member |

## Team contributions

Fill this in before submission and make sure each person has commits under their own name,
works on feature branches and merges through pull requests.

| Member | Responsibility | Modules / files |
|---|---|---|
| _name 1_ | Discovery server, API gateway, JWT filter | `discovery-server`, `api-gateway` |
| _name 2_ | Auth service, security configuration | `auth-service` |
| _name 3_ | Room and inventory service | `room-service` |
| _name 4_ | Reservation and pricing services, tests | `reservation-service`, `pricing-service` |

## Design notes worth defending in a viva

- **Half-open stay intervals.** `[checkIn, checkOut)`, so a same-day check-out/check-in pair
  is not a clash. The overlap query is in `ReservationRepository.findOverlapping`.
- **Housekeeping state ≠ availability.** A room can be `AVAILABLE` today and still unbookable
  next week. Neither fact derives from the other, which is why they live in different services.
- **Rooms and stock share a service on purpose.** Both are physical hotel assets maintained by
  the same staff in the same shift. Splitting them would create two chatty services with no
  independent lifecycle.
- **Availability is *not* its own service.** It is derived from the reservation calendar;
  separating it would spread the no-double-booking invariant across two databases.
- **Graceful degradation.** If pricing-service is down, bookings still complete at base rate.
  If room-service is down, bookings are refused with 503 rather than written against a room
  that could not be verified — an unverifiable write is worse than a failed one.
- **Optimistic locking** (`@Version`) on rooms and stock items stops lost updates.
- **Double-booking guard.** `ReservationService.create` takes a pessimistic write lock on a
  per-room `RoomLock` row before the overlap check, so concurrent bookings of one room are
  serialised.

## Documentation

- `docs/REQUIREMENTS.md` — problem analysis and requirement specification
- `docs/ARCHITECTURE.md` — service decomposition, discovery, gateway and JWT design
- `docs/API.md` — full endpoint reference with roles and error shapes
- `docs/TESTING.md` — 25-case manual test plan plus the automated pricing tests

## Not production-ready as-is

H2 in-memory databases in the default (local) profile (data is lost on restart; Docker and AWS use PostgreSQL), a shared symmetric JWT secret committed as
a default, no refresh tokens or revocation, and no TLS. `docs/ARCHITECTURE.md` §5 lists each
limitation and what would replace it. `scripts/run-all.sh` generates a random `JWT_SECRET` and `INTERNAL_TOKEN` per run; set
both yourself if you start modules individually outside the script.
