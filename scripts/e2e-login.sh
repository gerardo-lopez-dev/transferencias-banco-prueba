#!/usr/bin/env bash
# End-to-end login and accounts check against the real stack: SQL Server + backend + BFF.
# Usage: ./scripts/e2e-login.sh            run and keep the database container running afterwards
#        ./scripts/e2e-login.sh --clean    also remove the database volume on exit (compose down -v)
# Exits non-zero if any step fails.
set -euo pipefail

cd "$(dirname "$0")/.."
root="$PWD"

clean=false
[[ "${1:-}" == "--clean" ]] && clean=true

# Supports both Compose v2 ("docker compose") and the standalone v1 binary ("docker-compose").
if docker compose version >/dev/null 2>&1; then
	compose=(docker compose --env-file backend/.env)
elif command -v docker-compose >/dev/null 2>&1; then
	compose=(docker-compose --env-file backend/.env)
else
	echo "Docker Compose not found." >&2
	exit 1
fi

for f in backend/.env bff/.env; do
	[[ -f "$f" ]] || { echo "Missing $f: run ./scripts/init-env.sh or copy the emailed file (.env.backend / .env.bff) to $f." >&2; exit 1; }
done

# .env files are not sourced: values like DB_URL contain ';', which bash would treat as command separators.
env_value() { grep -E "^$2=" "$1" | head -n1 | cut -d= -f2-; } # env_value <file> <name>
bff_port="$(env_value bff/.env BFF_PORT)"
api_port="$(env_value backend/.env SERVER_PORT)"
bff_port="${bff_port:-3000}"
api_port="${api_port:-8080}"
management_port="$(env_value backend/.env MANAGEMENT_PORT || true)"
management_port="${management_port:-8081}"
bff="http://localhost:${bff_port}"
api="http://localhost:${api_port}"

logs="$(mktemp -d)"
tmp="$(mktemp -d)"
backend_pid=""
bff_pid=""
failures=0

cleanup() {
	local code=$?
	set +e
	[[ -n "$bff_pid" ]] && kill "$bff_pid" 2>/dev/null
	[[ -n "$backend_pid" ]] && kill "$backend_pid" 2>/dev/null
	# Give the JVM a moment to exit gracefully, then force it if it is still there.
	for pid in "$bff_pid" "$backend_pid"; do
		[[ -z "$pid" ]] && continue
		for _ in 1 2 3 4 5 6 7 8 9 10; do kill -0 "$pid" 2>/dev/null || break; sleep 1; done
		kill -9 "$pid" 2>/dev/null
	done
	if $clean; then "${compose[@]}" down -v >/dev/null 2>&1; else "${compose[@]}" down >/dev/null 2>&1; fi
	rm -rf "$tmp"
	echo "Logs kept in: $logs"
	exit "$code"
}
trap cleanup EXIT

pass() { echo "PASS: $1"; }
fail() { echo "FAIL: $1"; failures=$((failures + 1)); }
check() { # check <description> <expected> <actual>
	if [[ "$2" == "$3" ]]; then pass "$1"; else fail "$1 (expected '$2', got '$3')"; fi
}
contains() { # contains <description> <needle> <haystack>
	if grep -qF -- "$2" <<<"$3"; then pass "$1"; else fail "$1 (missing '$2')"; fi
}

wait_http() { # wait_http <url> <timeout-seconds> <name> <log>
	local deadline=$((SECONDS + $2))
	until [[ "$(curl -s -o /dev/null -w '%{http_code}' "$1" || true)" == "200" ]]; do
		if ((SECONDS >= deadline)); then
			echo "Timeout (${2}s) waiting for $3 at $1. See $4" >&2
			exit 1
		fi
		sleep 2
	done
	echo "$3 is up."
}

echo "== Starting SQL Server"
"${compose[@]}" up -d sqlserver
container="$("${compose[@]}" ps -q sqlserver)"
status=""
for _ in $(seq 1 60); do
	status="$(docker inspect -f '{{.State.Health.Status}}' "$container")"
	[[ "$status" == "healthy" ]] && break
	sleep 2
done
[[ "$status" == "healthy" ]] || { echo "SQL Server not healthy (status: $status)." >&2; exit 1; }
"${compose[@]}" run --rm db-init

echo "== Building backend and BFF"
(cd backend && ./mvnw -q -DskipTests package)
(cd bff && { [[ -d node_modules ]] || npm ci; } && npm run build)

echo "== Starting backend and BFF (logs in $logs)"
(cd backend && exec env SPRING_PROFILES_ACTIVE=local java -jar target/banking-0.0.1-SNAPSHOT.jar >"$logs/backend.log" 2>&1) &
backend_pid=$!
(cd bff && exec node --env-file=.env dist/server.js >"$logs/bff.log" 2>&1) &
bff_pid=$!

wait_http "http://localhost:${management_port}/actuator/health" 180 "Backend" "$logs/backend.log"
wait_http "$bff/bff/health" 60 "BFF" "$logs/bff.log"

echo "== Login flow"
jar_c="$tmp/cliente.jar"
jar_bad="$tmp/bad.jar"
jar_o="$tmp/operador.jar"
login() { # login <jar> <user> <password>  -> writes body to $tmp/body, headers to $tmp/headers, prints status
	curl -s -o "$tmp/body" -D "$tmp/headers" -w '%{http_code}' -c "$1" -b "$1" \
		-H 'Content-Type: application/json' \
		-d "{\"username\":\"$2\",\"password\":\"$3\"}" "$bff/bff/session"
}

# 1. Valid login
code="$(login "$jar_c" cliente1 'Cliente1!2026')"
body="$(cat "$tmp/body")"
check "1. POST /bff/session cliente1 returns 200" 200 "$code"
contains "1. body has username cliente1" '"username":"cliente1"' "$body"
contains "1. body has role CLIENTE" '"role":"CLIENTE"' "$body"
if grep -qi 'accessToken' <<<"$body"; then fail "1. body must not expose accessToken"; else pass "1. body has no accessToken"; fi
cookie_line="$(grep -i '^set-cookie: banking_session=' "$tmp/headers" || true)"
contains "1. cookie banking_session is HttpOnly" 'httponly' "$(tr 'A-Z' 'a-z' <<<"$cookie_line")"
contains "1. cookie banking_session is SameSite=Strict" 'samesite=strict' "$(tr 'A-Z' 'a-z' <<<"$cookie_line")"

# 2. Current session
code="$(curl -s -o /dev/null -w '%{http_code}' -b "$jar_c" "$bff/bff/session")"
check "2. GET /bff/session returns 200" 200 "$code"

# 3. Wrong password
code="$(login "$jar_bad" cliente1 'wrong-password')"
check "3. wrong password returns 401" 401 "$code"
contains "3. problem code INVALID_CREDENTIALS" INVALID_CREDENTIALS "$(cat "$tmp/body")"

# 4. Role enforcement: operator cannot list accounts
code="$(login "$jar_o" operador1 'Operador1!2026')"
check "4. POST /bff/session operador1 returns 200" 200 "$code"
code="$(curl -s -o "$tmp/body" -w '%{http_code}' -b "$jar_o" "$bff/api/v1/accounts")"
check "4. operador1 GET /api/v1/accounts returns 403" 403 "$code"
contains "4. problem code FORBIDDEN" FORBIDDEN "$(cat "$tmp/body")"

# 4b. Accounts: cliente1 sees only their own accounts, masked; a foreign account is a 404 and is audited
echo "== Accounts"
foreign_id="cccccccc-0000-0000-0000-000000000003" # a cliente2 account (accounts seed)
code="$(curl -s -o "$tmp/body" -w '%{http_code}' -b "$jar_c" "$bff/api/v1/accounts")"
body="$(cat "$tmp/body")"
check "A1. cliente1 GET /api/v1/accounts returns 200" 200 "$code"
check "A1. exactly 2 accounts" 2 "$(grep -o '"maskedNumber"' <<<"$body" | wc -l | tr -d '[:space:]')"
contains "A1. masked number ****1234" '"maskedNumber":"****1234"' "$body"
contains "A1. masked number ****5678" '"maskedNumber":"****5678"' "$body"
# Balances change with each run's transfers, so check the format, not the value: PYG without decimals, USD with 2.
if grep -qE '"currency":"PYG","balance":"[0-9]+"' <<<"$body"; then pass "A1. PYG balance is text without decimals"; else fail "A1. PYG balance is text without decimals"; fi
if grep -qE '"currency":"USD","balance":"[0-9]+\.[0-9]{2}"' <<<"$body"; then pass "A1. USD balance is text with 2 decimals"; else fail "A1. USD balance is text with 2 decimals"; fi
for full in 1000001234 1000005678; do
	if grep -qF -- "$full" <<<"$body"; then fail "A1. body must not expose the full account number $full"; else pass "A1. body has no full account number $full"; fi
done
code="$(curl -s -o "$tmp/body" -w '%{http_code}' -b "$jar_c" "$bff/api/v1/accounts/$foreign_id")"
check "A2. cliente1 GET a cliente2 account returns 404" 404 "$code"
contains "A2. problem code ACCOUNT_NOT_FOUND" ACCOUNT_NOT_FOUND "$(cat "$tmp/body")"

# 4c. Ledger entries: cliente1 PYG account has 35 seeded entries (accounts seed V4)
echo "== Entries"
own_id="cccccccc-0000-0000-0000-000000000001"
code="$(curl -s -o "$tmp/body" -w '%{http_code}' -b "$jar_c" "$bff/api/v1/accounts/$own_id/entries?size=10")"
body="$(cat "$tmp/body")"
check "E1. cliente1 GET entries returns 200" 200 "$code"
check "E1. size=10 returns 10 items" 10 "$(grep -o '"occurredAt"' <<<"$body" | wc -l | tr -d '[:space:]')"
pages="$(grep -o '"totalPages":[0-9]*' <<<"$body" | cut -d: -f2)"
if [[ "$pages" =~ ^[0-9]+$ ]] && ((pages >= 3)); then pass "E1. totalPages >= 3 ($pages)"; else fail "E1. totalPages >= 3 (got '$pages')"; fi
# ISO-8601 UTC instants sort lexicographically, so a string comparison checks the order.
mapfile -t instants < <(grep -o '"occurredAt":"[^"]*"' <<<"$body" | cut -d'"' -f4)
if [[ "${instants[0]:-}" > "${instants[1]:-}" || "${instants[0]:-}" == "${instants[1]:-}" ]]; then pass "E1. entries are ordered most recent first"; else fail "E1. entries are not in descending order"; fi
for full in 1000001234 1000005678; do
	if grep -qF -- "$full" <<<"$body"; then fail "E1. body must not expose the full account number $full"; else pass "E1. body has no full account number $full"; fi
done
code="$(curl -s -o "$tmp/body" -w '%{http_code}' -b "$jar_c" "$bff/api/v1/accounts/$foreign_id/entries")"
check "E2. cliente1 GET entries of a cliente2 account returns 404" 404 "$code"
contains "E2. problem code ACCOUNT_NOT_FOUND" ACCOUNT_NOT_FOUND "$(cat "$tmp/body")"
code="$(curl -s -o "$tmp/body" -w '%{http_code}' -b "$jar_c" "$bff/api/v1/accounts/$own_id/entries?from=2026-11-18&to=2026-11-01")"
check "E3. from after to returns 400" 400 "$code"
contains "E3. problem code INVALID_REQUEST" INVALID_REQUEST "$(cat "$tmp/body")"

# 4d. Transfers: idempotent POST, insufficient funds and a missing key. The expected balances come from the
# balance read right before (the database volume may already hold earlier transfers).
echo "== Transfers"
dest_number="2000004321" # cliente2 PYG ****4321
transfer_amount=1000000
balance_of() { # balance_of <account-id>: PYG/USD balance text of a cliente1 account
	curl -s -b "$jar_c" "$bff/api/v1/accounts" | grep -o "\"id\":\"$1\"[^}]*" | grep -o '"balance":"[^"]*"' | cut -d'"' -f4
}
post_transfer() { # post_transfer <key|-> <amount>  -> body in $tmp/body, prints status
	local key_header=()
	[[ "$1" != "-" ]] && key_header=(-H "Idempotency-Key: $1")
	curl -s -o "$tmp/body" -w '%{http_code}' -b "$jar_c" -H 'Content-Type: application/json' "${key_header[@]}" \
		-d "{\"sourceAccountId\":\"$own_id\",\"destinationAccountNumber\":\"$dest_number\",\"amount\":\"$2\",\"description\":\"e2e\"}" \
		"$bff/api/v1/transfers"
}
balance_before="$(balance_of "$own_id")"
key="$(cat /proc/sys/kernel/random/uuid)"
code="$(post_transfer "$key" "$transfer_amount")"
body="$(cat "$tmp/body")"
check "T1. POST /api/v1/transfers returns 201" 201 "$code"
contains "T1. status COMPLETADA" '"status":"COMPLETADA"' "$body"
contains "T1. amount is text 1000000" '"amount":"1000000"' "$body"
contains "T1. destination is masked" '"destinationMaskedNumber":"****4321"' "$body"
if grep -qF -- "$dest_number" <<<"$body"; then fail "T1. body must not expose the full destination number"; else pass "T1. body has no full destination number"; fi
first_id="$(grep -o '"id":"[^"]*"' <<<"$body" | head -n1 | cut -d'"' -f4)"

code="$(post_transfer "$key" "$transfer_amount")"
body="$(cat "$tmp/body")"
check "T2. same key and body returns 201 again" 201 "$code"
check "T2. same transfer id" "$first_id" "$(grep -o '"id":"[^"]*"' <<<"$body" | head -n1 | cut -d'"' -f4)"
check "T2. debited exactly once" "$((balance_before - transfer_amount))" "$(balance_of "$own_id")"

code="$(post_transfer "$key" "$((transfer_amount + 1))")"
check "T3. same key with another amount returns 422" 422 "$code"
contains "T3. problem code IDEMPOTENCY_KEY_REUSED" IDEMPOTENCY_KEY_REUSED "$(cat "$tmp/body")"

balance_now="$(balance_of "$own_id")"
code="$(post_transfer "$(cat /proc/sys/kernel/random/uuid)" "$((balance_now + 1))")"
check "T4. amount larger than the balance returns 422" 422 "$code"
contains "T4. problem code INSUFFICIENT_FUNDS" INSUFFICIENT_FUNDS "$(cat "$tmp/body")"
check "T4. balance unchanged after the rejection" "$balance_now" "$(balance_of "$own_id")"

code="$(post_transfer - "$transfer_amount")"
check "T5. missing Idempotency-Key returns 400" 400 "$code"
contains "T5. problem code IDEMPOTENCY_KEY_MISSING" IDEMPOTENCY_KEY_MISSING "$(cat "$tmp/body")"

# 4e. Reversal: the customer lists the transfer, the operator reverses it, balances come back, a second try is a 409.
echo "== Reversal"
rev_amount=250000
rev_before="$(balance_of "$own_id")"
code="$(post_transfer "$(cat /proc/sys/kernel/random/uuid)" "$rev_amount")"
check "R1. transfer to reverse returns 201" 201 "$code"
rev_id="$(grep -o '"id":"[^"]*"' "$tmp/body" | head -n1 | cut -d'"' -f4)"
check "R1. balance debited" "$((rev_before - rev_amount))" "$(balance_of "$own_id")"

code="$(curl -s -o "$tmp/body" -w '%{http_code}' -b "$jar_c" "$bff/api/v1/transfers?page=0&size=10")"
check "R2. GET /api/v1/transfers returns 200" 200 "$code"
check "R2. the new transfer is listed first" "$rev_id" "$(grep -o '"id":"[^"]*"' "$tmp/body" | head -n1 | cut -d'"' -f4)"

code="$(curl -s -o "$tmp/body" -w '%{http_code}' -b "$jar_o" "$bff/api/v1/operations/transfers?page=0&size=50")"
check "R3. operador1 GET /api/v1/operations/transfers returns 200" 200 "$code"
op_item="$(grep -o "{[^{}]*\"id\":\"$rev_id\"[^{}]*}" "$tmp/body" || true)"
contains "R3. the operator list has the transfer" "$rev_id" "$op_item"
contains "R3. the transfer is reversible" '"reversible":true' "$op_item"
contains "R3. the list shows the customer username" '"customerUsername":"cliente1"' "$op_item"

rev_url="$bff/api/v1/operations/transfers/$rev_id/reversal"
code="$(curl -s -o "$tmp/body" -w '%{http_code}' -b "$jar_c" -H 'Content-Type: application/json' -d '{}' "$rev_url")"
check "R4. cliente1 cannot reverse (403)" 403 "$code"
check "R4. balance unchanged after the denied reversal" "$((rev_before - rev_amount))" "$(balance_of "$own_id")"

code="$(curl -s -o "$tmp/body" -w '%{http_code}' -b "$jar_o" -H 'Content-Type: application/json' -d '{"reason":"e2e reversal"}' "$rev_url")"
check "R5. operador1 POST reversal returns 200" 200 "$code"
contains "R5. status REVERSADA" '"status":"REVERSADA"' "$(cat "$tmp/body")"
contains "R5. reversedBy operador1" '"reversedBy":"operador1"' "$(cat "$tmp/body")"
check "R5. source balance is back to the value before the transfer" "$rev_before" "$(balance_of "$own_id")"

code="$(curl -s -o "$tmp/body" -w '%{http_code}' -b "$jar_o" -H 'Content-Type: application/json' -d '{}' "$rev_url")"
check "R6. second reversal returns 409" 409 "$code"
contains "R6. problem code TRANSFER_ALREADY_REVERSED" TRANSFER_ALREADY_REVERSED "$(cat "$tmp/body")"
check "R6. balance unchanged after the second reversal" "$rev_before" "$(balance_of "$own_id")"

code="$(curl -s -o "$tmp/body" -w '%{http_code}' -b "$jar_c" "$bff/api/v1/transfers/$rev_id")"
check "R7. customer GET transfer returns 200" 200 "$code"
contains "R7. customer sees REVERSADA" '"status":"REVERSADA"' "$(cat "$tmp/body")"

# 4f. Claims assistant (RF9): the text is masked before classification; the body has exactly the three PDF keys.
echo "== Claims"
claim_text='Me robaron: usaron mi CI 4.567.890 y la tarjeta 4111 1111 1111 1111 sin mi permiso. Escriban a ana@mail.com o llamen al 0981 123 456.'
claim_url="$bff/api/v1/claims/classify"
code="$(curl -s -o "$tmp/body" -D "$tmp/headers" -w '%{http_code}' -b "$jar_c" -H 'Content-Type: application/json' \
	-d "{\"text\":\"$claim_text\"}" "$claim_url")"
check "C1. cliente1 POST claims/classify returns 200" 200 "$code"
claim_body="$(cat "$tmp/body")"
check "C2. body has exactly categoria, prioridad and resumen" '["categoria","prioridad","resumen"]' \
	"$(node -e 'console.log(JSON.stringify(Object.keys(JSON.parse(process.argv[1])).sort()))' "$claim_body")"
if grep -qE '"categoria":"(FRAUDE|TRANSFERENCIA|TARJETA|CUENTA|OTRO)"' <<<"$claim_body"; then pass "C3. categoria is in the enum"; else fail "C3. categoria is not in the enum"; fi
if grep -qE '"prioridad":"(ALTA|MEDIA|BAJA)"' <<<"$claim_body"; then pass "C4. prioridad is in the enum"; else fail "C4. prioridad is not in the enum"; fi
resumen_len="$(node -e 'console.log(JSON.parse(process.argv[1]).resumen.length)' "$claim_body")"
if [[ "$resumen_len" =~ ^[0-9]+$ ]] && ((resumen_len > 0 && resumen_len <= 200)); then pass "C5. resumen has 1..200 characters ($resumen_len)"; else fail "C5. resumen length out of range ('$resumen_len')"; fi
source_header="$(grep -i '^x-classifier-source:' "$tmp/headers" | tr -d '\r' | cut -d: -f2- | tr -d '[:space:]' || true)"
if grep -qE '^(LLM|SIMULATED|RULES)$' <<<"$source_header"; then pass "C6. X-Classifier-Source present ($source_header)"; else fail "C6. X-Classifier-Source missing or invalid ('$source_header')"; fi
code="$(curl -s -o /dev/null -w '%{http_code}' -b "$jar_o" -H 'Content-Type: application/json' -d "{\"text\":\"$claim_text\"}" "$claim_url")"
check "C7. operador1 cannot classify claims (403)" 403 "$code"

# 4g. Outbox (RA2): a transfer leaves an event; the relay publishes it; the consumer creates the notice exactly once.
# The count of equal notices is compared before and after, so the check survives reruns on the same database.
echo "== Outbox"
sql() {
	"${compose[@]}" exec -T sqlserver bash -c \
		'/opt/mssql-tools18/bin/sqlcmd -C -S localhost -U sa -P "$MSSQL_SA_PASSWORD" -d banking -h -1 -W -b -Q "SET NOCOUNT ON; $1"' _ "$1"
}
jar_c2="$tmp/cliente2.jar"
code="$(login "$jar_c2" cliente2 'Cliente2!2026')"
check "N0. POST /bff/session cliente2 returns 200" 200 "$code"
outbox_notice="Recibiste PYG 10.000 de ****1234."
sent_notice="Enviaste PYG 10.000 a ****4321."
notice_count() { # notice_count <jar> <message>: how many of the latest 50 notices have exactly that message
	curl -s -b "$1" "$bff/api/v1/notifications?size=50" | { grep -oF -- "\"message\":\"$2\"" || true; } | wc -l | tr -d '[:space:]'
}
received_before="$(notice_count "$jar_c2" "$outbox_notice")"
sent_before="$(notice_count "$jar_c" "$sent_notice")"
code="$(post_transfer "$(cat /proc/sys/kernel/random/uuid)" 10000)"
check "N1. transfer of PYG 10.000 returns 201" 201 "$code"
outbox_id="$(grep -o '"id":"[^"]*"' "$tmp/body" | head -n1 | cut -d'"' -f4)"
received_after="$received_before"
for _ in $(seq 1 15); do
	received_after="$(notice_count "$jar_c2" "$outbox_notice")"
	((received_after > received_before)) && break
	sleep 1
done
check "N2. cliente2 sees exactly one new notice \"$outbox_notice\" within 15 s" "$((received_before + 1))" "$received_after"
check "N3. cliente1 sees exactly one new notice \"$sent_notice\"" "$((sent_before + 1))" "$(notice_count "$jar_c" "$sent_notice")"
code="$(curl -s -o "$tmp/body" -w '%{http_code}' -b "$jar_c2" "$bff/api/v1/notifications?size=50")"
check "N4. GET notifications returns 200" 200 "$code"
if grep -qF -- "$dest_number" "$tmp/body" || grep -qF 1000001234 "$tmp/body"; then fail "N4. notices must not expose a full account number"; else pass "N4. notices have no full account number"; fi
code="$(curl -s -o /dev/null -w '%{http_code}' -b "$jar_o" "$bff/api/v1/notifications")"
check "N5. operador1 cannot read notices (403)" 403 "$code"
outbox_status=""
for _ in $(seq 1 10); do
	outbox_status="$(sql "SELECT status FROM transfers.tbq_outbox WHERE aggregate_id='$outbox_id' AND event_type='TRANSFER_COMPLETED'" | tr -d '[:space:]')"
	[[ "$outbox_status" == "PUBLISHED" ]] && break
	sleep 1
done
check "N6. the outbox event of the transfer is PUBLISHED" PUBLISHED "$outbox_status"
check "N7. the event id is in tbq_processed_events exactly once" 1 \
	"$(sql "SELECT COUNT(*) FROM notifications.tbq_processed_events p JOIN transfers.tbq_outbox o ON o.id=p.event_id WHERE o.aggregate_id='$outbox_id'" | tr -d '[:space:]')"

# 4h. Cross-currency (RA1): quote, PYG -> USD transfer and its reversal. Balances are read right before acting
# and USD amounts are compared in cents (dot stripped), never as floating point.
echo "== Cross-currency (RA1)"
usd_dest_id="cccccccc-0000-0000-0000-000000000004" # cliente2 USD ****8765
usd_dest_number="2000008765"
fx_amount=1500000
fx_credit_cents=20270 # 1.500.000 PYG at the SELL rate 7400 = 202.70 USD
cents() { local c; c="$(tr -d '.' <<<"$1")"; echo "$((10#$c))"; } # USD text with 2 decimals -> integer cents (base 10: "0.50" is not octal)
balance_in() { # balance_in <jar> <account-id>: balance text of an account of the logged-in customer
	curl -s -b "$1" "$bff/api/v1/accounts" | grep -o "\"id\":\"$2\"[^}]*" | grep -o '"balance":"[^"]*"' | cut -d'"' -f4
}
fx_body() { # fx_body <amount> <destination-number>
	echo "{\"sourceAccountId\":\"$own_id\",\"destinationAccountNumber\":\"$2\",\"amount\":\"$1\",\"description\":\"e2e RA1\"}"
}
fx_src_before="$(balance_in "$jar_c" "$own_id")"
fx_dst_before="$(balance_in "$jar_c2" "$usd_dest_id")"

code="$(curl -s -o "$tmp/body" -w '%{http_code}' -b "$jar_c" -H 'Content-Type: application/json' \
	-d "$(fx_body "$fx_amount" "$usd_dest_number")" "$bff/api/v1/transfers/quote")"
body="$(cat "$tmp/body")"
check "X1. POST /api/v1/transfers/quote PYG to USD returns 200" 200 "$code"
contains "X1. creditedAmount 202.70" '"creditedAmount":"202.70"' "$body"
contains "X1. exchangeRate 7400" '"exchangeRate":"7400"' "$body"
contains "X1. rateSide SELL" '"rateSide":"SELL"' "$body"
contains "X1. destinationCurrency USD" '"destinationCurrency":"USD"' "$body"
check "X1. the quote moved no money (source)" "$fx_src_before" "$(balance_in "$jar_c" "$own_id")"
check "X1. the quote moved no money (destination)" "$fx_dst_before" "$(balance_in "$jar_c2" "$usd_dest_id")"

fx_key="$(cat /proc/sys/kernel/random/uuid)"
code="$(curl -s -o "$tmp/body" -w '%{http_code}' -b "$jar_c" -H 'Content-Type: application/json' -H "Idempotency-Key: $fx_key" \
	-d "$(fx_body "$fx_amount" "$usd_dest_number")" "$bff/api/v1/transfers")"
body="$(cat "$tmp/body")"
check "X2. POST /api/v1/transfers PYG to USD returns 201" 201 "$code"
contains "X2. status COMPLETADA" '"status":"COMPLETADA"' "$body"
contains "X2. creditedAmount 202.70" '"creditedAmount":"202.70"' "$body"
contains "X2. creditedCurrency USD" '"creditedCurrency":"USD"' "$body"
contains "X2. exchangeRate 7400" '"exchangeRate":"7400"' "$body"
contains "X2. rateSide SELL" '"rateSide":"SELL"' "$body"
fx_id="$(grep -o '"id":"[^"]*"' <<<"$body" | head -n1 | cut -d'"' -f4)"
check "X2. source PYG debited exactly 1500000" "$((fx_src_before - fx_amount))" "$(balance_in "$jar_c" "$own_id")"
check "X2. destination USD credited exactly 202.70 (cents)" "$(($(cents "$fx_dst_before") + fx_credit_cents))" "$(cents "$(balance_in "$jar_c2" "$usd_dest_id")")"

code="$(curl -s -o "$tmp/body" -w '%{http_code}' -b "$jar_c" -H 'Content-Type: application/json' \
	-d "$(fx_body 1 "$usd_dest_number")" "$bff/api/v1/transfers/quote")"
check "X3. quote of 1 PYG to USD returns 422" 422 "$code"
contains "X3. problem code AMOUNT_TOO_SMALL" AMOUNT_TOO_SMALL "$(cat "$tmp/body")"

code="$(curl -s -o "$tmp/body" -w '%{http_code}' -b "$jar_o" -H 'Content-Type: application/json' -d '{"reason":"e2e RA1"}' \
	"$bff/api/v1/operations/transfers/$fx_id/reversal")"
check "X4. operador1 reverses the cross-currency transfer (200)" 200 "$code"
contains "X4. status REVERSADA" '"status":"REVERSADA"' "$(cat "$tmp/body")"
check "X4. source PYG balance is back" "$fx_src_before" "$(balance_in "$jar_c" "$own_id")"
check "X4. destination USD balance is back" "$fx_dst_before" "$(balance_in "$jar_c2" "$usd_dest_id")"

# 5. Logout
code="$(curl -s -o /dev/null -w '%{http_code}' -X DELETE -b "$jar_c" -c "$jar_c" "$bff/bff/session")"
check "5. DELETE /bff/session returns 204" 204 "$code"
code="$(curl -s -o "$tmp/body" -w '%{http_code}' -b "$jar_c" "$bff/bff/session")"
check "5. GET /bff/session after logout returns 401" 401 "$code"
contains "5. problem code NO_SESSION" NO_SESSION "$(cat "$tmp/body")"

# 6. Audit trail (the SA password is read inside the container and never printed)
echo "== Audit"
audit_count() { sql "SELECT COUNT(*) FROM audit.tbq_audit_log WHERE action='$1' AND actor='$2'" | tr -d '[:space:]'; }
for pair in "LOGIN_SUCCEEDED cliente1" "LOGIN_FAILED cliente1" "ACCESS_DENIED operador1"; do
	read -r action actor <<<"$pair"
	n="$(audit_count "$action" "$actor")"
	if [[ "$n" =~ ^[0-9]+$ ]] && ((n > 0)); then pass "6. audit has $action for $actor ($n)"; else fail "6. audit missing $action for $actor (got '$n')"; fi
done
n="$(sql "SELECT COUNT(*) FROM audit.tbq_audit_log WHERE action='ACCOUNT_ACCESS_DENIED' AND actor='cliente1' AND resource='account:$foreign_id'" | tr -d '[:space:]')"
if [[ "$n" =~ ^[0-9]+$ ]] && ((n > 0)); then pass "A3. audit has ACCOUNT_ACCESS_DENIED for cliente1 on account:$foreign_id ($n)"; else fail "A3. audit missing ACCOUNT_ACCESS_DENIED for cliente1 (got '$n')"; fi
n="$(sql "SELECT COUNT(*) FROM audit.tbq_audit_log WHERE action='TRANSFER_COMPLETED' AND actor='cliente1' AND resource='transfer:$first_id'" | tr -d '[:space:]')"
if [[ "$n" =~ ^[0-9]+$ ]] && ((n > 0)); then pass "T6. audit has TRANSFER_COMPLETED for transfer:$first_id ($n)"; else fail "T6. audit missing TRANSFER_COMPLETED for transfer:$first_id (got '$n')"; fi
n="$(sql "SELECT COUNT(*) FROM audit.tbq_audit_log WHERE action='TRANSFER_REVERSED' AND actor='operador1' AND resource='transfer:$rev_id'" | tr -d '[:space:]')"
if [[ "$n" =~ ^[0-9]+$ ]] && ((n > 0)); then pass "R8. audit has TRANSFER_REVERSED for transfer:$rev_id ($n)"; else fail "R8. audit missing TRANSFER_REVERSED for transfer:$rev_id (got '$n')"; fi
leaks="$(sql "SELECT COUNT(*) FROM audit.tbq_audit_log WHERE CONCAT(actor,'|',role,'|',action,'|',resource,'|',result,'|',ip,'|',correlation_id,'|',detail) LIKE '%Cliente1!2026%'" | tr -d '[:space:]')"
check "6. no audit row contains the password" 0 "$leaks"
n="$(audit_count CLAIM_CLASSIFIED cliente1)"
if [[ "$n" =~ ^[0-9]+$ ]] && ((n > 0)); then pass "C8. audit has CLAIM_CLASSIFIED for cliente1 ($n)"; else fail "C8. audit missing CLAIM_CLASSIFIED for cliente1 (got '$n')"; fi
leaks="$(sql "SELECT COUNT(*) FROM audit.tbq_audit_log WHERE CONCAT(actor,'|',role,'|',action,'|',resource,'|',result,'|',ip,'|',correlation_id,'|',detail) LIKE '%4111%' OR CONCAT(actor,'|',role,'|',action,'|',resource,'|',result,'|',ip,'|',correlation_id,'|',detail) LIKE '%ana@mail.com%'" | tr -d '[:space:]')"
check "C9. no audit row contains the card number or the email of the claim" 0 "$leaks"

echo
if ((failures > 0)); then
	echo "E2E FAILED: $failures check(s) failed."
	exit 1
fi
echo "E2E OK: all checks passed."
