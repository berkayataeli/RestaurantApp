#!/usr/bin/env bash
# Walks a running instance through the main scenarios and prints every response.
# Usage: ./demo.sh [base-url]   (default: http://localhost:8080)
# Uses the dev seed data: restaurant 1 = Trattoria Roma (user roma), restaurant 2 = Anatolian Grill
# (user grill), customers john and jane. Every password is password123.
set -euo pipefail

BASE_URL="${1:-http://localhost:8080}"
HEADERS_FILE="$(mktemp)"
trap 'rm -f "$HEADERS_FILE"' EXIT
TOKEN=""
FAILED=0

# call METHOD PATH [JSON_BODY] [EXTRA_HEADER] -> sets STATUS and BODY, uses $TOKEN when set
call() {
  local args=(-s -X "$1" "$BASE_URL$2" -D "$HEADERS_FILE" -w $'\n%{http_code}')
  if [[ -n "$TOKEN" ]]; then args+=(-H "Authorization: Bearer $TOKEN"); fi
  if [[ -n "${3:-}" ]]; then args+=(-H "Content-Type: application/json" -d "$3"); fi
  if [[ -n "${4:-}" ]]; then args+=(-H "$4"); fi
  local response
  response="$(curl "${args[@]}")"
  STATUS="${response##*$'\n'}"
  BODY="${response%$'\n'*}"
}

# step DESCRIPTION EXPECTED_STATUS METHOD PATH [JSON_BODY] [EXTRA_HEADER]
step() {
  local description="$1" expected="$2"
  shift 2
  call "$@"
  local mark="ok"
  if [[ "$STATUS" != "$expected" ]]; then mark="UNEXPECTED, expected $expected"; FAILED=1; fi
  echo "- $description"
  echo "  $1 $2  -> $STATUS ($mark)"
  grep -iE '^(Location|Idempotent-Replayed):' "$HEADERS_FILE" | tr -d '\r' | sed 's/^/  /' || true
  if [[ -n "$BODY" ]]; then echo "  $BODY"; fi
  echo
}

as() {
  TOKEN=""
  call POST /api/auth/login "{\"username\":\"$1\",\"password\":\"password123\"}"
  TOKEN="$(echo "$BODY" | sed -E 's/.*"accessToken":"([^"]+)".*/\1/')"
}

anonymous() { TOKEN=""; }

json_number() { echo "$BODY" | sed -E "s/.*\"$1\":([0-9]+).*/\1/"; }

if ! curl -s -o /dev/null "$BASE_URL/api/restaurants/1/menus/monday"; then
  echo "Application is not reachable at $BASE_URL. Start it first: ./run.sh or ./mvnw spring-boot:run"
  exit 1
fi

echo "== 1. Menus are public, per restaurant, cached =="
anonymous
step "Trattoria Roma: 3 active dishes ('Old Lasagna' is inactive and hidden)" 200 GET /api/restaurants/1/menus/monday
step "Anatolian Grill has its own Monday menu" 200 GET /api/restaurants/2/menus/MONDAY
step "no Sunday menu" 404 GET /api/restaurants/1/menus/sunday

echo "== 2. Login (JWT) =="
step "wrong password" 401 POST /api/auth/login '{"username":"john","password":"nope"}'
step "ordering without a token" 401 POST /api/orders '{"restaurantId":1,"items":[{"foodId":1,"quantity":1}]}'
as john
echo "- john logged in, token: ${TOKEN:0:24}..."
echo

echo "== 3. Idempotent order: the app retries, only one order is created =="
KEY="demo-$(date +%s)-$RANDOM"
ORDER='{"restaurantId":1,"items":[{"foodId":1,"quantity":2},{"foodId":2,"quantity":1}]}'
step "john orders 2 x Arancini (7.50) + 1 x Margherita (12.00) = 27.00" 201 POST /api/orders "$ORDER" "Idempotency-Key: $KEY"
ORDER_ID="$(json_number orderId)"
step "same request retried with the same key: original order returned, nothing created" 200 POST /api/orders "$ORDER" "Idempotency-Key: $KEY"
step "same key with a different order" 422 POST /api/orders '{"restaurantId":1,"items":[{"foodId":3,"quantity":1}]}' "Idempotency-Key: $KEY"

echo "== 4. Who sees what =="
step "john sees his order (customer view)" 200 GET "/api/orders/$ORDER_ID"
as roma
step "Trattoria Roma sees it with kitchen priority and the customer's delivered-order count" 200 GET "/api/orders/$ORDER_ID"
step "Trattoria Roma dashboard: own PREPARING orders, newest first (restaurantId=2 is ignored)" 200 GET "/api/orders?status=PREPARING&restaurantId=2&size=3"
as grill
step "Anatolian Grill cannot see another restaurant's order" 404 GET "/api/orders/$ORDER_ID"

echo "== 5. Status flow PREPARING -> DELIVERING -> DELIVERED =="
as john
step "the customer cannot move the order forward" 403 PATCH "/api/orders/$ORDER_ID/status" '{"status":"DELIVERING"}'
as roma
step "kitchen hands it to the courier" 204 PATCH "/api/orders/$ORDER_ID/status" '{"status":"DELIVERING"}'
step "delivered; the customer's order count goes up" 204 PATCH "/api/orders/$ORDER_ID/status" '{"status":"DELIVERED"}'
step "a delivered order cannot be cancelled" 409 PATCH "/api/orders/$ORDER_ID/status" '{"status":"CANCELLED"}'

echo "== 6. Menu management: changes are visible at once despite the cache =="
anonymous
step "menu is now cached; Margherita costs 12.00" 200 GET /api/restaurants/1/menus/monday
as grill
step "another restaurant cannot change Trattoria Roma's food" 403 PATCH /api/restaurants/1/foods/2 '{"price":1.00}'
as roma
step "Trattoria Roma raises the Margherita price to 13.50" 200 PATCH /api/restaurants/1/foods/2 '{"price":13.50}'
anonymous
step "the menu shows 13.50 immediately (cache entry evicted after commit)" 200 GET /api/restaurants/1/menus/monday
as roma
step "price set back to 12.00 so the demo can be run again" 200 PATCH /api/restaurants/1/foods/2 '{"price":12.00}'

echo "== 7. Invalid requests are rejected =="
as john
step "food 5 belongs to another restaurant" 422 POST /api/orders '{"restaurantId":1,"items":[{"foodId":5,"quantity":1}]}'
step "quantity must be at least 1" 400 POST /api/orders '{"restaurantId":1,"items":[{"foodId":1,"quantity":0}]}'

echo "== 8. Two concurrent updates of the same order: exactly one wins =="
call POST /api/orders '{"restaurantId":1,"items":[{"foodId":3,"quantity":1}]}'
RACE_ORDER="$(json_number orderId)"
as roma
TMP_DIR="$(mktemp -d)"
for i in 1 2; do
  curl -s -o /dev/null -w '%{http_code}' -X PATCH "$BASE_URL/api/orders/$RACE_ORDER/status" \
       -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
       -d '{"status":"DELIVERING"}' > "$TMP_DIR/$i" &
done
wait
RESULTS="$(sort "$TMP_DIR"/1 "$TMP_DIR"/2 | tr '\n' ' ')"
rm -rf "$TMP_DIR"
echo "- two PATCH DELIVERING requests at the same time on order $RACE_ORDER"
echo "  -> $RESULTS(expect one 204 and one 409)"
[[ "$RESULTS" == "204 409 " ]] || FAILED=1
echo

if [[ "$FAILED" == 0 ]]; then
  echo "Demo finished: every response was as expected."
else
  echo "Demo finished with UNEXPECTED responses (see above)."
  exit 1
fi
