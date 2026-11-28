#!/usr/bin/env bash
# Bring the server to the latest version on GitHub. Run as root:
#   bash /opt/famillyapp/backend/deploy/server-update.sh
set -euo pipefail

REPO=/opt/famillyapp
APP="$REPO/backend"

cd "$REPO"
before=$(git rev-parse --short HEAD)
git pull -q --ff-only
after=$(git rev-parse --short HEAD)
if [[ "$before" == "$after" ]]; then
    echo "Already on the latest version ($after)."
else
    echo "Updated $before -> $after:"
    git log --format='  %h %s' "$before..$after"
fi

cd "$APP"
.venv/bin/pip install -q -r requirements.txt
runuser -u www-data -- .venv/bin/python manage.py migrate --noinput
.venv/bin/python manage.py collectstatic --noinput -v 0
install -m 644 deploy/family-api.service /etc/systemd/system/family-api.service
systemctl daemon-reload
systemctl restart family-api

sleep 3
echo "Health: $(curl -fsS http://127.0.0.1:8020/health/)"
