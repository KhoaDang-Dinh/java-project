#!/usr/bin/env bash
set -euo pipefail

: "${APP_IMAGE:?Set APP_IMAGE to the image built for this deployment}"
: "${GATEWAY_IMAGE:?Set GATEWAY_IMAGE to the gateway image for this deployment}"
: "${COMPOSE_ENV_FILE:?Set COMPOSE_ENV_FILE to the Compose environment file path}"

compose=(docker compose --env-file "$COMPOSE_ENV_FILE" -f compose.yaml)

if ! "${compose[@]}" up --detach --wait --wait-timeout 180; then
    "${compose[@]}" ps
    exit 1
fi

# GET /api/tasks exercises the web process and reads from MySQL without mutating it.
for ((attempt = 1; attempt <= 30; attempt++)); do
    if curl --fail --silent --max-time 3 http://127.0.0.1:8081/api/tasks >/dev/null; then
        echo "Task API is serving requests at http://127.0.0.1:8081"
        exit 0
    fi
    sleep 2
done

echo "Task API failed its HTTP smoke test" >&2
"${compose[@]}" ps
exit 1
