#!/bin/bash
# Bench B ④-3: force every composite fallback in turn at fixed cameras; screenshot + status after each.
# usage: fallbacks.sh <outdir>   (client in the world, meshComposite=true, mesh on)
O=$1; mkdir -p "$O"
XD="env DISPLAY=:77 CHAT_WAIT=${CHAT_WAIT:-10} /root/fullbench/tools/venv/bin/python /root/fullbench/tools/xdrive.py"
LOG=/root/fullbench/game/logs/latest.log
sh() { sleep "${2:-10}"; DISPLAY=:77 /root/fullbench/tools/venv/bin/python /root/fullbench/tools/xdrive.py shot "$O/$1.png"; }
st() { $XD cmd "radar_farmesh status"; sleep 3; grep "\[CHAT\]" $LOG | tail -1 | sed 's/.*\[CHAT\] //' > "$O/status-$1.txt"; grep -o "composite: [^;]*\(; [^;]*\)\{0,3\}" "$O/status-$1.txt" | head -1 >> "$O/summary.txt"; }
for cam in "water 4848.5 100 -1356.5 180 17" "walls 4848.5 300 -2200.5 0 30"; do
  set -- $cam; C=$1
  $XD cmd "tp @s $2 $3 $4 $5 $6"; sleep "${LOADWAIT:-60}"
  for r in none off fabulous fbo depth shader failed none2; do r0=$r; r=${r%2};
    $XD cmd "radar_farmesh composite force $r"; sleep 2
    grep "\[CHAT\]" $LOG | tail -1 | sed 's/.*\[CHAT\] //' >> "$O/summary.txt"
    sh "$C-force-$r0"; echo "== $C $r0" >> "$O/summary.txt"; st "$C-$r0"
  done
done
$XD cmd "radar_farmesh composite force none"
