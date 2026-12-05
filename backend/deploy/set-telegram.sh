#!/usr/bin/env bash
# The Telegram bot: the weekly report to parents who link it, and SOS messages (0.9.1).
#
# Before: make a bot with @BotFather in Telegram (/newbot) and copy its token.
#
# Run as root with a terminal (ssh -t). The token is typed unseen and never printed.
#   bash /opt/famillyapp/backend/deploy/set-telegram.sh         switch the bot on (or change it)
#   bash /opt/famillyapp/backend/deploy/set-telegram.sh --off   switch it off (links stay for later)
set -euo pipefail

APP="${FAMILY_APP_DIR:-/opt/famillyapp/backend}"  # another folder only for trying the script out
ENV_FILE="$APP/.env"
PORT=8020
source "$(dirname "$0")/env-lines.sh"

[[ $EUID -eq 0 ]] || fail "run this as root"
[[ -f "$ENV_FILE" ]] || fail "$ENV_FILE not found; run server-install.sh first"

if [[ "${1:-}" == "--off" ]]; then
    env_save "TELEGRAM_BOT_TOKEN=" "TELEGRAM_BOT_USERNAME="
    restart_api
    echo "Done. The bot is off: no reports, no SOS messages, no new links."
    exit 0
fi
[[ -t 0 ]] || fail "run it with a terminal: ssh -t famserver \"bash $0\""

read -r -s -p "Bot token from @BotFather (not shown): " TOKEN
echo
[[ "$TOKEN" =~ ^[0-9]{5,}:[A-Za-z0-9_-]{30,}$ ]] || fail "that does not look like a bot token (digits, a colon, then letters)"

# Telegram must know the token before anything changes; it gives the bot's name.
NAME="$(BOT_TOKEN="$TOKEN" python3 -I - <<'PY'
import json, os, sys, urllib.error, urllib.request
try:
    with urllib.request.urlopen(f"https://api.telegram.org/bot{os.environ['BOT_TOKEN']}/getMe", timeout=20) as answer:
        print(json.load(answer)["result"]["username"])
except urllib.error.HTTPError as exc:
    sys.exit(f"Telegram answered {exc.code}: a wrong or revoked token?")
except (OSError, ValueError, KeyError) as exc:
    sys.exit(f"Telegram could not be reached or answered strangely: {exc.__class__.__name__}")
PY
)" || fail "the token was not accepted (the reason is on the line above); nothing was changed"
[[ "$NAME" =~ ^[A-Za-z0-9_]{5,}$ ]] || fail "Telegram gave a strange bot name; nothing was changed"

NOW_GROUP="$(env_get TELEGRAM_ALERT_CHAT_ID)"
read -r -p "The team's group for server errors and new requests: its id, -100... (Enter: ${NOW_GROUP:-none}): " GROUP
GROUP="${GROUP:-$NOW_GROUP}"
[[ -z "$GROUP" || "$GROUP" =~ ^-?[0-9]{5,}$ ]] || fail "a group id is a number like -1001234567890"

SECRET="$(env_get TELEGRAM_WEBHOOK_SECRET)"
[[ "$SECRET" =~ ^[A-Za-z0-9_-]{20,}$ ]] || SECRET="$(python3 -I -c 'import secrets; print(secrets.token_urlsafe(24))')"
env_save "TELEGRAM_BOT_TOKEN=$TOKEN" "TELEGRAM_BOT_USERNAME=$NAME" "TELEGRAM_WEBHOOK_SECRET=$SECRET" "TELEGRAM_ALERT_CHAT_ID=$GROUP"
unset TOKEN
restart_api
if [[ -x "$APP/.venv/bin/python" ]]; then
    (cd "$APP" && runuser -u www-data -- .venv/bin/python manage.py telegram_setup) \
        || fail "the bot's address was not set (the reason is above); fix it and run: cd $APP && runuser -u www-data -- .venv/bin/python manage.py telegram_setup"
fi
echo "Done. The bot is @$NAME. In the app: Profil, Telegram, Ulash."
