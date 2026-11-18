#!/usr/bin/env bash
# RA6 evidence: N simultaneous transfers from the same account, against the RUNNING stack
# (docker compose or dev). It does not start anything.
# Usage: ./scripts/ra6-concurrency.sh [amount] [count]     (defaults: 100000 and 50)
#   e.g. ./scripts/ra6-concurrency.sh 400000 50
# Source: cliente1 PYG ****1234. Destination: cliente2 PYG ****4321 (2000004321). Both from the seed.
# Checks: final source balance = initial - (completed x amount); destination credited the same;
# no negative balance; one new ledger entry on the source per completed transfer.
# Output is also saved to docs/evidencia/ra6-<date>.txt. Exits non-zero if a check fails.
set -euo pipefail

cd "$(dirname "$0")/.."

amount="${1:-100000}"
count="${2:-50}"
[[ "$amount" =~ ^[1-9][0-9]*$ ]] || { echo "amount must be a positive integer (PYG): got '$amount'." >&2; exit 1; }
[[ "$count" =~ ^[1-9][0-9]*$ ]] || { echo "count must be a positive integer: got '$count'." >&2; exit 1; }

env_value() { grep -E "^$2=" "$1" | head -n1 | cut -d= -f2-; } # env_value <file> <name>
bff_port="$(env_value bff/.env BFF_PORT 2>/dev/null || true)"
bff="http://localhost:${bff_port:-3000}"

source_id="cccccccc-0000-0000-0000-000000000001"      # cliente1 PYG ****1234
dest_id="cccccccc-0000-0000-0000-000000000003"        # cliente2 PYG ****4321
dest_number="2000004321"

tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
mkdir -p docs/evidencia
out="docs/evidencia/ra6-$(date +%F-%H%M%S).txt"

new_key() { if command -v uuidgen >/dev/null 2>&1; then uuidgen; else cat /proc/sys/kernel/random/uuid; fi; }

login() { # login <jar> <user> <password>
	local code
	code="$(curl -s -o /dev/null -w '%{http_code}' -c "$1" -H 'Content-Type: application/json' \
		-d "{\"username\":\"$2\",\"password\":\"$3\"}" "$bff/bff/session" || true)"
	[[ "$code" == "200" ]] || { echo "Login of $2 failed (HTTP $code). Is the stack up at $bff?" >&2; exit 1; }
}

balance() { # balance <jar> <account-id>
	curl -s -b "$1" "$bff/api/v1/accounts" | grep -o "\"id\":\"$2\"[^}]*" | grep -o '"balance":"[^"]*"' | cut -d'"' -f4
}

entries_total() { # entries_total <jar> <account-id>: totalItems of the ledger entries
	curl -s -b "$1" "$bff/api/v1/accounts/$2/entries?size=1" | grep -o '"totalItems":[0-9]*' | cut -d: -f2
}

transfer_one() { # transfer_one <jar> <index>: prints the HTTP status
	curl -s -o /dev/null -w '%{http_code}\n' -b "$1" -H 'Content-Type: application/json' \
		-H "Idempotency-Key: $(new_key)" --max-time 60 \
		-d "{\"sourceAccountId\":\"$source_id\",\"destinationAccountNumber\":\"$dest_number\",\"amount\":\"$amount\",\"description\":\"RA6 #$2\"}" \
		"$bff/api/v1/transfers" || echo "000"
}
export -f transfer_one new_key
export bff source_id dest_number amount

run() {
	jar_c="$tmp/cliente1.jar"
	jar_d="$tmp/cliente2.jar"
	login "$jar_c" cliente1 'Cliente1!2026'
	login "$jar_d" cliente2 'Cliente2!2026'

	src_before="$(balance "$jar_c" "$source_id")"
	dst_before="$(balance "$jar_d" "$dest_id")"
	entries_before="$(entries_total "$jar_c" "$source_id")"

	echo "== RA6: $count simultaneous transfers of PYG $amount from ****1234 to ****4321"
	echo "date: $(date -Is)"
	echo "stack: $bff"

	echo "== Firing $count requests in parallel (one Idempotency-Key each)"
	seq 1 "$count" | xargs -P "$count" -I{} bash -c 'transfer_one "$0" "$1"' "$jar_c" {} >"$tmp/statuses"

	src_after="$(balance "$jar_c" "$source_id")"
	dst_after="$(balance "$jar_d" "$dest_id")"
	entries_after="$(entries_total "$jar_c" "$source_id")"

	ok201="$(grep -c '^201$' "$tmp/statuses" || true)"
	ok422="$(grep -c '^422$' "$tmp/statuses" || true)"
	other=$((count - ok201 - ok422))

	expected_src=$((src_before - ok201 * amount))
	expected_dst_delta=$((ok201 * amount))
	dst_delta=$((dst_after - dst_before))
	new_entries=$((entries_after - entries_before))

	echo
	echo "requests (N)           : $count"
	echo "amount each            : PYG $amount"
	echo "source balance         : initial $src_before -> final $src_after"
	echo "destination balance    : initial $dst_before -> final $dst_after (delta $dst_delta)"
	echo "responses              : 201 = $ok201 | 422 = $ok422 | other = $other"
	echo "expected source final  : $src_before - $ok201 x $amount = $expected_src"
	echo "new entries on source  : $new_entries (expected $ok201)"
	echo

	failures=0
	verdict() { # verdict <description> <test arguments...>
		local description="$1"
		shift
		if test "$@"; then echo "OK   $description"; else echo "FAIL $description"; failures=$((failures + 1)); fi
	}
	verdict "source final balance == initial - completed x amount" "$src_after" -eq "$expected_src"
	verdict "destination delta == completed x amount" "$dst_delta" -eq "$expected_dst_delta"
	verdict "source balance is not negative" "$src_after" -ge 0
	verdict "new ledger entries on source == completed transfers" "$new_entries" -eq "$ok201"
	verdict "every response was 201 or 422 (no 5xx, no timeouts)" "$other" -eq 0

	echo
	if ((failures > 0)); then echo "RA6 FAILED: $failures check(s) failed."; return 1; fi
	echo "RA6 OK: all checks passed."
}

# Run, show and save the output (the exit code of `run` is kept through the pipe).
set +e
run 2>&1 | tee "$out"
code="${PIPESTATUS[0]}"
set -e
echo "Evidence saved to $out"
exit "$code"
