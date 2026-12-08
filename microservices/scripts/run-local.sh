#!/usr/bin/env bash
# Starts all 9 apps as normal Java programs (no Docker needed).
# Kafka (the message box) is NOT started here: run  docker compose up -d  in microservices/kafka first.
# Without Kafka everything still works, only the notification messages are missed.
# ai-service needs Ollama running (it makes embeddings at start-up). Without Ollama it is skipped with a warning
# and everything else still works (the gateway then answers 503 on /api/v1/ai/**). Start Ollama first to include it.
# Run it from anywhere. First build once:   cd microservices && mvn package -DskipTests
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p logs-local

start() {   # $1 = module name, $2 = its port
  nohup java ${3:-} -jar "$1/target/$1-0.0.1-SNAPSHOT.jar" > "logs-local/$1.log" 2>&1 &
  echo $! > "logs-local/$1.pid"
  echo -n "starting $1 "
  for _ in $(seq 1 60); do
    if curl -s -f "http://localhost:$2/actuator/health/readiness" > /dev/null; then echo "UP"; return 0; fi
    # the program already stopped: no need to wait any longer
    if ! kill -0 "$(cat "logs-local/$1.pid")" 2> /dev/null; then break; fi
    sleep 2; echo -n "."
  done
  echo "FAILED (look at logs-local/$1.log)"; return 1
}

must_start() { start "$@" || exit 1; }   # the app is needed: stop the script if it does not start

# the order matters: settings and phone book first, then the services, then the front door
must_start config-server 8888
must_start discovery-server 8761
must_start movie-service 8081
must_start payment-service 8083
must_start notification-service 8084
must_start auth-service 8085
# optional: BOOKING_JAVA_OPTS="-javaagent:/path/glowroot.jar" bash scripts/run-local.sh  (Glowroot only on booking-service)
must_start booking-service 8082 "${BOOKING_JAVA_OPTS:-}"
# ai-service needs Ollama. If Ollama is not running it fails to start: warn and go on without it.
start ai-service 8086 || echo "WARNING: ai-service did not start (is Ollama running?). Going on without it."
must_start api-gateway 8080
echo "All started. Wait about 10 seconds so the services appear in Eureka, then run: scripts/smoke-test.sh"
