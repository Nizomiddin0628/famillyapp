#!/usr/bin/env bash
# Who runs the service and how to reach them, for the privacy policy page (/privacy/) and Google
# Play: OPERATOR_NAME and SUPPORT_CONTACT in .env. Nothing secret: both are shown to everyone.
#
# Run as root with a terminal (ssh -t):
#   bash /opt/famillyapp/backend/deploy/set-contact.sh
set -euo pipefail

APP="${FAMILY_APP_DIR:-/opt/famillyapp/backend}"  # another folder only for trying the script out
ENV_FILE="$APP/.env"
PORT=8020
source "$(dirname "$0")/env-lines.sh"

[[ $EUID -eq 0 ]] || fail "run this as root"
[[ -f "$ENV_FILE" ]] || fail "$ENV_FILE not found; run server-install.sh first"
[[ -t 0 ]] || fail "run it with a terminal: ssh -t famserver \"bash $0\""

NOW_NAME="$(env_get OPERATOR_NAME)"
NOW_CONTACT="$(env_get SUPPORT_CONTACT)"
read -r -p "Who runs the service (a person's full name or a company, as on its papers) [Enter: ${NOW_NAME:-none yet}]: " NAME
NAME="${NAME:-$NOW_NAME}"
read -r -p "Contact for questions (an e-mail, a phone or a Telegram @name) [Enter: ${NOW_CONTACT:-none yet}]: " CONTACT
CONTACT="${CONTACT:-$NOW_CONTACT}"
[[ -n "$NAME" && -n "$CONTACT" ]] || fail "both are needed"
[[ ${#NAME} -le 120 && ${#CONTACT} -le 120 ]] || fail "keep each under 120 characters"
for value in "$NAME" "$CONTACT"; do
    [[ "$value" != \"* && "$value" != \'* && "$value" != *\" && "$value" != *\' ]] || fail "no quotes at the start or the end, please"
done
env_save "OPERATOR_NAME=$NAME" "SUPPORT_CONTACT=$CONTACT"
restart_api
echo "Done. The privacy policy now names: $NAME, contact: $CONTACT"
