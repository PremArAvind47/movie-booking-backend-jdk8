# Payment security (Block 2 step 26): a bank-style LEARNING version

**Honest first:** I do not know the real code or internal systems of any bank. This follows public ideas
(OWASP Top 10 / ASVS, the PCI DSS idea "never keep card data", least privilege, audit trails).
A learning project can NOT be called "secure": real banks add audits, penetration tests, compliance
teams, hardware key stores and regulators. Treat this as "the right habits in small code".

## What each rule protects (and where it is in the code)

| Rule | What it stops | Where |
|---|---|---|
| Money = whole **paise** (`long`) + currency, never `double` | rounding errors (0.1 + 0.2), wrong currency | `PaymentRequest`, `Ledger`, booking converts rupees x 100 |
| Payment **state machine** (CREATED, AUTHORIZED, CAPTURED, DECLINED, REFUNDED) | a refund of a payment that never happened, a declined payment becoming paid | `PaymentStatus.canMoveTo`, `Payment.moveTo` |
| **Idempotency key** (`paymentKey`), same key + other data = 409 | charging twice after a retry; a reused key hiding another payment | `PaymentService.pay / repeat` |
| **Limit** per payment and **velocity** check (10 new payments per customer per minute) | one huge payment, a stolen account used again and again | `PaymentRules`, `PaymentService.declineReason` (settings in `config-repo/payment-service.properties`) |
| **Double-entry ledger**: every move = one debit + one credit, lines never changed | money that appears or disappears; "where did the money go?" | `Ledger` (all balances together are always 0, `isBalanced()`) |
| **Audit trail with a hash chain** (who, what, when, request id) | someone quietly editing history | `AuditTrail` (`/api/v1/audit/verify` finds the first changed line) |
| **No card data**: no card field, unknown fields are refused (`cardNumber` gives 400) | card numbers in our logs and memory | `PaymentRequest`, `spring.jackson.deserialization.fail-on-unknown-properties=true` |
| **Masked logs** (`ra***`) | personal data in log files | `Mask` |
| payment-service needs a **SERVICE token**; a person (USER or ADMIN) cannot create a payment | anyone inside the network calling the payment API | `payment-service/SecurityConfig` |
| booking-service gets its token with its **own client id + secret** (5 minutes, kept and reused) | a shared "magic" header; a stolen token living for hours | `auth-service/ServiceTokenController`, `ServiceClients`, `booking-service/ServiceTokenProvider` |
| ledger and audit: **ADMIN only**; refund: SERVICE or ADMIN | normal users reading money data | `payment-service/SecurityConfig` |
| A downstream 401/403 becomes **502 INTERNAL_AUTH_FAILED** for the customer | the customer thinking their own login is wrong | `DownstreamErrorDecoder` |
| **Config Server** and **Eureka** need a password | anybody reading all settings (and the demo secret), or registering a fake service | `config-server/SecurityConfig`, `discovery-server/SecurityConfig`, `spring.cloud.config.username` in each service |
| `/actuator/refresh` only on booking + payment and only for **ADMIN**; not exposed anywhere else | anybody changing the limits | `management.endpoints.web.exposure.include`, the two `SecurityConfig` files |
| Safe response headers (`Cache-Control: no-store`, `nosniff`, `X-Frame-Options: DENY`) | payment answers kept in a cache, content sniffing, clickjacking | Spring Security defaults |
| Only the gateway is public; payments, ledger, audit and the service login have **no gateway route** | reaching internal APIs from the internet | `config-repo/api-gateway.properties` |

## How to see it

```
cd microservices
mvn package -DskipTests
bash scripts/run-local.sh          # wait about 40 s
bash scripts/smoke-test.sh         # the whole system through the gateway (23 checks)
bash scripts/security-test.sh      # the payment security checks (32 checks, direct calls)
```

Look at the money by hand (port 8083 is not public; an ADMIN token is needed):
```
TOKEN=$(curl -s -X POST localhost:8080/api/v1/auth/login -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"admin123"}' | sed -n 's/.*"token":"\([^"]*\)".*/\1/p')
curl -H "Authorization: Bearer $TOKEN" localhost:8083/api/v1/ledger/balances
curl -H "Authorization: Bearer $TOKEN" localhost:8083/api/v1/audit/verify
```

## Threat model in 8 lines (who could do what, and what stops them)

1. **A stranger on the internet** calls `/api/v1/bookings`: the gateway refuses without a token. Payment APIs have no route.
2. **A logged-in customer** tries to read someone else's booking: 403 `NOT_YOUR_BOOKING`. Tries payment-service directly: 403.
3. **A program inside the network** calls payment-service: needs a SERVICE token; getting one needs the client secret.
4. **A retry or a double click**: the same payment key returns the first result, money moves once.
5. **A hacked customer account** pays again and again: the velocity check declines after 10 per minute.
6. **A developer changes history**: the audit chain breaks at that line (`/audit/verify`).
7. **A bug moves money wrongly**: the ledger no longer balances; `/ledger/balances` shows `balanced:false`.
8. **Somebody changes settings**: Config Server needs a password, refresh needs an ADMIN token.

## Honest gaps (NOT done)

- **Secrets are demo values in files**: the token secret (`JWT_SECRET`), `BOOKING_SERVICE_SECRET`, `CONFIG_SERVER_PASSWORD`, `EUREKA_PASSWORD` have defaults like `dev-only-...` in `config-repo` and `application.properties`. Real systems use a vault or injected environment variables, and a key pair (not one shared secret) for tokens.
- **One shared signing secret**: any service that knows it could forge any token, also an ADMIN token. A key pair (only auth-service holds the private key) fixes this.
- **No HTTPS / mutual TLS**: traffic between services is plain HTTP. Real banks use TLS everywhere and often mTLS between services.
- **Everything is in memory**: payments, ledger and audit are lost on restart. A real ledger lives in a database with transactions and constraints, and the audit trail goes to write-once storage.
- **The hash chain is tamper-evident, not tamper-proof**: someone who can rewrite all lines and all hashes (they are in the same memory) is not stopped. Real systems sign the chain or store hashes somewhere else.
- **Not a real payment network**: no card, no bank, no 3-D Secure, no fraud scoring. The "fraud check" is one counter.
- **No outbox / reconciliation**: if booking-service crashes after the payment, the money is taken and there is no booking, and nothing repairs it (no job compares payments with bookings). Also nothing calls the refund API yet (it exists, a cancel-booking flow does not).
- **movie-service is still open** (no login): the seat reserve/release calls rely on "not reachable from outside". Movie prices are still whole rupees (`int`) in movie-service and booking-service; only payment-service uses paise.
- **Actuator `/prometheus`, `/health`, `/info` are open** (Docker health checks and Prometheus need them). In production restrict them by network.
- **Not scanned**: no dependency vulnerability scan (OWASP dependency-check needs to download a vulnerability database; not run here). SonarQube (step 17) was run earlier on the older code, not again after these changes.
- **No rate limit on login** (needs Redis), no lock after wrong passwords, no refresh tokens or logout.

## Checklist before calling something "ready" (for a real project)

- [ ] secrets in a vault, rotated; no secret in Git
- [ ] TLS between all parts, mTLS between services
- [ ] tokens signed with a key pair, short life, a way to revoke
- [ ] database with transactions for payments and the ledger; backups tested
- [ ] outbox + reconciliation job; dead letter topic
- [ ] dependency and image scans in the pipeline
- [ ] penetration test and a security review by someone else
- [ ] alerts on: failed logins, declined-payment spikes, audit chain broken, ledger not balanced
