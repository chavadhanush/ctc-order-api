#!/usr/bin/env bash
# Sends more write requests than the limit allows and counts the answers.
# It cancels an order that does not exist, so no data is created: 404 means the
# request was let through, 429 means the rate limiter stopped it.
# Usage: BASE_URL=... API_KEY=... scripts/load-test.sh [requests] [at the same time]
set -euo pipefail
BASE_URL=${BASE_URL:-http://localhost:8090}
API_KEY=${API_KEY:-local-dev-key-123}
TOTAL=${1:-60}
PARALLEL=${2:-10}
export URL="$BASE_URL/api/orders/00000000-0000-0000-0000-000000000000/cancel" API_KEY

echo "$TOTAL write requests, $PARALLEL at a time, to $BASE_URL"
time seq "$TOTAL" | xargs -P "$PARALLEL" -I{} \
  sh -c 'curl -s -o /dev/null -w "%{http_code}\n" -X POST -H "X-API-Key: $API_KEY" "$URL"' | sort | uniq -c
echo
echo "One refused request in full:"
curl -s -i -X POST -H "X-API-Key: $API_KEY" "$URL" | tr -d '\r' | grep -iE '^HTTP|^retry-after|^x-ratelimit|^\{'
