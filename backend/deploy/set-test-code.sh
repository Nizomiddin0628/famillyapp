#!/usr/bin/env bash
# Give a phone number a fixed sign-in code (OTP_TEST_CODES in .env), so the team can sign in
# without an SMS. Nobody opens .env in an editor: only that one line changes, the code is typed
# unseen, and it is never printed or written anywhere else.
#
# Run as root with a terminal (ssh -t):
#   bash /opt/famillyapp/backend/deploy/set-test-code.sh            add a number or change its code
#   bash /opt/famillyapp/backend/deploy/set-test-code.sh --list     the numbers that have a code
#   bash /opt/famillyapp/backend/deploy/set-test-code.sh --remove   take a number's code away
set -euo pipefail

APP="${FAMILY_APP_DIR:-/opt/famillyapp/backend}"  # another folder only for trying the script out
ENV_FILE="$APP/.env"
KEY=OTP_TEST_CODES
PORT=8020

fail() {
    echo "STOP: $*" >&2
    exit 1
}

[[ $EUID -eq 0 ]] || fail "run this as root"
[[ -f "$ENV_FILE" ]] || fail "$ENV_FILE not found; run server-install.sh first"

current() {  # the entries now in .env, one per line
    { grep -m1 "^$KEY=" "$ENV_FILE" || true; } | cut -d= -f2- | tr ',' '\n' | sed 's/^[[:space:]]*//; s/[[:space:]]*$//' | sed '/^$/d'
}

show_numbers() {
    local entries
    entries="$(current)"
    if [[ -z "$entries" ]]; then
        echo "No number has a fixed code."
    else
        echo "Numbers with a fixed code (the codes are not shown):"
        printf '%s\n' "$entries" | cut -d: -f1 | sed 's/^/  /'
    fi
}

ask_number() {  # sets NUMBER to +998 and nine digits
    local typed digits
    read -r -p "Phone number (+998 and 9 digits): " typed
    digits="$(printf '%s' "$typed" | tr -cd '0-9')"
    [[ ${#digits} -eq 12 && "$digits" == 998* ]] && digits="${digits:3}"
    [[ ${#digits} -eq 9 ]] || fail "that is not an Uzbek number: write it like +998901234567 or 901234567"
    NUMBER="+998$digits"
}

save() {  # $1 = the new entries, one per line (may be empty): rewrite that one line of .env
    local value tmp
    value="$(printf '%s' "$1" | sed '/^$/d' | paste -sd, -)"
    tmp="$(mktemp "$APP/.env.new.XXXXXX")"  # made with mode 600, in the same folder
    trap "rm -f '$tmp'" EXIT
    { grep -v "^$KEY=" "$ENV_FILE" || true; } > "$tmp"
    [[ -z "$value" ]] || printf '%s=%s\n' "$KEY" "$value" >> "$tmp"
    # Every other line must be exactly as it was. If not, .env is left alone.
    if ! diff -q <(grep -v "^$KEY=" "$ENV_FILE" || true) <(grep -v "^$KEY=" "$tmp" || true) >/dev/null; then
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

case "${1:-}" in
    --list)
        show_numbers
        exit 0
        ;;
    --remove)
        [[ -t 0 ]] || fail "this asks questions: run it with a terminal (ssh -t ...)"
        show_numbers
        [[ -n "$(current)" ]] || exit 0
        ask_number
        current | grep -q "^$NUMBER:" || fail "$NUMBER has no fixed code"
        save "$(current | grep -v "^$NUMBER:" || true)"
        restart
        echo "Done. $NUMBER signs in with an SMS code again."
        exit 0
        ;;
    "") ;;
    *) fail "unknown option $1 (use --list, --remove or nothing)" ;;
esac

[[ -t 0 ]] || fail "this asks questions: run it with a terminal (ssh -t ...)"
show_numbers
ask_number
read -r -s -p "The code for $NUMBER (6 digits, not shown as you type): " CODE
echo
[[ "$CODE" =~ ^[0-9]{6}$ ]] || fail "the code must be exactly 6 digits; nothing was changed"
read -r -s -p "The same code once more: " AGAIN
echo
[[ "$CODE" == "$AGAIN" ]] || fail "the two codes differ; nothing was changed"
case "$CODE" in
    123456 | 654321 | 000000 | 111111 | 121212 | 112233)
        echo "Note: this code is easy to guess. Fine while only test data is on the server; choose another before real families come."
        ;;
esac

save "$(current | grep -v "^$NUMBER:" || true; printf '%s:%s\n' "$NUMBER" "$CODE")"
unset CODE AGAIN
restart
echo "Done. $NUMBER now signs in with its fixed code; no SMS is sent to it."
