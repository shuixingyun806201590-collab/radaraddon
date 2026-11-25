#!/bin/bash
# Bench B, WATER-0: one group of screenshots at one camera, the client already in the world.
# usage: water0_group.sh <outdir> <x> <y> <z> <yaw> <pitch> <diag list, e.g. "0 1 2 3 4 5"> [sweep pitches, e.g. "10 20 35 50 70 90"] [sweep diags, e.g. "0 1"]
# Writes <outdir>/<tag>.png and the chat replies (latest.log [CHAT] lines) to <outdir>/chat.txt.
set -u
O=$1; X=$2; Y=$3; Z=$4; YAW=$5; PITCH=$6; DIAGS=$7; SWEEP=${8:-}; SWD=${9:-0}
mkdir -p "$O"
XD="env DISPLAY=:77 CHAT_WAIT=${CHAT_WAIT:-10} /root/fullbench/tools/venv/bin/python /root/fullbench/tools/xdrive.py"
LOG=/root/fullbench/game/logs/latest.log
shot() { sleep "${SETTLE:-8}"; DISPLAY=:77 /root/fullbench/tools/venv/bin/python /root/fullbench/tools/xdrive.py shot "$O/$1.png"; }
cmd() { $XD cmd "$1"; sleep 2; grep "\[CHAT\]" $LOG | tail -1 | sed 's/.*\[CHAT\] //' >> "$O/chat.txt"; }
cmd "tp @s $X $Y $Z $YAW $PITCH"
sleep "${LOADWAIT:-60}"
for d in $DIAGS; do
  cmd "radar_farmesh waterdiag $d"
  shot "p${PITCH}-diag$d"
done
for p in $SWEEP; do
  cmd "tp @s $X $Y $Z $YAW $p"
  for d in $SWD; do
    cmd "radar_farmesh waterdiag $d"
    shot "sweep-p$p-diag$d"
  done
done
cmd "radar_farmesh waterdiag 0"
cmd "radar_farmesh status"
