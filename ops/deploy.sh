#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../back"
compose=(docker compose --env-file .env -f docker-compose.yml -f compose.production.yml --profile proxy --profile turn)
"${compose[@]}" config -q
"${compose[@]}" build
"${compose[@]}" up -d --wait --wait-timeout 180
curl --fail --silent --show-error --retry 8 --retry-connrefused http://127.0.0.1:4000/health >/dev/null
curl --fail --silent --show-error --retry 8 --retry-connrefused http://127.0.0.1:3000/authorization >/dev/null
curl --fail --silent --show-error --resolve fox-trot.space:443:127.0.0.1 https://fox-trot.space/health
