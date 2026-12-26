#!/usr/bin/env bash
# Internal entry point. pool.py hands us an already locked FD via pass_fds.
set -euo pipefail
umask 077
export LIBGL_ALWAYS_SOFTWARE=1 GALLIUM_DRIVER=llvmpipe LP_NUM_THREADS=2
here="$(cd -- "$(dirname -- "$0")" && pwd)"
exec python3 -B "$here/pool.py" worker "$@"
