#!/usr/bin/env bash
# Separate Worker, D1 and web demo for the 1.3.1 checkout.
set -euo pipefail
cd -- "$(dirname -- "$0")/../.."
root=$PWD
via_dir=${VIA_LOCAL_DIR:-/workspace/scratch/via-v131-local}
via_tools=${VIA_TOOLCHAIN_DIR:-/workspace/scratch/via-android-toolchain}
via_backend=${VIA_BACKEND_TOOLS_DIR:-/workspace/scratch/via-traslados-cloud}
parent_git=${VIA_SOURCE_REPO:-/workspace/via-traslados}
wrangler="$via_backend/tools/node_modules/.bin/wrangler"
export PATH="$via_tools/node22/bin:$PATH"
export XDG_CONFIG_HOME="$via_dir/config" WRANGLER_SEND_METRICS=false
mkdir -p "$via_dir/config"

case "${1:-}" in
    init)
        # Pinned Pages QA snapshot. The production Worker serves a separate bundle.
        qa_ref=e70d71edba7d3d80b727327182d4a4ae64307723
        if ! git -C "$parent_git" cat-file -e "$qa_ref^{commit}" 2>/dev/null; then
            git -C "$parent_git" fetch --no-tags origin "$qa_ref"
        fi
        mkdir -p "$via_dir/web"
        git -C "$parent_git" archive "$qa_ref:pages" | tar -x -C "$via_dir/web"
        printf '%s\n' "window.VIA_CONFIG = Object.freeze({demo:true, apiUrl:''});" > "$via_dir/web/config.js"
        cat > "$via_dir/web/_headers" <<'HEADERS'
/*
  Content-Security-Policy: default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; connect-src 'self'; frame-src 'none'; form-action 'self'
  X-Robots-Tag: noindex
HEADERS
        python3 - "$root" "$via_dir" <<'PY'
import json
import sys
from pathlib import Path

root, local = map(Path, sys.argv[1:])
config = {
    "name": "via-v131-local",
    "main": str(root / "backend/worker.js"),
    "compatibility_date": "2026-11-04",
    "workers_dev": False,
    "assets": {"directory": str(local / "web"), "binding": "ASSETS", "run_worker_first": ["/api/*"]},
    "d1_databases": [{"binding": "DB", "database_name": "via-v131-local",
                      "database_id": "00000000-0000-4000-8000-000000000131", "remote": False}],
}
(local / "wrangler.json").write_text(json.dumps(config, indent=2) + "\n")
PY
        cat backend/schema.sql backend/migrations/*.sql > "$via_dir/schema.sql"
        "$wrangler" d1 execute DB --local --config "$via_dir/wrangler.json" \
            --persist-to "$via_dir/d1" --file "$via_dir/schema.sql" > "$via_dir/schema-init.json"
        ;;
    start)
        exec "$wrangler" dev --local --config "$via_dir/wrangler.json" \
            --persist-to "$via_dir/d1" --ip 127.0.0.1 --port 3001 --inspector-port 9231
        ;;
    *)
        printf 'Uso: %s init|start\n' "$0" >&2
        exit 2
        ;;
esac
