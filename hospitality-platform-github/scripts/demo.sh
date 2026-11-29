#!/usr/bin/env bash
# End-to-end walkthrough against the gateway. Requires curl and jq.
set -euo pipefail

BASE="${BASE:-http://localhost:8080}"
CHECK_IN="$(date -d '+7 days' +%Y-%m-%d 2>/dev/null || date -v+7d +%Y-%m-%d)"
CHECK_OUT="$(date -d '+10 days' +%Y-%m-%d 2>/dev/null || date -v+10d +%Y-%m-%d)"

login() {
  curl -fsS -X POST "$BASE/api/auth/login" \
    -H 'Content-Type: application/json' \
    -d "{\"username\":\"$1\",\"password\":\"$2\"}" | jq -r .accessToken
}

echo "== 1. Logging in =="
ADMIN_TOKEN="$(login admin 'Admin@12345')"
STAFF_TOKEN="$(login frontdesk 'Staff@12345')"
GUEST_TOKEN="$(login guest1 'Guest@12345')"
echo "   got three tokens"

echo
echo "== 2. A guest must not be able to create rooms (expect 403) =="
curl -s -o /dev/null -w '   status=%{http_code}\n' -X POST "$BASE/api/rooms" \
  -H "Authorization: Bearer $GUEST_TOKEN" -H 'Content-Type: application/json' \
  -d '{"roomNumber":"999","type":"SUITE","basePrice":1.00}'

echo
echo "== 3. Spoofed role header must be ignored (expect 403) =="
curl -s -o /dev/null -w '   status=%{http_code}\n' "$BASE/api/inventory" \
  -H "Authorization: Bearer $GUEST_TOKEN" -H 'X-User-Role: ADMIN'

echo
echo "== 4. Availability for $CHECK_IN -> $CHECK_OUT =="
ROOM_ID="$(curl -fsS "$BASE/api/reservations/availability?checkIn=$CHECK_IN&checkOut=$CHECK_OUT" \
  -H "Authorization: Bearer $GUEST_TOKEN" | jq -r '.[0].id')"
echo "   first free room id: $ROOM_ID"

echo
echo "== 5. Booking it =="
BOOKING="$(curl -fsS -X POST "$BASE/api/reservations" \
  -H "Authorization: Bearer $GUEST_TOKEN" -H 'Content-Type: application/json' \
  -d "{\"roomId\":$ROOM_ID,\"checkIn\":\"$CHECK_IN\",\"checkOut\":\"$CHECK_OUT\",\"guests\":2}")"
echo "$BOOKING" | jq '{reservationCode, roomNumber, totalAmount, status}'
BOOKING_ID="$(echo "$BOOKING" | jq -r .id)"

echo
echo "== 6. Same room, overlapping dates (expect 409) =="
curl -s -o /dev/null -w '   status=%{http_code}\n' -X POST "$BASE/api/reservations" \
  -H "Authorization: Bearer $GUEST_TOKEN" -H 'Content-Type: application/json' \
  -d "{\"roomId\":$ROOM_ID,\"checkIn\":\"$CHECK_IN\",\"checkOut\":\"$CHECK_OUT\",\"guests\":1}"

echo
echo "== 7. Low stock report (staff) =="
curl -fsS "$BASE/api/inventory/low-stock" -H "Authorization: Bearer $STAFF_TOKEN" \
  | jq '.[] | {sku, quantityOnHand, reorderLevel}'

echo
echo "== 8. Consuming more stock than exists (expect 409) =="
curl -s -o /dev/null -w '   status=%{http_code}\n' -X POST "$BASE/api/inventory/1/consume" \
  -H "Authorization: Bearer $STAFF_TOKEN" -H 'Content-Type: application/json' \
  -d '{"quantity":100000,"reason":"stress test"}'

echo
echo "== 9. Dynamic quote =="
curl -fsS -X POST "$BASE/api/pricing/quote" \
  -H "Authorization: Bearer $GUEST_TOKEN" -H 'Content-Type: application/json' \
  -d "{\"roomType\":\"DOUBLE\",\"basePrice\":3500.00,\"checkIn\":\"$CHECK_IN\",\"checkOut\":\"$CHECK_OUT\",\"occupancyRate\":0.85}" \
  | jq '{nights, averagePricePerNight, total, breakdown: [.breakdown[] | {date, amount, appliedRules}]}'

echo
echo "== 10. Cancelling the booking (admin) =="
curl -fsS -X POST "$BASE/api/reservations/$BOOKING_ID/cancel" \
  -H "Authorization: Bearer $ADMIN_TOKEN" | jq '{reservationCode, status}'


echo
echo "== 11. NEW FEATURE: check-out deducts stock automatically =="
STOCK_BEFORE="$(curl -fsS "$BASE/api/inventory" -H "Authorization: Bearer $STAFF_TOKEN" | jq -r '.[] | select(.sku=="LIN-TOWEL") | .quantityOnHand')"
echo "   towels before: $STOCK_BEFORE"
# Check-in is only allowed from the check-in date, so use a same-day stay for this step.
TODAY="$(date +%Y-%m-%d)"; TOMORROW="$(date -d '+1 day' +%Y-%m-%d 2>/dev/null || date -v+1d +%Y-%m-%d)"
STAY_ROOM="$(curl -fsS "$BASE/api/reservations/availability?checkIn=$TODAY&checkOut=$TOMORROW" \
  -H "Authorization: Bearer $GUEST_TOKEN" | jq -r '.[0].id')"
STAY="$(curl -fsS -X POST "$BASE/api/reservations" -H "Authorization: Bearer $GUEST_TOKEN" \
  -H 'Content-Type: application/json' \
  -d "{\"roomId\":$STAY_ROOM,\"checkIn\":\"$TODAY\",\"checkOut\":\"$TOMORROW\",\"guests\":2}")"
STAY_ID="$(echo "$STAY" | jq -r .id)"
curl -fsS -X POST "$BASE/api/reservations/$STAY_ID/check-in"  -H "Authorization: Bearer $STAFF_TOKEN" >/dev/null
curl -fsS -X POST "$BASE/api/reservations/$STAY_ID/check-out" -H "Authorization: Bearer $STAFF_TOKEN" >/dev/null
STOCK_AFTER="$(curl -fsS "$BASE/api/inventory" -H "Authorization: Bearer $STAFF_TOKEN" | jq -r '.[] | select(.sku=="LIN-TOWEL") | .quantityOnHand')"
echo "   towels after:  $STOCK_AFTER (2 guests x 1 night = 2 deducted)"

echo
echo "== 12. NEW FEATURE: replenishment report (days of cover + suggested order) =="
curl -fsS "$BASE/api/inventory/replenishment?onlyActionable=true" -H "Authorization: Bearer $STAFF_TOKEN" \
  | jq '.[] | {sku, quantityOnHand, avgDailyUsage, daysOfCover, urgency, suggestedOrderQuantity, estimatedCost}'

echo
echo "Demo complete."
