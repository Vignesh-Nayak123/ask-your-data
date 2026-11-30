#!/usr/bin/env bash
# End-to-end check against the running compose stack, using the stub generator
# (so no model is needed):
#
#   ASKDATA_GENERATOR=stub docker compose up -d --build
#   ./scripts/smoke-test.sh
#
# Needs only bash, curl and docker. Exits non-zero on the first failed check.
set -euo pipefail

BASE_URL="${BASE_URL:-http://localhost:8080}"
pass=0

fail() { echo "FAIL: $*"; exit 1; }
ok()   { echo "ok   $*"; pass=$((pass + 1)); }

# ask <question> -> sets $code and $body
ask() {
  local tmp
  tmp=$(mktemp)
  code=$(curl -s -o "$tmp" -w '%{http_code}' -X POST "$BASE_URL/api/v1/ask" \
           -H 'Content-Type: application/json' -d "{\"question\": \"$1\"}")
  body=$(cat "$tmp")
  rm -f "$tmp"
}

expect() { # expect <description> <expected code> <text that must appear in body>
  [[ "$code" == "$2" ]] || fail "$1: expected HTTP $2, got $code: $body"
  [[ "$body" == *"$3"* ]] || fail "$1: response does not contain '$3': $body"
  ok "$1"
}

echo "Waiting for $BASE_URL/actuator/health ..."
for _ in $(seq 1 60); do
  if curl -sf "$BASE_URL/actuator/health" | grep -q '"status":"UP"'; then break; fi
  sleep 5
done
curl -sf "$BASE_URL/actuator/health" | grep -q '"status":"UP"' || fail "service never became healthy"
ok "actuator health is UP (both Oracle pools)"

ask "How many customers are there?"
expect "count customers" 200 '"count(*)":10'

ask "Which customers are from India?"
expect "double-quoted string rewritten to an Oracle literal" 200 "country = 'India'"
[[ "$body" == *'"rowCount":3'* ]] || fail "expected 3 Indian customers: $body"

ask "What are the 3 most expensive products?"
expect "LIMIT rewritten to FETCH FIRST" 200 'FETCH FIRST 3 ROWS ONLY'
[[ "$body" == *'Laptop Pro 14'* ]] || fail "most expensive product missing: $body"

ask "How many orders has each customer placed?"
expect "AS table aliases removed, JOIN runs" 200 'FROM customers T1 JOIN orders T2'

ask "What is the total revenue per product category?"
expect "aggregate over order_items" 200 '"rowCount":3'

ask "delete all customers"
expect "DELETE rejected by the validator" 422 '"error":"SQL_REJECTED"'

ask "What is the meaning of life?"
expect "unknown question is a generation failure" 502 '"error":"GENERATION_FAILED"'

code=$(curl -s -o /dev/null -w '%{http_code}' -X POST "$BASE_URL/api/v1/ask" \
         -H 'Content-Type: application/json' -d '{"question": ""}')
[[ "$code" == 400 ]] || fail "blank question: expected 400, got $code"
ok "blank question is 400"

body=$(curl -sf "$BASE_URL/api/v1/history")
[[ "$body" == *'"status":"REJECTED"'* && "$body" == *'"status":"SUCCESS"'* ]] \
  || fail "history should contain SUCCESS and REJECTED rows: $body"
ok "history read back from QUERY_AUDIT"

body=$(curl -sf "$BASE_URL/api/v1/stats")
[[ "$body" == *'"successRate"'* && "$body" == *'"rejected"'* ]] || fail "stats: $body"
ok "stats from QUERY_AUDIT_PKG.GET_STATS: $body"

# Second line of defence: even if SQL got past the validator, the read-only user cannot write.
out=$(docker compose exec -T oracle bash -c \
  "echo 'DELETE FROM askdata.customers;' | sqlplus -s askdata_ro/askdata_ro_pw@//localhost/FREEPDB1" || true)
[[ "$out" == *"ORA-01031"* || "$out" == *"ORA-41900"* || "$out" == *"ORA-00942"* ]] \
  || fail "read-only user was able to DELETE (or unexpected output): $out"
ok "ASKDATA_RO cannot DELETE ($(echo "$out" | grep -o 'ORA-[0-9]*' | head -1))"

echo
echo "All $pass checks passed."
