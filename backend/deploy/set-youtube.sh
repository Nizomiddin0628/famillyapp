#!/usr/bin/env bash
# The YouTube Data API key for video lessons (YOUTUBE_API_KEY in .env): with it the child's video
# lessons are found on YouTube by subject and class; without it only the videos, playlists and
# channels the parents allowed are shown. The key is free: Google Cloud console, a project,
# "YouTube Data API v3" turned on, then Credentials > Create credentials > API key.
#
# Run as root with a terminal (ssh -t), so the key is typed here and not left in the shell history:
#   ssh -t famserver "bash /opt/famillyapp/backend/deploy/set-youtube.sh"
set -euo pipefail

APP="${FAMILY_APP_DIR:-/opt/famillyapp/backend}"  # another folder only for trying the script out
ENV_FILE="$APP/.env"
PORT=8020
source "$(dirname "$0")/env-lines.sh"

[[ $EUID -eq 0 ]] || fail "run this as root"
[[ -f "$ENV_FILE" ]] || fail "$ENV_FILE not found; run server-install.sh first"
[[ -t 0 ]] || fail "run it with a terminal: ssh -t famserver \"bash $0\""

read -r -s -p "YouTube Data API key (Enter alone = turn the search off): " KEY
echo
if [[ -n "$KEY" ]]; then
    [[ "$KEY" =~ ^[A-Za-z0-9_-]{20,60}$ ]] || fail "that does not look like an API key"
    CODE="$(curl -s -o /dev/null -w '%{http_code}' "https://www.googleapis.com/youtube/v3/search?part=id&type=video&maxResults=1&q=matematika&key=$KEY")"
    [[ "$CODE" == "200" ]] || fail "YouTube refused the key (HTTP $CODE): check that YouTube Data API v3 is turned on for its project"
fi
env_save "YOUTUBE_API_KEY=$KEY"
restart_api
if [[ -n "$KEY" ]]; then echo "Done. Video lessons now search YouTube."; else echo "Done. The search is off."; fi
