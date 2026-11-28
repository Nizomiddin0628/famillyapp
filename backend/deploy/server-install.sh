#!/usr/bin/env bash
# First-time setup of the API on an Ubuntu 22.04/24.04 server. Run as root after cloning the repo:
#   bash /opt/famillyapp/backend/deploy/server-install.sh <server-ip>
# Safe to run again: it keeps an existing .env and database.
set -euo pipefail

REPO=/opt/famillyapp
APP="$REPO/backend"
DATA=/var/lib/famillyapp
ADDRESS="${1:-$(hostname -I | awk '{print $1}')}"

if [[ $EUID -ne 0 ]]; then
    echo "Run this as root." >&2
    exit 1
fi
if [[ ! -f "$APP/manage.py" ]]; then
    echo "$APP/manage.py not found. Clone the repo to $REPO first." >&2
    exit 1
fi
if [[ -z "$ADDRESS" ]]; then
    echo "Pass the server's public IP address: bash $0 <server-ip>" >&2
    exit 1
fi

echo "== 1/6 System packages"
apt-get update -q
DEBIAN_FRONTEND=noninteractive apt-get install -y -q python3-venv nginx git curl

echo "== 2/6 Data folder $DATA"
install -d -o www-data -g www-data -m 750 "$DATA"

echo "== 3/6 Python packages"
cd "$APP"
[[ -d .venv ]] || python3 -m venv .venv
.venv/bin/pip install -q --upgrade pip
.venv/bin/pip install -q -r requirements.txt

echo "== 4/6 Settings (.env)"
if [[ -f .env ]]; then
    echo "   .env already exists, left as it is"
else
    secret=$(python3 -c 'import secrets; print(secrets.token_urlsafe(50))')
    umask 027
    cat > .env <<EOF
DEBUG=false
SECRET_KEY=$secret
ALLOWED_HOSTS=$ADDRESS,localhost,127.0.0.1
SQLITE_PATH=$DATA/db.sqlite3
# No HTTPS yet. Change to true once a domain and certificate are in place.
COOKIE_SECURE=false
DOCS_PUBLIC=false
NUM_PROXIES=1
SMS_BACKEND=accounts.sms.ConsoleSmsBackend
OTP_DEBUG_ECHO=false
EOF
    umask 022
    chown root:www-data .env
    chmod 640 .env
    echo "   .env created for $ADDRESS"
fi

echo "== 5/6 Database and static files"
runuser -u www-data -- .venv/bin/python manage.py migrate --noinput
.venv/bin/python manage.py collectstatic --noinput -v 0

echo "== 6/6 Service and nginx"
install -m 644 deploy/family-api.service /etc/systemd/system/family-api.service
sed "s/SERVER_NAME/$ADDRESS/" deploy/nginx.conf > /etc/nginx/sites-available/family-api
ln -sf /etc/nginx/sites-available/family-api /etc/nginx/sites-enabled/family-api
nginx -t
systemctl daemon-reload
systemctl enable --now family-api
systemctl restart family-api
systemctl reload nginx

sleep 3
echo
echo "Inside the server:  $(curl -fsS http://127.0.0.1:8010/health/)"
echo "Through nginx:      $(curl -fsS -H "Host: $ADDRESS" http://127.0.0.1/health/)"
echo
echo "Done. Open http://$ADDRESS/health/ in a browser."
echo "Next: create the admin account with"
echo "  cd $APP && runuser -u www-data -- .venv/bin/python manage.py createsuperuser"
