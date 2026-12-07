#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
export LAN_MEDIA_ROOT="${LAN_MEDIA_ROOT:-$HOME/Movies}"
export LAN_MEDIA_PORT="${LAN_MEDIA_PORT:-8765}"
export LAN_MEDIA_BIND="${LAN_MEDIA_BIND:-0.0.0.0}"
exec node "$ROOT/host/server.mjs"