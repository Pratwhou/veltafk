#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

if ! command -v node >/dev/null 2>&1; then
  echo "[VeltLauncher] Node.js is required. Install Node.js LTS from https://nodejs.org/"
  exit 1
fi

if [ ! -d "node_modules" ]; then
  echo "[VeltLauncher] First-time setup: installing dependencies..."
  npm install
fi

echo "[VeltLauncher] Starting local engine on http://localhost:3000 ..."
(sleep 1 && (xdg-open http://localhost:3000 2>/dev/null || open http://localhost:3000 2>/dev/null || true)) &
node src/server.js
