#!/usr/bin/env bash
set -euo pipefail

# Promote an existing account to ADMIN, or register it via the backend API and
# then mark it ADMIN + verified in PostgreSQL.
#
# Usage:
#   ./scripts/add-admin.sh <email> [password] [display-name]
#
# Reads DB_URL, DB_USERNAME, and DB_PASSWORD from environment variables or
# backend/.env (if present). Override the API base URL with API_BASE_URL
# (defaults to http://localhost:10004).

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
ENV_FILE="$REPO_ROOT/backend/.env"

read_env_var() {
  local key="$1"
  local file="$2"
  [[ -f "$file" ]] || return 1
  local line
  line="$(grep -E "^[[:space:]]*${key}=" "$file" | tail -n 1 || true)"
  [[ -n "$line" ]] || return 1
  local val="${line#*=}"
  # Trim surrounding whitespace and optional matching quotes.
  val="${val#"${val%%[![:space:]]*}"}"
  val="${val%"${val##*[![:space:]]}"}"
  if [[ "$val" =~ ^\"(.*)\"$ || "$val" =~ ^\'(.*)\'$ ]]; then
    val="${BASH_REMATCH[1]}"
  fi
  printf '%s' "$val"
}

if [[ $# -lt 1 || $# -gt 3 ]]; then
  echo "Usage: $0 <email> [password] [display-name]" >&2
  exit 1
fi

EMAIL="$(printf '%s' "$1" | tr '[:upper:]' '[:lower:]' | sed 's/^[[:space:]]*//;s/[[:space:]]*$//')"
PASSWORD="${2:-}"
DISPLAY_NAME="${3:-Admin}"
API_BASE_URL="${API_BASE_URL:-http://localhost:10004}"
API_BASE_URL="${API_BASE_URL%/}"

if [[ -z "$EMAIL" || "$EMAIL" != *"@"* ]]; then
  echo "Error: provide a valid email address." >&2
  exit 1
fi

DB_URL="${DB_URL:-$(read_env_var DB_URL "$ENV_FILE" || true)}"
DB_USERNAME="${DB_USERNAME:-$(read_env_var DB_USERNAME "$ENV_FILE" || true)}"
DB_PASSWORD="${DB_PASSWORD:-$(read_env_var DB_PASSWORD "$ENV_FILE" || true)}"

DB_URL="${DB_URL:-jdbc:postgresql://127.0.0.1:5432/shortly}"
DB_USERNAME="${DB_USERNAME:-shortly}"

# Convert JDBC URL to a libpq URI and drop JDBC-only query params (e.g. reWriteBatchedInserts).
PSQL_URL="${DB_URL#jdbc:}"
PSQL_URL="${PSQL_URL%%\?*}"

for cmd in psql curl python3; do
  if ! command -v "$cmd" >/dev/null 2>&1; then
    echo "Error: required command '$cmd' not found." >&2
    exit 1
  fi
done

run_psql() {
  PGUSER="$DB_USERNAME" PGPASSWORD="${DB_PASSWORD:-}" \
    psql "$PSQL_URL" -v ON_ERROR_STOP=1 -Atq "$@"
}

# Check if the account already exists.
EXISTS="$(run_psql -v email="$EMAIL" <<'SQL'
SELECT 1 FROM app_user WHERE email = :'email' LIMIT 1;
SQL
)"

if [[ "$EXISTS" != "1" ]]; then
  if [[ -z "$PASSWORD" ]]; then
    read -rsp "Password for new admin ($EMAIL, 8-72 chars): " PASSWORD
    echo
  fi

  if [[ ${#PASSWORD} -lt 8 || ${#PASSWORD} -gt 72 ]]; then
    echo "Error: password must be between 8 and 72 characters." >&2
    exit 1
  fi

  PAYLOAD="$(printf '%s\n%s\n%s' "$EMAIL" "$PASSWORD" "$DISPLAY_NAME" | python3 -c '
import json, sys
email, password, display_name = sys.stdin.read().split("\n", 2)
print(json.dumps({
    "email": email,
    "password": password,
    "displayName": display_name,
}))
')"

  RESP_FILE="$(mktemp)"
  trap 'rm -f "$RESP_FILE"' EXIT

  echo "Registering $EMAIL via $API_BASE_URL/api/v1/auth/register ..."
  HTTP_CODE="$(printf '%s' "$PAYLOAD" | curl -sS -o "$RESP_FILE" -w '%{http_code}' \
    -X POST "$API_BASE_URL/api/v1/auth/register" \
    -H 'Content-Type: application/json' \
    --data-binary @-)"

  if [[ "$HTTP_CODE" != "200" && "$HTTP_CODE" != "201" ]]; then
    echo "Error: registration failed (HTTP $HTTP_CODE):" >&2
    cat "$RESP_FILE" >&2
    echo >&2
    exit 1
  fi
fi

RESULT="$(run_psql -v email="$EMAIL" <<'SQL'
UPDATE app_user
SET role = 'ADMIN',
    status = 'ACTIVE',
    email_verified_at = COALESCE(email_verified_at, NOW()),
    updated_at = NOW()
WHERE email = :'email'
RETURNING id, email, role, status, email_verified_at IS NOT NULL;
SQL
)"

if [[ -z "$RESULT" ]]; then
  echo "Error: could not find or update user '$EMAIL'." >&2
  exit 1
fi

echo "Done! Updated account (id|email|role|status|verified):"
echo "  $RESULT"
echo
echo "Sign out and sign back in if already logged in, then open /admin."
