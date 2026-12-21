#!/usr/bin/env bash
# The YouTube Data API key for video lessons (YOUTUBE_API_KEY in .env): with it the child's video
# lessons are found on YouTube by subject and class; without it only the videos, playlists and
# channels the parents allowed are shown. The key is free: Google Cloud console, a project,
# "YouTube Data API v3" turned on, then Credentials > Create credentials > API key.
#
# Run as root with a terminal (ssh -t), so the key is typed here and not left in the shell history:
#   ssh -t famserver "bash /opt/famillyapp/backend/deploy/set-youtube.sh"
# Or with the key piped in, when pasting into the hidden question does not work (Windows
# PowerShell, the key copied in Google Cloud):
#   Get-Clipboard | ssh famserver "bash /opt/famillyapp/backend/deploy/set-youtube.sh --stdin"
set -euo pipefail

APP="${FAMILY_APP_DIR:-/opt/famillyapp/backend}"  # another folder only for trying the script out
ENV_FILE="$APP/.env"
PORT=8020
source "$(dirname "$0")/env-lines.sh"

[[ $EUID -eq 0 ]] || fail "run this as root"
[[ -f "$ENV_FILE" ]] || fail "$ENV_FILE not found; run server-install.sh first"
if [[ "${1:-}" == "--stdin" ]]; then
    KEY="$(head -c 200)"
    [[ -n "${KEY//[[:space:]]/}" ]] || fail "no key came in: copy the key in Google Cloud first"
else
    [[ -t 0 ]] || fail "run it with a terminal: ssh -t famserver \"bash $0\""
    read -r -s -p "YouTube Data API key (Enter alone = turn the search off; it does not show while pasted): " KEY
    echo
fi
# A paste from Windows can bring a carriage return, spaces or quotes along: keep the key alone.
KEY="${KEY//[$'\t\r\n \"\'']/}"
if [[ -n "$KEY" ]]; then
    if [[ ! "$KEY" =~ ^[A-Za-z0-9_-]{20,60}$ ]]; then
        # Never the key itself: its length and whether it starts as Google's keys do.
        start="no"; [[ "$KEY" == AIza* ]] && start="yes"
        fail "that does not look like an API key (${#KEY} characters, starts with AIza: $start). Google's keys are 39 characters and start with AIza. In PowerShell paste with a right click."
    fi
    CODE="$(curl -s -o /dev/null -w '%{http_code}' "https://www.googleapis.com/youtube/v3/search?part=id&type=video&maxResults=1&q=matematika&key=$KEY")"
    [[ "$CODE" == "200" ]] || fail "YouTube refused the key (HTTP $CODE): check that YouTube Data API v3 is turned on for its project"
fi
env_save "YOUTUBE_API_KEY=$KEY"
restart_api
if [[ -n "$KEY" ]]; then echo "Done. Video lessons now search YouTube."; else echo "Done. The search is off."; fi
