#!/usr/bin/env bash
# Starts the local stack: SQL Server (docker compose) + backend with the "local" profile.
# Usage: ./run-local.sh        start everything (Ctrl+C stops the backend; the database keeps running)
#        ./run-local.sh down   stop the database containers (data is kept in the volume)
set -euo pipefail

cd "$(dirname "$0")"

# Supports both Compose v2 ("docker compose") and the standalone v1 binary ("docker-compose").
if docker compose version >/dev/null 2>&1; then
	compose=(docker compose --env-file backend/.env)
elif command -v docker-compose >/dev/null 2>&1; then
	compose=(docker-compose --env-file backend/.env)
else
	echo "Docker Compose not found: install the 'docker compose' plugin or 'docker-compose'." >&2
	exit 1
fi

# Even "down" needs it: docker-compose.yml interpolates DB_PASSWORD.
if [[ ! -f backend/.env ]]; then
	echo "Missing backend/.env: run ./scripts/init-env.sh or copy the emailed .env.backend to backend/.env." >&2
	exit 1
fi

if [[ "${1:-}" == "down" ]]; then
	"${compose[@]}" down
	exit 0
fi

# backend/.env is not sourced: values like DB_URL contain ';', which bash would treat as command
# separators. The "local" Spring profile imports backend/.env by itself (spring.config.import).
port="$(grep -E '^SERVER_PORT=' backend/.env | cut -d= -f2-)"

echo "Starting SQL Server..."
"${compose[@]}" up -d sqlserver

container="$("${compose[@]}" ps -q sqlserver)"
for _ in $(seq 1 60); do
	status="$(docker inspect -f '{{.State.Health.Status}}' "$container")"
	[[ "$status" == "healthy" ]] && break
	sleep 2
done
if [[ "$status" != "healthy" ]]; then
	echo "SQL Server did not become healthy (status: $status). Check: ${compose[*]} logs sqlserver" >&2
	exit 1
fi

echo "Creating the database if missing..."
"${compose[@]}" run --rm db-init

echo "Starting backend on port ${port:-8080} (profile: local)..."
cd backend
SPRING_PROFILES_ACTIVE=local exec ./mvnw -q spring-boot:run
