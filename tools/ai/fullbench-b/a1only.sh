#!/bin/bash
# Bench B dynamic a only: fast travel by tp hops (50 m per hop, ~one hop per frame at the bench's ~1 fps: not the same as
# continuous flight) into fresh ground, plain view (waterdiag 0, no overlay), a screenshot after every hop.
# usage: a1only.sh <outdir>   (client in the world, mesh on)
O=$1; mkdir -p "$O"
XD="env DISPLAY=:77 CHAT_WAIT=10 /root/fullbench/tools/venv/bin/python /root/fullbench/tools/xdrive.py"
LOG=/root/fullbench/game/logs/latest.log
shot() { DISPLAY=:77 /root/fullbench/tools/venv/bin/python /root/fullbench/tools/xdrive.py shot "$1"; }
$XD cmd "radar_farmesh waterdiag 0"
$XD cmd "tp @s 8000 120 -2000 270 20"; sleep 30
for i in $(seq -w 0 29); do
  $XD cmd "tp @s $((8000 + 10#$i * 50)) 120 -2000 270 20"; sleep 1
  r=$(grep "\[CHAT\]" $LOG | tail -1 | sed "s/.*\[CHAT\] //"); echo "$i $r" >> "$O/chat.txt"
  case "$r" in *Incorrect*|*Unknown*) DISPLAY=:77 /root/fullbench/tools/venv/bin/python /root/fullbench/tools/xdrive.py key Escape;; esac
  sleep 1; shot "$O/hop$i.png"
done
$XD cmd "radar_farmesh status"; sleep 3; grep "\[CHAT\]" $LOG | tail -1 | sed 's/.*\[CHAT\] //' > "$O/status.txt"
