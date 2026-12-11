#!/usr/bin/env bash
# Security checks for the payment side (Block 2 step 26). Calls the services DIRECTLY (not through the gateway),
# because payment-service, auth-service's internal API, Config Server and Eureka are not public.
# Run it after run-local.sh (about 30 s after the start). The data is in memory: restart for a fresh run.
GATEWAY="${GATEWAY:-http://localhost:8080}"
AUTH="${AUTH:-http://localhost:8085}"
PAY="${PAY:-http://localhost:8083}"
CONFIG="${CONFIG:-http://localhost:8888}"
EUREKA="${EUREKA:-http://localhost:8761}"
SERVICE_SECRET="${BOOKING_SERVICE_SECRET:-dev-only-booking-service-secret}"
PASS=0; FAIL=0

# req METHOD URL [TOKEN] [BODY]   -> sets STATUS and BODY
req() {
  local args=(-s -w $'\n%{http_code}' -X "$1")
  [ -n "${3:-}" ] && args+=(-H "Authorization: Bearer $3")
  [ -n "${4:-}" ] && args+=(-H "Content-Type: application/json" -d "$4")
  local resp; resp=$(curl "${args[@]}" "$2")
  STATUS="${resp##*$'\n'}"; BODY="${resp%$'\n'*}"
}
expect() {   # NAME STATUS TEXT
  if [ "$STATUS" = "$2" ] && echo "$BODY" | grep -q "$3"; then PASS=$((PASS+1)); echo "  PASS  $1"
  else FAIL=$((FAIL+1)); echo "  FAIL  $1  (got HTTP $STATUS: $BODY)"; fi
}
token_of() { echo "$BODY" | sed -n 's/.*"token":"\([^"]*\)".*/\1/p'; }
field() { echo "$BODY" | sed -n "s/.*\"$1\":\"\([^\"]*\)\".*/\1/p"; }

RUN="$(date +%s)"     # makes the payment keys new on every run
echo "Security test (payment side)"

req POST "$GATEWAY/api/v1/auth/login" "" '{"username":"user","password":"user123"}'; USER_TOKEN=$(token_of)
req POST "$GATEWAY/api/v1/auth/login" "" '{"username":"admin","password":"admin123"}'; ADMIN_TOKEN=$(token_of)
req POST "$AUTH/internal/v1/service-token" "" "{\"clientId\":\"booking-service\",\"clientSecret\":\"$SERVICE_SECRET\"}"
expect "booking-service can get a SERVICE token" 200 '"token"'; SERVICE_TOKEN=$(token_of)

echo "-- who may call payment-service --"
PAY1="{\"paymentKey\":\"sec-$RUN-1\",\"customerId\":\"ann\",\"amountMinor\":50000,\"currency\":\"INR\"}"
req POST "$PAY/api/v1/payments" "" "$PAY1";                    expect "no token gives 401" 401 UNAUTHORIZED
req POST "$PAY/api/v1/payments" "abc.def.ghi" "$PAY1";         expect "a fake token gives 401" 401 UNAUTHORIZED
req POST "$PAY/api/v1/payments" "$USER_TOKEN" "$PAY1";         expect "a normal USER token gives 403" 403 FORBIDDEN
req POST "$PAY/api/v1/payments" "$ADMIN_TOKEN" "$PAY1";        expect "an ADMIN (a person) cannot create a payment (403)" 403 FORBIDDEN
req POST "$PAY/api/v1/payments" "$SERVICE_TOKEN" "$PAY1";      expect "a SERVICE token can pay" 200 '"status":"CAPTURED"'
PAYMENT_ID=$(field paymentId)
req POST "$PAY/api/v1/payments" "$SERVICE_TOKEN" "$PAY1";      expect "the same key again returns the same payment" 200 "$PAYMENT_ID"

echo "-- money rules --"
req POST "$PAY/api/v1/payments" "$SERVICE_TOKEN" "{\"paymentKey\":\"sec-$RUN-1\",\"customerId\":\"ann\",\"amountMinor\":99999,\"currency\":\"INR\"}"
expect "the same key with another amount is refused (409)" 409 IDEMPOTENCY_KEY_REUSED
req POST "$PAY/api/v1/payments" "$SERVICE_TOKEN" "{\"paymentKey\":\"sec-$RUN-2\",\"customerId\":\"ann\",\"amountMinor\":5000000,\"currency\":\"INR\"}"
expect "an amount above the limit is DECLINED" 200 '"status":"DECLINED"'
req POST "$PAY/api/v1/payments" "$SERVICE_TOKEN" "{\"paymentKey\":\"sec-$RUN-3\",\"customerId\":\"ann\",\"amountMinor\":-5,\"currency\":\"INR\"}"
expect "a negative amount gives 400" 400 VALIDATION_FAILED
req POST "$PAY/api/v1/payments" "$SERVICE_TOKEN" "{\"paymentKey\":\"sec-$RUN-4\",\"customerId\":\"ann\",\"amountMinor\":100,\"currency\":\"USD\"}"
expect "another currency gives 400" 400 VALIDATION_FAILED
req POST "$PAY/api/v1/payments" "$SERVICE_TOKEN" "{\"paymentKey\":\"sec-$RUN-5\",\"customerId\":\"ann\",\"amountMinor\":100,\"currency\":\"INR\",\"cardNumber\":\"4111111111111111\"}"
expect "a card number in the request is refused (400)" 400 INVALID_JSON

echo "-- too many payments in a minute (limit 10) --"
LAST=""
for i in $(seq 1 12); do
  req POST "$PAY/api/v1/payments" "$SERVICE_TOKEN" "{\"paymentKey\":\"sec-$RUN-v$i\",\"customerId\":\"vera$RUN\",\"amountMinor\":100,\"currency\":\"INR\"}"
  LAST="$BODY"
done
STATUS=200; BODY="$LAST"; expect "the 12th quick payment of one customer is DECLINED" 200 'Too many payments'

echo "-- ledger, audit, refund (ADMIN) --"
req GET "$PAY/api/v1/ledger/balances" "$USER_TOKEN";           expect "a USER cannot read the ledger (403)" 403 FORBIDDEN
req GET "$PAY/api/v1/ledger/balances" "$SERVICE_TOKEN";        expect "a SERVICE cannot read the ledger (403)" 403 FORBIDDEN
req GET "$PAY/api/v1/ledger/balances" "$ADMIN_TOKEN";          expect "an ADMIN can read the ledger, and it is balanced" 200 '"balanced":true'
req POST "$PAY/api/v1/payments/$PAYMENT_ID/refund" "$ADMIN_TOKEN";  expect "a refund works" 200 '"status":"REFUNDED"'
req POST "$PAY/api/v1/payments/$PAYMENT_ID/refund" "$ADMIN_TOKEN";  expect "a second refund is safe (same answer)" 200 '"status":"REFUNDED"'
req GET "$PAY/api/v1/ledger/balances" "$ADMIN_TOKEN";          expect "the ledger is still balanced after the refund" 200 '"balanced":true'
req GET "$PAY/api/v1/audit/verify" "$ADMIN_TOKEN";             expect "the audit trail chain is intact" 200 '"intact":true'
req GET "$PAY/api/v1/audit" "$USER_TOKEN";                     expect "a USER cannot read the audit trail (403)" 403 FORBIDDEN
HEADERS=$(curl -s -D - -o /dev/null -H "Authorization: Bearer $ADMIN_TOKEN" "$PAY/api/v1/audit/verify")
if echo "$HEADERS" | grep -qi "cache-control: no-cache, no-store" && echo "$HEADERS" | grep -qi "x-content-type-options: nosniff"; then
  PASS=$((PASS+1)); echo "  PASS  safe response headers (no-store, nosniff)"
else FAIL=$((FAIL+1)); echo "  FAIL  safe response headers: $HEADERS"; fi

echo "-- service login --"
req POST "$AUTH/internal/v1/service-token" "" '{"clientId":"booking-service","clientSecret":"wrong"}'; expect "a wrong service secret gives 401" 401 INVALID_CREDENTIALS
req POST "$AUTH/internal/v1/service-token" "" "{\"clientId\":\"movie-service\",\"clientSecret\":\"$SERVICE_SECRET\"}"; expect "an unknown service gives 401" 401 INVALID_CREDENTIALS
req POST "$GATEWAY/internal/v1/service-token" "" "{\"clientId\":\"booking-service\",\"clientSecret\":\"$SERVICE_SECRET\"}"; expect "the service login is NOT reachable through the gateway" 404 ROUTE_NOT_FOUND

echo "-- Config Server, Eureka and settings changes need a login --"
STATUS=$(curl -s -o /dev/null -w '%{http_code}' "$CONFIG/payment-service/default"); BODY=""; expect "Config Server without a password gives 401" 401 ""
STATUS=$(curl -s -o /dev/null -w '%{http_code}' -u config:wrong "$CONFIG/payment-service/default"); BODY=""; expect "Config Server with a wrong password gives 401" 401 ""
STATUS=$(curl -s -o /dev/null -w '%{http_code}' "$EUREKA/eureka/apps"); BODY=""; expect "Eureka without a password gives 401" 401 ""
STATUS=$(curl -s -o /dev/null -w '%{http_code}' -X POST "$PAY/actuator/refresh"); BODY=""; expect "POST /actuator/refresh without a token gives 401" 401 ""
STATUS=$(curl -s -o /dev/null -w '%{http_code}' -X POST -H "Authorization: Bearer $USER_TOKEN" "$PAY/actuator/refresh"); BODY=""; expect "POST /actuator/refresh as a USER gives 403" 403 ""
STATUS=$(curl -s -o /dev/null -w '%{http_code}' -X POST -H "Authorization: Bearer $ADMIN_TOKEN" "$PAY/actuator/refresh"); BODY=""; expect "POST /actuator/refresh as an ADMIN works" 200 ""
STATUS=$(curl -s -o /dev/null -w '%{http_code}' -X POST "http://localhost:8080/actuator/refresh"); BODY=""; expect "the gateway does not expose refresh at all" 404 ""

echo "Result: $PASS passed, $FAIL failed"
[ "$FAIL" = "0" ]
