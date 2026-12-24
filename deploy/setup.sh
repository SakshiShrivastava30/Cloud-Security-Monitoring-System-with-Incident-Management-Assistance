#!/bin/bash
# Writes deploy/.env with fresh random secrets (first run only), then builds and starts everything.
# Usage: SITE_ADDRESS=... ADMIN_EMAIL=... ADMIN_PASSWORD_B64=... deploy/setup.sh
set -euo pipefail
cd "$(dirname "$0")"

if [ ! -f .env ]; then
    # Single quotes keep characters such as $ and # in the password as they are.
    password="$(printf '%s' "$ADMIN_PASSWORD_B64" | base64 -d)"
    case "$password" in *\'*) echo "The admin password can't contain a single quote." >&2; exit 1;; esac
    umask 077
    cat > .env <<ENV
SITE_ADDRESS=$SITE_ADDRESS
ADMIN_EMAIL=$ADMIN_EMAIL
ADMIN_PASSWORD='$password'
DB_PASSWORD=$(openssl rand -hex 24)
JWT_SECRET=$(openssl rand -hex 32)
MONITOR_AGENT_API_KEY=$(openssl rand -hex 24)
ENV
fi

docker compose up -d --build
