#!/usr/bin/env bash
# Real SMS for signing in: Eskiz.uz. Without it only the numbers with a fixed test code can sign
# in (set-test-code.sh); the other codes go to the server log only.
#
# Before: an Eskiz account (my.eskiz.uz) with money on it, and the sign-in text approved in its
# cabinet (Eskiz sends only approved texts), for example:  Birga ilovasi: tasdiqlash kodi {code}
# where {code} stands for the code.
#
# Run as root with a terminal (ssh -t). The password is typed unseen and never printed.
#   bash /opt/famillyapp/backend/deploy/set-sms.sh          switch Eskiz on (or change its account or text)
#   bash /opt/famillyapp/backend/deploy/set-sms.sh --off    codes to the server log again (the account stays)
set -euo pipefail

APP="${FAMILY_APP_DIR:-/opt/famillyapp/backend}"  # another folder only for trying the script out
ENV_FILE="$APP/.env"
PORT=8020
source "$(dirname "$0")/env-lines.sh"

[[ $EUID -eq 0 ]] || fail "run this as root"
[[ -f "$ENV_FILE" ]] || fail "$ENV_FILE not found; run server-install.sh first"

if [[ "${1:-}" == "--off" ]]; then
    env_save "SMS_BACKEND=accounts.sms.ConsoleSmsBackend"
    restart_api
    echo "Done. SMS is off: codes are written to the log (journalctl -u family-api)."
    exit 0
fi
[[ -t 0 ]] || fail "run it with a terminal: ssh -t famserver \"bash $0\""

read -r -p "Eskiz e-mail: " EMAIL
[[ "$EMAIL" == *@*.* && "$EMAIL" != *" "* ]] || fail "that is not an e-mail"
read -r -s -p "Eskiz password (not shown): " PASSWORD
echo
[[ -n "$PASSWORD" ]] || fail "no password typed"
[[ "$PASSWORD" != *$'\n'* && "$PASSWORD" != \"* && "$PASSWORD" != \'* && "$PASSWORD" != *\" && "$PASSWORD" != *\' && "$PASSWORD" == "${PASSWORD#[[:space:]]}" && "$PASSWORD" == "${PASSWORD%[[:space:]]}" ]] \
    || fail "a password starting or ending with a quote or a space cannot be kept in .env; change it in Eskiz"
NOW_TEXT="$(env_get SMS_CODE_TEXT)"
read -r -p "The approved text, with {code} where the code goes [Enter: ${NOW_TEXT:-Tasdiqlash kodi: {code}}]: " TEXT
TEXT="${TEXT:-${NOW_TEXT:-Tasdiqlash kodi: {code}}}"
[[ "$TEXT" == *"{code}"* ]] || fail "the text needs {code} where the code goes"
NOW_FROM="$(env_get ESKIZ_FROM)"
read -r -p "Sender name [Enter: ${NOW_FROM:-4546}]: " FROM
FROM="${FROM:-${NOW_FROM:-4546}}"
[[ "$FROM" =~ ^[A-Za-z0-9._-]{3,11}$ ]] || fail "a sender name is 3 to 11 letters or digits"

# Eskiz must accept the account before anything changes. The password goes in the environment, not on a command line.
ESKIZ_EMAIL="$EMAIL" ESKIZ_PASSWORD="$PASSWORD" python3 -I - <<'PY' || fail "Eskiz did not accept the account (the reason is on the line above); nothing was changed"
import json, os, sys, urllib.error, urllib.parse, urllib.request
fields = urllib.parse.urlencode({"email": os.environ["ESKIZ_EMAIL"], "password": os.environ["ESKIZ_PASSWORD"]}).encode()
try:
    with urllib.request.urlopen(urllib.request.Request("https://notify.eskiz.uz/api/auth/login", data=fields), timeout=20) as answer:
        json.load(answer)["data"]["token"]
except urllib.error.HTTPError as exc:
    sys.exit(f"Eskiz answered {exc.code}: wrong e-mail or password?")
except (OSError, ValueError, KeyError) as exc:
    sys.exit(f"Eskiz could not be reached or answered strangely: {exc.__class__.__name__}")
print("Eskiz accepted the account.")
PY

env_save "SMS_BACKEND=accounts.sms.EskizSmsBackend" "ESKIZ_EMAIL=$EMAIL" "ESKIZ_PASSWORD=$PASSWORD" "ESKIZ_FROM=$FROM" "SMS_CODE_TEXT=$TEXT"
unset PASSWORD
restart_api
echo "Done. Sign-in codes now go by SMS from \"$FROM\" with the text: $TEXT"
echo "Try it: sign in on a phone with a number that has no test code. If no SMS comes:"
echo "  journalctl -u family-api -n 50 --no-pager | grep -i eskiz"
