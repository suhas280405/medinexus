#!/usr/bin/env bash
set -euo pipefail

: "${SUPABASE_DB_HOST:?Missing Supabase host}"
: "${SUPABASE_DB_USER:?Missing Spring database user}"
: "${SUPABASE_DB_PASSWORD:?Missing Spring database password}"
: "${NOTIFICATIONS_DB_USER:?Missing Go database user}"
: "${NOTIFICATIONS_DB_PASSWORD:?Missing Go database password}"
: "${SUPABASE_CA_CERT:?Missing Supabase CA path}"
: "${FRONTEND_URL:?Missing frontend origin}"
: "${NOTIFICATIONS_INTERNAL_SECRET:?Missing shared secret}"

# Each process receives only its own database credentials.
env -u SUPABASE_DB_USER -u SUPABASE_DB_PASSWORD ./notifications &
go_pid=$!
spring_pid=''
stop() {
  trap - EXIT TERM INT
  if [[ -n "$spring_pid" ]]; then kill -TERM "$spring_pid" 2>/dev/null || true; fi
  kill -TERM "$go_pid" 2>/dev/null || true
  wait || true
}
trap stop EXIT
trap 'exit 0' TERM INT

# Wait for Go to accept local connections before starting the outbox scheduler.
for ((attempt=0; attempt<60; attempt++)); do
  kill -0 "$go_pid" 2>/dev/null || exit 1
  if (echo > /dev/tcp/127.0.0.1/8090) 2>/dev/null; then break; fi
  sleep 1
done
if ((attempt == 60)); then exit 1; fi

env -u NOTIFICATIONS_DB_USER -u NOTIFICATIONS_DB_PASSWORD \
  java -Xms64m -Xmx192m -XX:MaxMetaspaceSize=160m -XX:ReservedCodeCacheSize=40m \
  -XX:ActiveProcessorCount=1 -XX:+UseSerialGC -XX:TieredStopAtLevel=1 \
  -jar app.jar &
spring_pid=$!
wait -n "$go_pid" "$spring_pid"
exit 1
