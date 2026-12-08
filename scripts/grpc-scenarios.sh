#!/usr/bin/env bash
# Main gRPC scenarios of the Order Service, run with grpcurl through the API Gateway.
#
# Every call sets a client deadline with -max-time: grpcurl sends it to the server in the grpc-timeout header,
# and the call ends with DEADLINE_EXCEEDED if there is no answer in time.
#
# Usage (Linux, macOS, or Git Bash on Windows), with the stack started by "docker compose up":
#   bash scripts/grpc-scenarios.sh                  # gateway on localhost:8080
#   bash scripts/grpc-scenarios.sh localhost:8088   # if GATEWAY_PORT=8088 in .env
# Needs grpcurl (https://github.com/fullstorydev/grpcurl/releases). No .proto file is needed: the server
# exposes gRPC reflection.

TARGET="${1:-localhost:8080}"
DEADLINE="${GRPC_DEADLINE_SECONDS:-10}"   # client deadline of each unary call, in seconds
SERVICE=smartrestaurant.order.v1.OrderService

if ! command -v grpcurl > /dev/null 2>&1; then
  echo "grpcurl not found: install it from https://github.com/fullstorydev/grpcurl/releases"
  exit 1
fi

# call <method> <json request> [deadline in seconds]   (errors are printed too)
call() {
  echo "$2" | grpcurl -plaintext -max-time "${3:-$DEADLINE}" -d @ "$TARGET" "$SERVICE/$1" 2>&1
}

# order <customer_id> <dish_id> <quantity>   (JSON of a CreateOrderRequest for restaurant 1)
order() {
  printf '{"customer_id":"%s","restaurant_id":1,"items":[{"dish_id":%s,"quantity":%s}],' "$1" "$2" "$3"
  printf '"payment_method":"PAYMENT_METHOD_CARD","delivery_address":"12 Rue de Carthage, Tunis"}'
}

step() {
  printf '\n=== %s\n' "$*"
}

step "1. Services exposed by the gateway (server reflection)"
grpcurl -plaintext -max-time "$DEADLINE" "$TARGET" list

step "2. CreateOrder, 2 x dish 1 -> ORDER_STATUS_CONFIRMED with a TX-... transaction id"
created=$(call CreateOrder "$(order C-100 1 2)")
echo "$created"
id=$(echo "$created" | sed -n 's/.*"orderId": *"\([0-9]*\)".*/\1/p' | head -n 1)
if [ -z "$id" ]; then
  echo "No order was created: check that the stack is up (docker compose ps) and the target ($TARGET)."
  exit 1
fi

step "3. GetOrder $id"
call GetOrder "{\"order_id\":$id}"

step "4. WatchOrder $id (server streaming): each status change is pushed until DELIVERED"
call WatchOrder "{\"order_id\":$id}" 60 &
watcher=$!
sleep 2   # let the stream open and print the current status first
for status in PREPARING OUT_FOR_DELIVERY DELIVERED; do
  echo "   (UpdateOrderStatus $id -> ORDER_STATUS_$status)"
  call UpdateOrderStatus "{\"order_id\":$id,\"new_status\":\"ORDER_STATUS_$status\"}" | grep -E "Code:|Message:"
  sleep 1
done
wait "$watcher"   # the server completes the stream after DELIVERED

step "5. Errors mapped to gRPC status codes"
echo "--- dish 4 is not available -> FailedPrecondition"
call CreateOrder "$(order C-100 4 1)"
echo "--- dish 999 does not exist -> NotFound"
call CreateOrder "$(order C-100 999 1)"
echo "--- dish 5 belongs to another restaurant -> InvalidArgument"
call CreateOrder "$(order C-100 5 1)"
echo "--- quantity 0 -> InvalidArgument"
call CreateOrder "$(order C-100 1 0)"
echo "--- order $id is DELIVERED, back to PREPARING -> FailedPrecondition"
call UpdateOrderStatus "{\"order_id\":$id,\"new_status\":\"ORDER_STATUS_PREPARING\"}"
echo "--- unknown order -> NotFound"
call GetOrder '{"order_id":999999}'

step "6. Payment refused by the SOAP Payment Service: a normal answer, not an error"
echo "--- 50 x dish 1 = 625 TND, above the 500 TND maximum -> ORDER_STATUS_PAYMENT_FAILED"
call CreateOrder "$(order C-100 1 50)"
echo "--- customer BLOCKED -> ORDER_STATUS_PAYMENT_FAILED"
call CreateOrder "$(order BLOCKED 1 1)"
