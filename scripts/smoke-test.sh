#!/usr/bin/env bash
# Walks through every endpoint once.
# Usage: BASE_URL=https://your-app.onrender.com API_KEY=... scripts/smoke-test.sh
set -euo pipefail
BASE_URL=${BASE_URL:-http://localhost:8090}
API_KEY=${API_KEY:-local-dev-key-123}
KEY="demo-$(date +%s)-$RANDOM"
ORDER='{"customer":{"name":"Asha Rao","email":"asha@example.com"},"items":[{"product":"Silk scarf","quantity":2,"price":499.50}]}'
EDIT='{"customer":{"name":"Asha Rao","email":"asha@example.com"},"items":[{"product":"Silk scarf","quantity":3,"price":499.50}]}'
failed=0

call() { # expected status, description, then curl arguments
  local want=$1 what=$2; shift 2
  local out got
  out=$(curl -sS -w '\n%{http_code}' -H 'Content-Type: application/json' "$@")
  got=${out##*$'\n'}; BODY=${out%$'\n'*}
  if [ "$got" = "$want" ]; then echo "ok    $got  $what"; else echo "FAIL  $got (wanted $want)  $what: $BODY"; failed=1; fi
}
auth=(-H "X-API-Key: $API_KEY")

call 200 "health check"                     "$BASE_URL/actuator/health"
call 401 "create without an API key"        -X POST "$BASE_URL/api/orders" -d "$ORDER"
call 201 "create"                           "${auth[@]}" -H "Idempotency-Key: $KEY" -X POST "$BASE_URL/api/orders" -d "$ORDER"
ID=$(sed -E 's/^\{"id":"([^"]+)".*/\1/' <<<"$BODY")
call 200 "same key again: same order"       "${auth[@]}" -H "Idempotency-Key: $KEY" -X POST "$BASE_URL/api/orders" -d "$ORDER"
[[ $BODY == *"$ID"* ]] || { echo "FAIL  a second order was created"; failed=1; }
call 422 "same key, different order"        "${auth[@]}" -H "Idempotency-Key: $KEY" -X POST "$BASE_URL/api/orders" -d "$EDIT"
call 400 "create with an empty item list"   "${auth[@]}" -X POST "$BASE_URL/api/orders" -d '{"customer":{"name":"A","email":"a@example.com"},"items":[]}'
call 200 "read"                             "${auth[@]}" "$BASE_URL/api/orders/$ID"
call 200 "list"                             "${auth[@]}" "$BASE_URL/api/orders?status=pending&size=5"
call 200 "update"                           "${auth[@]}" -X PUT "$BASE_URL/api/orders/$ID" -d "$EDIT"
call 200 "mark as paid"                     "${auth[@]}" -X PATCH "$BASE_URL/api/orders/$ID/status" -d '{"status":"paid"}'
call 409 "update after payment"             "${auth[@]}" -X PUT "$BASE_URL/api/orders/$ID" -d "$ORDER"
call 200 "cancel"                           "${auth[@]}" -X POST "$BASE_URL/api/orders/$ID/cancel"
call 409 "cancel twice"                     "${auth[@]}" -X POST "$BASE_URL/api/orders/$ID/cancel"
call 404 "read an order that does not exist" "${auth[@]}" "$BASE_URL/api/orders/00000000-0000-0000-0000-000000000000"
exit $failed
