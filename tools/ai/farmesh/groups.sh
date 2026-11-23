#!/bin/bash
# Per-group summary of a same-session motion run (fm.rounds=2, fm.speeds=250,400, heights 400,-100):
# void / black / red maxima per group (motion.py), and from fm.log per group: MSPT, near coarseness, come->on-screen, uploads, server ms/tile, made ahead.
# Usage: groups.sh <run dir>
D=$1; T=$(dirname "$0")
echo "camera below ground: $(grep -c 'BELOW GROUND' $D/fm.log)"
grep "^MSPT" $D/fm.log
for sp in 250 400; do for h in 400 -100; do
  echo -n "h$h $sp: "; SPEED_TAG=s${sp}_ python3 $T/motion.py $D $h /tmp/claude-0/sheet-$$.png | grep -E "^void|^pure|^red" | grep -oE "^[a-z]+|max [0-9.]+%" | paste -sd' '
done; done
awk '/^  MESH/{m=$0} /^  SERVER/{sv=$0} /^MEM after h/{print $0; print m; print sv}' $D/fm.log | grep -oE "^MEM after h [-0-9]+ at [0-9]+|uploaded on it [0-9]+ \([^)]*|come -> on screen[^;]*|within 1 km[^;]*|tiles worked out [0-9]+ \([0-9.]+ ms each|made ahead of fast mesh clients [0-9]+"
