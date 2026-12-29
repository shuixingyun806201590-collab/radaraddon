#!/usr/bin/env bash
# TK-017's worker owns slot 0. Keep slot 1 unavailable exactly for this JVM's lifetime.
set -euo pipefail
[[ ${TK017_SLOT:-} == 0 && ${TK017_POOL_ROOT:-} == /tmp/tk017_pool &&
   ${TK017_CLIENT_ID:-} =~ ^[a-f0-9]{32}$ && $PWD == "$TK017_POOL_ROOT/clients/$TK017_CLIENT_ID" ]] ||
  { echo "No exclusive TK-017 window" >&2; exit 2; }
exec flock --nonblock --no-fork "$TK017_POOL_ROOT/slots/slot_1.lock" java "$@"
