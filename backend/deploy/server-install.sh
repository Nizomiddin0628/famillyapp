#!/usr/bin/env bash
# First-time setup of the API on a shared Ubuntu server that already serves other sites with Caddy.
# Run as root after cloning the repo to /opt/famillyapp:
#   bash /opt/famillyapp/backend/deploy/server-install.sh <host-name>
# Example host name without a bought domain: famillyapp.<ip-with-dashes>.sslip.io
#
# Other sites are not touched: the API gets its own port, service, data folder and Caddy file,
# and the main Caddyfile only gains one "import" line (backed up and validated first).
# Safe to run again: an existing .env and database are kept.
set -euo pipefail

REPO=/opt/famillyapp
APP="$REPO/backend"
DATA=/var/lib/famillyapp
PORT=8020
CADDYFILE=/etc/caddy/Caddyfile
SITE_FILE=/etc/caddy/famillyapp.caddy
IMPORT_LINE="import $SITE_FILE"

if [[ -n "${1:-}" ]]; then
    SITE="$1"
else
    SITE="famillyapp.$(hostname -I | awk '{print $1}' | tr . -).sslip.io"
fi

fail() {
    echo "STOP: $*" >&2
    exit 1
}

[[ $EUID -eq 0 ]] || fail "run this as root"
[[ -f "$APP/manage.py" ]] || fail "$APP/manage.py not found; clone the repo to $REPO first"
command -v caddy >/dev/null || fail "Caddy is not installed on this server"
[[ -f "$CADDYFILE" ]] || fail "$CADDYFILE not found"
python3 -m venv --help >/dev/null || fail "python3-venv is missing: apt-get install python3-venv"
if ss -tln | grep -q "127.0.0.1:$PORT " && ! systemctl is-active -q family-api; then
    fail "port $PORT is already used by another program"
fi
echo "Host name: $SITE"

echo "== 1/5 Data folder $DATA"
install -d -o www-data -g www-data -m 750 "$DATA"

echo "== 2/5 Python packages"
cd "$APP"
[[ -d .venv ]] || python3 -m venv .venv
.venv/bin/pip install -q --upgrade pip
.venv/bin/pip install -q -r requirements.txt

echo "== 3/5 Settings (.env)"
if [[ -f .env ]]; then
    echo "   .env already exists, left as it is"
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
    chown root:www-data .env
    chmod 640 .env
    echo "   .env created for $SITE"
fi

echo "== 4/5 Database, static files and the family-api service (port $PORT)"
runuser -u www-data -- .venv/bin/python manage.py migrate --noinput
.venv/bin/python manage.py collectstatic --noinput -v 0
install -m 644 deploy/family-api.service /etc/systemd/system/family-api.service
systemctl daemon-reload
systemctl enable -q family-api
systemctl restart family-api
sleep 3
echo "   Inside the server: $(curl -fsS "http://127.0.0.1:$PORT/health/")"

echo "== 5/5 Caddy site $SITE"
backup="$CADDYFILE.bak-famillyapp-$(date +%Y%m%d-%H%M%S)"
cp -a "$CADDYFILE" "$backup"
sed "s/SITE_NAME/$SITE/" deploy/famillyapp.caddy > "$SITE_FILE"
grep -qxF "$IMPORT_LINE" "$CADDYFILE" || printf '\n# Family app API\n%s\n' "$IMPORT_LINE" >> "$CADDYFILE"
if ! caddy validate --config "$CADDYFILE" --adapter caddyfile >/tmp/famillyapp-caddy-check.log 2>&1; then
    cp -a "$backup" "$CADDYFILE"
    rm -f "$SITE_FILE"
    cat /tmp/famillyapp-caddy-check.log >&2
    fail "the new Caddy config did not pass the check; the old Caddyfile was put back and the other sites are as before"
fi
if ! systemctl reload caddy; then
    cp -a "$backup" "$CADDYFILE"
    rm -f "$SITE_FILE"
    systemctl reload caddy || true
    fail "Caddy did not accept the reload; the old Caddyfile was put back"
fi
echo "   Caddyfile backup: $backup"

echo
echo "Waiting for the HTTPS certificate (can take up to a minute)..."
if curl -fsS --retry 12 --retry-delay 5 --retry-all-errors "https://$SITE/health/"; then
    echo
    echo "Done. The API is at https://$SITE/api/v1/"
else
    echo "The service runs, but https://$SITE is not answering yet. Run this in a few minutes:"
    echo "  curl https://$SITE/health/"
    echo "If it still fails: journalctl -u caddy -n 50"
fi
echo
echo "Next: create the admin account with"
echo "  cd $APP && runuser -u www-data -- .venv/bin/python manage.py createsuperuser"
