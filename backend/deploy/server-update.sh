#!/usr/bin/env bash
# Bring the server to the latest version on GitHub. Run as root:
#   bash /opt/famillyapp/backend/deploy/server-update.sh
# It pulls the code, then runs server-install.sh, which applies everything that changed.
set -euo pipefail

main() {
    cd /opt/famillyapp
    local before after
    before=$(git rev-parse --short HEAD)
    git pull -q --ff-only
    after=$(git rev-parse --short HEAD)
    if [[ "$before" == "$after" ]]; then
        echo "Code already on the latest version ($after)."
    else
        echo "Code updated $before -> $after:"
        git log --format='  %h %s' "$before..$after"
    fi
    bash /opt/famillyapp/backend/deploy/server-install.sh
}

# Everything runs from inside main, and exit is on the same line: git pull may replace this very
# file while it runs, and bash must not read the new version half-way.
main "$@"; exit $?
