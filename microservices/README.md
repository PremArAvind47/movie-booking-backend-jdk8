# Cinema microservices (Block 2: steps 9 to 15 and 24, production style)

A small but production-shaped Spring Cloud system: 5 business services (incl. login), 3 platform services, and Kafka (the message box).
**No database and no AI on purpose**: the data is hardcoded and kept in memory, so you can study
the microservice parts only. It lives next to the AI app of this repo but is a **separate project**
(own `pom.xml`, Spring Boot 4.0.9 + Spring Cloud 2025.1.4, Java 21).

## The picture

```
                  client (browser, app, curl)
                              |
                              v
                     +-----------------+   "where is booking-service?"    +--------------------+
                     |   api-gateway   |--------------------------------->| discovery-server   |
                     |   :8080         |                                   | (Eureka)   :8761   |
                     +-----------------+                                   +--------------------+
            /api/v1/movies /      \ /api/v1/bookings                         ^   ^   ^   ^
                          v        v                                         |   |   |   |  every service
              +---------------+   +------------------+   Feign              |   |   |   |  registers itself
              | movie-service |<--| booking-service  |---------+            |   |   |   |
              |   :8081       |   |   :8082          |         v            |   |   |   |
              +---------------+   +------------------+   +-----------------+    (all services)
                  (internal:              (the boss of      | payment-service |
               /reservations)             a booking)        |  :8083 internal |
                                                            +-----------------+
              +----------------+
              | config-server  |  gives every service its settings from config-repo/
              |   :8888        |
              +----------------+

   booking-service ---- message "booking confirmed" ----> [ Kafka :9092, topic booking-events ] ----> notification-service :8084
   (sends and goes on, does not wait for anyone)           (keeps the messages)                       (reads when it is ready)
```

| App | Port | Job |
|---|---|---|
| `config-server` | 8888 | keeps the settings of all services (`config-repo/`) |
| `discovery-server` | 8761 | Eureka: the phone book (services register, others look them up by name) |
| `api-gateway` | 8080 | the only front door; adds the request id; routes `/api/v1/movies/**`, `/api/v1/bookings/**`, `/api/v1/auth/**`; checks the login token for bookings |
| `movie-service` | 8081 | movies, free seats, reserve / release seats |
| `booking-service` | 8082 | creates bookings: calls movie-service and payment-service with OpenFeign |
| `payment-service` | 8083 | approves or declines a payment (hardcoded rule) |
| `auth-service` | 8085 | login: `POST /api/v1/auth/login` gives a signed token (JWT). Demo users: `user`/`user123` and `ravi`/`ravi123` (USER), `admin`/`admin123` (ADMIN) |
| `notification-service` | 8084 | reads "booking confirmed" messages from Kafka and "sends" the notification (a log line). Has no API, nobody calls it |
| Kafka (`apache/kafka`) | 9092 | the message box: topic `booking-events` (3 partitions). Not a Spring app; runs in Docker |
| `platform-starter` | (library) | shared code: request id filter, one error format. No business logic |

## How a booking works (orchestration)

`booking-service` is the boss. For `POST /api/v1/bookings`:

1. ask movie-service for the movie and price
2. reserve the seats (movie-service)
3. charge the payment (payment-service)
4. if the payment is **declined** or payment-service is **down**: **release the seats** (the "undo", called compensation)
5. save the booking: `CONFIRMED`, `PAYMENT_DECLINED`, `FAILED`, or `NEEDS_ATTENTION` (even the undo failed)
6. if `CONFIRMED`: put a `BOOKING_CONFIRMED` message in Kafka (fire and forget). notification-service reads it later. If Kafka is down, the booking still works (the message is lost and logged)

Hardcoded rules to play with: Avengers 250, Batman 200, Dune 300 rupees per seat. Free seats: 42, 7, 120.
A payment above 1000 rupees is declined (for example 5 seats of Dune = 1500).

## Run it

**With Docker (one command):**
```
cd microservices
docker compose up --build
```
The gateway is at http://localhost:8080 (set `GATEWAY_PORT=9090` first if port 8080 is used by the AI app).
Eureka dashboard: http://localhost:8761.

**Without Docker for the apps** (needs Java 21 and Maven; on Windows use Git Bash for the scripts).
Kafka itself still runs in Docker; start it first (about 20 seconds) in its own folder:
```
cd microservices/kafka
docker compose up -d
cd ..
mvn package -DskipTests
./scripts/run-local.sh        # starts the 8 apps in the right order
./scripts/smoke-test.sh       # 12 end-to-end checks through the gateway
./scripts/stop-local.sh
```

## Things to try

```
curl localhost:8080/api/v1/movies                       # public, no login needed
# login first, keep the token (admin sees everything, user only own bookings)
TOKEN=$(curl -s -H "Content-Type: application/json" -d '{"username":"user","password":"user123"}' localhost:8080/api/v1/auth/login | sed 's/.*"token":"\([^"]*\)".*/\1/')
curl -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d '{"movieId":2,"seats":2}' localhost:8080/api/v1/bookings
curl -H "Authorization: Bearer $TOKEN" localhost:8080/api/v1/bookings   # 403: only ADMIN lists all bookings
```

**Security (step 24).** No token = 401; a fake, changed or expired token = 401; a USER who lists all bookings or reads another user's booking = 403; ADMIN may do both. `scripts/smoke-test.sh` checks all of it. Try the same on booking-service directly (`localhost:8082`): it checks the token again.

1. **Payment declined, seats come back.** Book 5 seats of Dune (`"movieId":3,"seats":5`): HTTP 402. Check `GET /api/v1/movies/3`: still 120 free seats.
2. **A service dies.** Stop payment-service (`docker compose stop payment-service`). Book: HTTP 503 `PAYMENT_SERVICE_UNAVAILABLE`, and the seats are released. After a few failures the **circuit opens** and answers fail in about 25 ms (no waiting). Start it again: bookings work again by themselves.
3. **Gateway when a service is gone.** Stop movie-service and call `GET /api/v1/movies`: HTTP 503 in the standard error format.
4. **Change a setting without a restart.** Edit `config-repo/booking-service.properties` (`booking.max-seats-per-booking=2`), then `curl -X POST <booking-service>:8082/actuator/refresh` (with Docker the business services are not published; use `docker compose exec booking-service wget -qO- --post-data= http://localhost:8082/actuator/refresh`). Booking 3 seats now gives `TOO_MANY_SEATS`.
5. **Follow one request through all services.** `curl -H "X-Request-Id: my-test-1" ...` then search the logs: `docker compose logs | grep my-test-1` shows the same id in gateway, booking, movie and payment.
6. **Internal APIs are hidden.** `GET /api/v1/reservations/x` and `POST /api/v1/payments` at the gateway: 404 `ROUTE_NOT_FOUND`.
7. **See the messages.** Book once, then look at `logs-local/notification-service.log` (or `docker compose logs notification-service`): `NOTIFICATION to customer: booking ... confirmed`, with the same request id as the booking. The message comes out of Kafka, not from a direct call.
8. **The reader is down, the message waits.** Stop notification-service, make 3 bookings (they still work, about 50 ms), start it again: it reads exactly those 3 messages. (With the Java-process way: stop it with `kill`, start it with `java -jar notification-service/target/notification-service-0.0.1-SNAPSHOT.jar`.)
9. **Kafka is down.** Stop Kafka. Bookings still give 201 but each is about 2 s slower (the sender waits up to `max.block.ms=2000` for the broker), and the log shows `EVENT NOT SENT`. Those messages are lost. Start Kafka: the next booking is sent and read.
10. **Order.** Messages with the same key (the booking id) go to the same partition and keep their order. Messages in different partitions can arrive in a different order (you will see this when you make several bookings quickly).

## What is "production style" here, and where to find it

| Practice | Where |
|---|---|
| Service discovery by name, no host or port in the code | `discovery-server`, `@FeignClient(name = "movie-service")`, `lb://` routes in `config-repo/api-gateway.properties` |
| Central settings, change without restart | `config-server`, `config-repo/`, `@RefreshScope` in `BookingRules` and `PaymentRules` |
| One public front door, internal APIs hidden | `config-repo/api-gateway.properties` (only 2 routes) and Docker ports (only the gateway is published) |
| Circuit breaker, timeouts, fallback | the `resilience4j.*` keys in `config-repo/booking-service.properties`, `*FallbackFactory` |
| Retries only where safe | Feign retry works because every call is **idempotent** (booking id as key); the gateway retries **GET only** |
| Undo of a half-done booking (saga) | `BookingService.fail(...)` |
| Business errors do not trip the circuit breaker | `ignoreExceptions(ApiException.class)` + `DownstreamErrorDecoder` (4xx = answer, 5xx = failure) |
| Request id across services and in every log line | `RequestIdGlobalFilter` (gateway), `RequestIdFilter` (platform-starter), log pattern in `config-repo/application.properties` |
| One error JSON format everywhere (also from the gateway) | `GlobalExceptionHandler`, `GatewayErrorHandler` |
| Health checks, graceful shutdown | Actuator `/actuator/health/readiness`, `server.shutdown: graceful`, Docker `healthcheck` and start order |
| Small container, not root, memory aware | `Dockerfile` |
| Versioned URLs `/api/v1/...`, validation, no stack trace to the client | controllers, `platform-starter` |
| Messages between services (event, fire and forget) | `BookingEventPublisher` (sender), `BookingEventListener` (reader), `KafkaTopicConfig` in both services, the `spring.kafka.*` keys in `config-repo/booking-service.properties` and `notification-service.properties` |
| A reader that is safe to repeat (Kafka can deliver twice) | `BookingEventListener`: remembers the last 1000 `eventId`s |
| A broken message does not block the topic | `BookingEventListener`: logs `SKIPPED unreadable message` and goes on |
| Request id also across Kafka | sender puts it in a message header, reader puts it in the log context |
| Login, token check, roles | `auth-service` (`SecurityConfig`, `TokenService`), `api-gateway/SecurityConfig` (checks the token), `booking-service/SecurityConfig` (checks it again + roles) |
| Who booked: customer id in the booking and in the Kafka message | `BookingController` reads the token, `BookingService.book(request, customerId)`, `BookingEvent.customerId` |
| Fast tests of the logic, no network, no broker | `*Test.java` (42 tests) |

## Demo settings you must change for production

- Eureka: `eureka.server.enable-self-preservation=false`, `eureka.server.use-read-only-response-cache=false`, short leases and fetch intervals (`config-repo/application.properties`, `discovery-server`). They make changes visible in seconds. In production keep the safe defaults.
- Spring Cloud LoadBalancer cache `ttl: 5s` (default 35 s).
- Ports 8761 and 8888 are published only for learning.

## What is NOT here (on purpose) and what a real company adds

- **Security, what is done (Block 2 step 24):** login with a signed JWT (HS256, 15 minutes), checked at the gateway AND again in booking-service, roles USER / ADMIN, a USER sees only their own booking, passwords stored as BCrypt hashes, same error JSON for 401/403, no cookies so CSRF is switched off on purpose.
- **Security, what is NOT done (honest):** the signing secret is one shared string in `config-repo/application.properties` (anyone who knows it can forge a token: I tested that a token made with the dev secret is accepted; a real system uses a key pair, where only the login service holds the private key, or a vault); two demo users in memory (no database, no password rules, no lock after many wrong passwords, no refresh token, no logout/revoke); movie-service, payment-service and the internal calls between services are still open (no token, they rely on 'not reachable from outside'); Config Server, Eureka and Actuator (`/actuator/**`, including `refresh`) are open; no HTTPS; no rate limit on login (needs Redis); `GET /api/v1/movies` is public on purpose.
- **Databases**: each service gets its own database. Data here is in memory and is lost on restart.
- **Redis** for caching and rate limiting (Block 2 step 15, Redis part skipped for now).
- **Kafka, what a real company adds:** the **outbox** pattern (save the booking and the message in ONE database transaction, then send; today a crash right after saving loses the message); a **dead letter topic** (a broken message is only logged and skipped now); a **database** for the "already seen" ids (they are lost on restart); 3 or more brokers with replication (here one broker, one copy); a **schema** for the message (here plain JSON, and the two services keep their own copy of the record); security (no login, no TLS); monitoring of the consumer **lag** (a Grafana panel is not added).
- **Metrics and tracing dashboards** (Prometheus, Grafana, distributed tracing): Block 2 step 18.
- **Kubernetes**: on Kubernetes many companies use its own Services and ConfigMaps instead of Eureka and Config Server. This project uses Spring Cloud on purpose, to learn those parts.
- Several copies of each service, a shared library repository, contract tests, a CI pipeline for these modules.

## Honest status

- Checked as plain Java processes: all 42 unit tests, the 22 smoke checks (12 old + 10 for login and roles), the outage demos and the live settings change.
- Kafka part: tested against a **real Kafka 4.1.2 broker** (started from the Apache download, same listener settings as the compose files, auto-create off) with all 7 apps: bookings arrive as notifications, the request id crosses Kafka, a stopped reader catches up, Kafka down does not fail bookings (2 s slower), a repeated and a broken message are skipped. **Not tested:** the `apache/kafka` Docker image itself (no Docker engine there): if `docker compose up` shows a Kafka problem, look at the `kafka` service environment first.
- Found while testing: a reader that starts BEFORE its topic exists made the broker create the topic with 1 partition, and the reader did not see the 3 partitions for up to 5 minutes (messages in partition 2 were not read). Fix: both services declare the topic (`KafkaTopicConfig`), and the broker has auto-create off.
- Security part: tested with a real run of all 8 apps and a real Kafka broker: login, 401 for no / fake / changed / expired / wrong-issuer / wrong-secret token, 403 for wrong role and for another user's booking, direct call to booking-service without token = 401, the notification log shows the customer (`NOTIFICATION to user: ...`). Found while testing: Spring Security 7 adds an authority `FACTOR_PASSWORD` to a logged-in user; it first leaked into the token's `roles`, now only `ROLE_*` authorities go in (unit test added). Not tested in a browser or in Docker (`auth-service` was added to `docker-compose.yml`, only `docker compose config` was run).
- `Dockerfile` and `docker-compose.yml` were checked for syntax (`docker compose config`) but **not started** where this was written (no Docker engine there). If `docker compose up --build` shows a problem, that is the first place to look.
- I do not know the internal systems of large companies. This follows widely used industry patterns.
