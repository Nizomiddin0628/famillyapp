#!/usr/bin/env bash
# Set up or bring up to date the API on a shared Ubuntu server that serves other sites with Caddy.
# Run as root from the cloned repo (server-update.sh runs it after every git pull):
#   bash /opt/famillyapp/backend/deploy/server-install.sh [host-name]
# The host name is needed only the first time; later it is read from .env.
# Example without a bought domain: famillyapp.<ip-with-dashes>.sslip.io
#
# Other sites are not touched: the API has its own port, service, database, data folder and Caddy
# file, and the main Caddyfile only gains one "import" line (backed up and validated first).
# Safe to run again and again: existing settings, data and passwords are kept.
set -euo pipefail

REPO=/opt/famillyapp
APP="$REPO/backend"
DATA=/var/lib/famillyapp
PORT=8020
DB_NAME=famillyapp
REDIS_DB=7
CADDYFILE=/etc/caddy/Caddyfile
SITE_FILE=/etc/caddy/famillyapp.caddy
IMPORT_LINE="import $SITE_FILE"

fail() {
    echo "STOP: $*" >&2
    exit 1
}

env_value() {  # print the value of KEY from .env (empty when missing)
    grep -m1 "^$1=" "$APP/.env" 2>/dev/null | cut -d= -f2- || true
}

[[ $EUID -eq 0 ]] || fail "run this as root"
[[ -f "$APP/manage.py" ]] || fail "$APP/manage.py not found; clone the repo to $REPO first"
command -v caddy >/dev/null || fail "Caddy is not installed on this server"
[[ -f "$CADDYFILE" ]] || fail "$CADDYFILE not found"
python3 -m venv --help >/dev/null || fail "python3-venv is missing: apt-get install python3-venv"
if ss -tln | grep -q "127.0.0.1:$PORT " && ! systemctl is-active -q family-api; then
    fail "port $PORT is already used by another program"
fi

if [[ -n "${1:-}" ]]; then
    SITE="$1"
elif [[ -n "$(env_value ALLOWED_HOSTS)" ]]; then
    SITE="$(env_value ALLOWED_HOSTS | cut -d, -f1)"
else
    SITE="famillyapp.$(hostname -I | awk '{print $1}' | tr . -).sslip.io"
fi
echo "Host name: $SITE"
cd "$APP"

echo "== 1/7 Data folder and Python packages"
install -d -o www-data -g www-data -m 750 "$DATA"
install -d -o www-data -g www-data -m 750 "$DATA/media"
[[ -d .venv ]] || python3 -m venv .venv
.venv/bin/pip install -q --upgrade pip
.venv/bin/pip install -q -r requirements.txt

echo "== 2/7 Settings (.env)"
if [[ -f .env ]]; then
    echo "   .env exists, kept"
else
    secret=$(python3 -c 'import secrets; print(secrets.token_urlsafe(50))')
    umask 027
    cat > .env <<EOF
DEBUG=false
SECRET_KEY=$secret
ALLOWED_HOSTS=$SITE,localhost,127.0.0.1
CSRF_TRUSTED_ORIGINS=https://$SITE
SQLITE_PATH=$DATA/db.sqlite3
COOKIE_SECURE=true
DOCS_PUBLIC=false
NUM_PROXIES=1
SMS_BACKEND=accounts.sms.ConsoleSmsBackend
OTP_DEBUG_ECHO=false
EOF
    umask 022
    echo "   .env created for $SITE"
fi
if [[ -z "$(env_value MEDIA_ROOT)" ]]; then
    echo "MEDIA_ROOT=$DATA/media" >> .env
    echo "   task photos will be kept in $DATA/media (7 days)"
fi
chown root:www-data .env
chmod 640 .env

echo "== 3/7 PostgreSQL database"
if [[ -n "$(env_value DATABASE_URL)" ]]; then
    echo "   already set, kept"
elif command -v psql >/dev/null && runuser -u postgres -- psql -tAc 'SELECT 1' >/dev/null 2>&1; then
    password=$(python3 -c 'import secrets; print(secrets.token_urlsafe(32))')
    if [[ "$(runuser -u postgres -- psql -tAc "SELECT 1 FROM pg_roles WHERE rolname='$DB_NAME'")" == 1 ]]; then
        runuser -u postgres -- psql -q -c "ALTER ROLE $DB_NAME WITH LOGIN PASSWORD '$password'"
    else
        runuser -u postgres -- psql -q -c "CREATE ROLE $DB_NAME WITH LOGIN PASSWORD '$password'"
    fi
    if [[ "$(runuser -u postgres -- psql -tAc "SELECT 1 FROM pg_database WHERE datname='$DB_NAME'")" != 1 ]]; then
        runuser -u postgres -- createdb -O "$DB_NAME" "$DB_NAME"
    fi
    sed -i '/^DATABASE_URL=/d' .env
    echo "DATABASE_URL=postgres://$DB_NAME:$password@127.0.0.1:5432/$DB_NAME" >> .env
    if [[ -f "$DATA/db.sqlite3" ]]; then
        mv "$DATA/db.sqlite3" "$DATA/db.sqlite3.before-postgres"
        echo "   the old SQLite file was renamed to db.sqlite3.before-postgres (not used any more)"
    fi
    echo "   database $DB_NAME ready"
else
    echo "   PostgreSQL is not available here; the API stays on SQLite"
fi

echo "== 4/7 Redis"
if [[ -n "$(env_value REDIS_URL)" ]]; then
    echo "   already set, kept"
elif command -v redis-cli >/dev/null && [[ "$(redis-cli -n "$REDIS_DB" ping 2>/dev/null)" == PONG ]]; then
    sed -i '/^REDIS_URL=/d' .env
    echo "REDIS_URL=redis://127.0.0.1:6379/$REDIS_DB" >> .env
    echo "   Redis database $REDIS_DB will hold rate limits and cached plans"
else
    echo "   Redis is not reachable without a password; each worker counts rate limits on its own"
fi

echo "== 5/7 Database tables and static files"
# Version 0.2 rewrote the first migrations while there was no real data yet. An SQLite file made by
# 0.1 does not match them, so it is put aside and a fresh one is made (it held only the admin account).
if [[ -z "$(env_value DATABASE_URL)" ]]; then
    sqlite_file="$(env_value SQLITE_PATH)"
    if [[ -n "$sqlite_file" && -f "$sqlite_file" ]] && ! python3 - "$sqlite_file" <<'PY'
import sqlite3, sys
tables = {row[0] for row in sqlite3.connect(sys.argv[1]).execute("SELECT name FROM sqlite_master WHERE type='table'")}
sys.exit(0 if "accounts_authsession" in tables or "django_migrations" not in tables else 1)
PY
    then
        mv "$sqlite_file" "$sqlite_file.before-0.2"
        echo "   an SQLite file from version 0.1 was renamed to $(basename "$sqlite_file").before-0.2"
    fi
fi
runuser -u www-data -- .venv/bin/python manage.py migrate --noinput
.venv/bin/python manage.py collectstatic --noinput -v 0

echo "== 6/7 Services: family-api (port $PORT), hourly cleanup, 5-minute phone watch, weekly reports"
install -m 644 deploy/family-api.service /etc/systemd/system/family-api.service
install -m 644 deploy/family-cleanup.service /etc/systemd/system/family-cleanup.service
install -m 644 deploy/family-cleanup.timer /etc/systemd/system/family-cleanup.timer
install -m 644 deploy/family-watch.service /etc/systemd/system/family-watch.service
install -m 644 deploy/family-watch.timer /etc/systemd/system/family-watch.timer
install -m 644 deploy/family-weekly.service /etc/systemd/system/family-weekly.service
install -m 644 deploy/family-weekly.timer /etc/systemd/system/family-weekly.timer
systemctl daemon-reload
systemctl enable -q family-api
systemctl restart family-api
systemctl enable -q --now family-cleanup.timer
systemctl enable -q --now family-watch.timer
systemctl enable -q --now family-weekly.timer
sleep 3
echo "   Inside the server: $(curl -fsS "http://127.0.0.1:$PORT/health/")"

echo "== 7/7 Caddy site $SITE"
new_site="$(sed "s/SITE_NAME/$SITE/" deploy/famillyapp.caddy)"
if [[ -f "$SITE_FILE" && "$(cat "$SITE_FILE")" == "$new_site" ]] && grep -qxF "$IMPORT_LINE" "$CADDYFILE"; then
    echo "   unchanged, Caddy not reloaded"
else
    stamp=$(date +%Y%m%d-%H%M%S)
    backup="$CADDYFILE.bak-famillyapp-$stamp"
    cp -a "$CADDYFILE" "$backup"
    [[ -f "$SITE_FILE" ]] && cp -a "$SITE_FILE" "$SITE_FILE.bak-$stamp"
    restore() {
        cp -a "$backup" "$CADDYFILE"
        if [[ -f "$SITE_FILE.bak-$stamp" ]]; then cp -a "$SITE_FILE.bak-$stamp" "$SITE_FILE"; else rm -f "$SITE_FILE"; fi
    }
    printf '%s\n' "$new_site" > "$SITE_FILE"
    grep -qxF "$IMPORT_LINE" "$CADDYFILE" || printf '\n# Family app API\n%s\n' "$IMPORT_LINE" >> "$CADDYFILE"
    if ! caddy validate --config "$CADDYFILE" --adapter caddyfile >/tmp/famillyapp-caddy-check.log 2>&1; then
        restore
        cat /tmp/famillyapp-caddy-check.log >&2
        fail "the new Caddy config did not pass the check; the old files were put back and the other sites are as before"
    fi
    if ! systemctl reload caddy; then
        restore
        systemctl reload caddy || true
        fail "Caddy did not accept the reload; the old files were put back"
    fi
    echo "   Caddy reloaded. Backup of the Caddyfile: $backup"
fi

echo
if curl -fsS --retry 12 --retry-delay 5 --retry-all-errors "https://$SITE/health/" >/tmp/famillyapp-health.json; then
    echo "Through HTTPS:      $(cat /tmp/famillyapp-health.json)"
    echo "Done. The API is at https://$SITE/api/v1/"
else
    echo "The service runs, but https://$SITE is not answering yet. Try in a few minutes:"
    echo "  curl https://$SITE/health/"
    echo "If it still fails: journalctl -u caddy -n 50"
fi

has_admin=$(runuser -u www-data -- .venv/bin/python manage.py shell -v 0 -c \
    "from accounts.models import User; print(User.objects.filter(is_superuser=True).exists())")
if [[ "$has_admin" != "True" ]]; then
    echo
    echo "There is no admin account in this database yet. Create one with:"
    echo "  cd $APP && runuser -u www-data -- .venv/bin/python manage.py createsuperuser"
fi
