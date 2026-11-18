#!/usr/bin/env bash
# Creates one .env per component (backend, bff, frontend) from its .env.example, with random keys.
# An existing .env is never touched. Secret values are never printed.
# Usage: ./scripts/init-env.sh
set -euo pipefail

cd "$(dirname "$0")/.."

command -v openssl >/dev/null 2>&1 || { echo "openssl not found: it is needed to generate the keys." >&2; exit 1; }

# set_value <file> <name> <value>: replaces "<name>=" with "<name>=<value>" without sed or regex,
# so values with '/', '+', '=' or '&' (base64) are written as they are.
set_value() {
	local file="$1" name="$2" value="$3" tmp
	tmp="$(mktemp)"
	while IFS= read -r line || [[ -n "$line" ]]; do
		if [[ "$line" == "$name=" ]]; then
			printf '%s=%s\n' "$name" "$value"
		else
			printf '%s\n' "$line"
		fi
	done <"$file" >"$tmp"
	cat "$tmp" >"$file"
	rm -f "$tmp"
}

for component in backend bff frontend; do
	env_file="$component/.env"
	example="$component/.env.example"

	if [[ -f "$env_file" ]]; then
		echo "kept $env_file"
		continue
	fi
	[[ -f "$example" ]] || { echo "Missing $example." >&2; exit 1; }

	cp "$example" "$env_file"
	chmod 600 "$env_file"

	case "$component" in
	backend)
		# SQL Server policy: upper + lower + digit + symbol, 16+ chars. Only [A-Za-z0-9!] is used,
		# so it is safe in .env, JDBC and docker compose (no ';', '$', quotes, '#', spaces or '=').
		set_value "$env_file" DB_PASSWORD "Aa1!$(openssl rand -hex 12)"
		set_value "$env_file" JWT_SECRET "$(openssl rand -base64 48)"
		;;
	bff)
		set_value "$env_file" BFF_SESSION_KEY "$(openssl rand -hex 32)"
		set_value "$env_file" BFF_COOKIE_SECURE false
		;;
	esac
	echo "created $env_file"
done
