#!/usr/bin/env bash
# Switch push on: put the Firebase service-account key on the server and tell the API to use it.
# Nobody opens .env in an editor: only PUSH_BACKEND and FCM_CREDENTIALS_FILE change, every other
# line is checked to stay as it was. The key is never printed.
#
# 1. Firebase console, Project settings, Service accounts, "Generate new private key": a .json file.
# 2. Copy it to the server (PowerShell):  scp "$HOME\Downloads\<the file>.json" famserver:/root/fcm-key.json
# 3. Run as root:  bash /opt/famillyapp/backend/deploy/set-firebase.sh /root/fcm-key.json
#    The copy in /root is removed once the key is in place.
#    --off switches push back off (messages go to the log again); the key file stays.
set -euo pipefail

APP="${FAMILY_APP_DIR:-/opt/famillyapp/backend}"   # another folder only for trying the script out
DATA="${FAMILY_DATA_DIR:-/var/lib/famillyapp}"
ENV_FILE="$APP/.env"
KEY_FILE="$DATA/fcm.json"
PORT=8020

fail() {
    echo "STOP: $*" >&2
    exit 1
}

[[ $EUID -eq 0 ]] || fail "run this as root"
[[ -f "$ENV_FILE" ]] || fail "$ENV_FILE not found; run server-install.sh first"
[[ -d "$DATA" ]] || fail "$DATA not found; run server-install.sh first"

save() {  # $1 = PUSH_BACKEND, $2 = FCM_CREDENTIALS_FILE: rewrite those two lines of .env only
    local tmp
    tmp="$(mktemp "$APP/.env.new.XXXXXX")"  # mode 600, in the same folder
    trap "rm -f '$tmp'" EXIT
    { grep -v -e "^PUSH_BACKEND=" -e "^FCM_CREDENTIALS_FILE=" "$ENV_FILE" || true; } > "$tmp"
    printf 'PUSH_BACKEND=%s\nFCM_CREDENTIALS_FILE=%s\n' "$1" "$2" >> "$tmp"
    if ! diff -q <(grep -v -e "^PUSH_BACKEND=" -e "^FCM_CREDENTIALS_FILE=" "$ENV_FILE" || true) \
                 <(grep -v -e "^PUSH_BACKEND=" -e "^FCM_CREDENTIALS_FILE=" "$tmp" || true) >/dev/null; then
        fail "the new file would differ in other lines too; .env was not changed"
    fi
    chown --reference="$ENV_FILE" "$tmp"
    chmod --reference="$ENV_FILE" "$tmp"
    mv "$tmp" "$ENV_FILE"
    trap - EXIT
}

restart() {
    if ! command -v systemctl >/dev/null || ! systemctl cat family-api >/dev/null 2>&1; then
        echo "The family-api service is not installed here; nothing was restarted."
        return
    fi
    systemctl restart family-api
    local health=""
    for _ in 1 2 3 4 5 6 7 8 9 10; do
        sleep 1
        if health="$(curl -fsS "http://127.0.0.1:$PORT/health/" 2>/dev/null)"; then
            break
        fi
    done
    [[ -n "$health" ]] || fail "family-api does not answer after the restart: journalctl -u family-api -n 50 --no-pager"
    echo "family-api restarted: $health"
}

if [[ "${1:-}" == "--off" ]]; then
    save "push.backends.ConsoleBackend" ""
    restart
    echo "Done. Push is off: messages are written to the log (journalctl -u family-api)."
    exit 0
fi

SOURCE="${1:-}"
[[ -n "$SOURCE" ]] || fail "give the key file: bash $0 /root/fcm-key.json (or --off)"
[[ -f "$SOURCE" ]] || fail "$SOURCE not found; copy it first: scp \"\$HOME\\Downloads\\<the file>.json\" famserver:/root/fcm-key.json"

# The file must be a service-account key: its project and e-mail are shown, the key itself never.
PROJECT="$(python3 -I - "$SOURCE" <<'PY'
import json, sys
try:
    with open(sys.argv[1], encoding="utf-8") as f:
        key = json.load(f)
except (OSError, ValueError) as exc:
    sys.exit(f"not a JSON file: {exc.__class__.__name__}")
missing = [name for name in ("type", "project_id", "private_key", "client_email", "token_uri") if not key.get(name)]
if key.get("type") != "service_account" or missing:
    sys.exit("not a Firebase service-account key (Project settings, Service accounts, Generate new private key)")
print(key["project_id"], key["client_email"])
PY
)" || fail "the file was not accepted (the reason is on the line above); nothing was changed"

install -o root -g www-data -m 640 "$SOURCE" "$KEY_FILE"
rm -f "$SOURCE"
save "push.backends.FcmBackend" "$KEY_FILE"
restart
echo "Done. Push is on for the Firebase project: $PROJECT"
echo "The key is in $KEY_FILE (root:www-data 640); the copy in ${SOURCE%/*} was removed."
