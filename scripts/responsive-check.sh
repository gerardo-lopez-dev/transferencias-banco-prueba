#!/usr/bin/env bash
# Responsive check in a real headless Chrome against the RUNNING stack (docker compose or dev).
# It does not start anything. Opens every screen as cliente1 and operador1 at 375 and 768 px and fails if
# the page scrolls sideways, a container hides content behind a horizontal scroll, or «Reversar» is out of view.
# Usage: ./scripts/responsive-check.sh            (base URL from bff/.env, default http://localhost:3000)
#        CHROME_BIN=/path/to/chrome ./scripts/responsive-check.sh
# Screenshots go to docs/evidencia/responsive/. Exits non-zero if a screen fails.
set -euo pipefail

cd "$(dirname "$0")/.."

command -v node >/dev/null 2>&1 || { echo "node not found: Node 24 or later is needed." >&2; exit 1; }

chrome="${CHROME_BIN:-}"
if [[ -z "$chrome" ]]; then
	for candidate in google-chrome-stable google-chrome chromium chromium-browser; do
		if command -v "$candidate" >/dev/null 2>&1; then chrome="$candidate"; break; fi
	done
fi
[[ -n "$chrome" ]] || { echo "Chrome or Chromium not found: install it or set CHROME_BIN." >&2; exit 1; }

env_value() { grep -E "^$2=" "$1" | head -n1 | cut -d= -f2-; } # env_value <file> <name>
bff_port="$(env_value bff/.env BFF_PORT 2>/dev/null || true)"
base="http://localhost:${bff_port:-3000}"

curl -fsS -o /dev/null "$base/bff/health" || { echo "The stack is not running at $base: start it first (docker compose up)." >&2; exit 1; }

out="docs/evidencia/responsive"
rm -rf "$out"
node scripts/responsive-check.mjs "$chrome" "$base" "$out"
