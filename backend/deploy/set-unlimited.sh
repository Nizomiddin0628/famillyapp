#!/usr/bin/env bash
# The team's own phone numbers with no plan limits (UNLIMITED_PHONES in .env, billing/services.py):
# a family in which one of them is a parent gets every feature, as many children, adults and
# phones per child as it needs (up to 50). The numbers live only in .env, never in the code,
# because the repository is public. The test family (set-test-code.sh --demo) has no limits anyway.
#
# Run as root with a terminal (ssh -t):
#   bash /opt/famillyapp/backend/deploy/set-unlimited.sh            add a number
#   bash /opt/famillyapp/backend/deploy/set-unlimited.sh --list     the numbers now
#   bash /opt/famillyapp/backend/deploy/set-unlimited.sh --remove   take a number off
set -euo pipefail

APP="${FAMILY_APP_DIR:-/opt/famillyapp/backend}"  # another folder only for trying the script out
ENV_FILE="$APP/.env"
KEY=UNLIMITED_PHONES
PORT=8020
source "$(dirname "$0")/env-lines.sh"

[[ $EUID -eq 0 ]] || fail "run this as root"
[[ -f "$ENV_FILE" ]] || fail "$ENV_FILE not found; run server-install.sh first"

current() {  # the numbers now in .env, one per line
    env_get "$KEY" | tr ',' '\n' | sed 's/^[[:space:]]*//; s/[[:space:]]*$//' | sed '/^$/d'
}

show() {
    local numbers
    numbers="$(current)"
    if [[ -z "$numbers" ]]; then
        echo "No number has unlimited access yet."
    else
        echo "Numbers with no plan limits:"
        printf '%s\n' "$numbers" | sed 's/^/  /'
    fi
}

ask_number() {  # sets NUMBER to +998 and nine digits
    local typed digits
    [[ -t 0 ]] || fail "run it with a terminal: ssh -t famserver \"bash $0\""
    read -r -p "Phone number (+998 and 9 digits): " typed
    digits="$(printf '%s' "$typed" | tr -cd '0-9')"
    [[ ${#digits} -eq 12 && "$digits" == 998* ]] && digits="${digits:3}"
    [[ ${#digits} -eq 9 ]] || fail "that is not an Uzbek number: write it like +998901234567 or 901234567"
    NUMBER="+998$digits"
}

save() {  # $1 = the numbers, one per line
    env_save "$KEY=$(printf '%s\n' "$1" | sed '/^$/d' | sort -u | paste -sd, -)"
    restart_api
}

case "${1:-}" in
    --list)
        show
        ;;
    --remove)
        show
        ask_number
        current | grep -qxF "$NUMBER" || fail "$NUMBER is not on the list"
        save "$(current | grep -vxF "$NUMBER" || true)"
        echo "$NUMBER has the family's own plan again (within 5 minutes)."
        ;;
    "")
        ask_number
        if current | grep -qxF "$NUMBER"; then
            echo "$NUMBER already has no limits."
            exit 0
        fi
        save "$(current; echo "$NUMBER")"
        echo "$NUMBER: the families where it is a parent have no plan limits now (within 5 minutes)."
        ;;
    *)
        fail "unknown option $1 (use --list or --remove, or nothing to add a number)"
        ;;
esac
