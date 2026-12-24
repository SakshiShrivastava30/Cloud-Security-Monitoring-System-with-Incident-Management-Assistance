#!/bin/bash
# Puts the newest code from GitHub on the server. Data and secrets are kept.
set -euo pipefail
cd "$(dirname "$0")/.."
git pull --ff-only
deploy/setup.sh
docker image prune -f
