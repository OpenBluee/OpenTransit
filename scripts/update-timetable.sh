#!/usr/bin/env bash
set -uo pipefail

cd /opt/opentransit

# Always ensure the API service is brought back up even if a country compile fails
restart_api() {
    echo "[$(date -Is)] Starting opentransit.service..."
    systemctl start opentransit.service || true
}
trap restart_api EXIT

echo "[$(date -Is)] Stopping opentransit.service to free RAM & release mmap handles for compilation..."
systemctl stop opentransit.service || true

COUNTRIES=(cz sk nl ch lu dk ee ie)
FAILED=()

for c in "${COUNTRIES[@]}"; do
    echo "[$(date -Is)] === Compiling country: ${c} ==="
    if /opt/opentransit/compiler/OpenTransit.Compiler --country "$c"; then
        echo "[$(date -Is)] OK: ${c}"
    else
        echo "[$(date -Is)] WARNING: failed to compile ${c} (keeping previous timetable)"
        FAILED+=("$c")
    fi
done

if [ ${#FAILED[@]} -gt 0 ]; then
    echo "[$(date -Is)] Finished with warnings for: ${FAILED[*]}"
else
    echo "[$(date -Is)] All ${#COUNTRIES[@]} countries compiled successfully."
fi

