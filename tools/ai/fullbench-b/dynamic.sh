#!/bin/bash
# Bench B ④-a/b dynamic cases (client in the world, meshComposite=true, mesh on).
# usage: dynamic.sh <outdir>
#  a1: fly by tp hops (50 m per hop, one hop per ~1.5 s, i.e. ~33 m/s at the bench's 1 fps) into fresh ground with the
#      owner overlay + waterdiag 6 on, a screenshot after every hop (frame sequence for review);
#  a2: stop at a fresh spot and screenshot every 3 s for 60 s while the chunks come in (fixed camera: per-pixel flicker);
#  b : dimension switches (nether and back) x3, mesh off/on x5, status after each block; GL debug lines counted from the log.
O=$1; mkdir -p "$O/a1" "$O/a2"
XD="env DISPLAY=:77 CHAT_WAIT=${CHAT_WAIT:-8} /root/fullbench/tools/venv/bin/python /root/fullbench/tools/xdrive.py"
LOG=/root/fullbench/game/logs/latest.log
shot() { DISPLAY=:77 /root/fullbench/tools/venv/bin/python /root/fullbench/tools/xdrive.py shot "$1"; }
st() { $XD cmd "radar_farmesh status"; sleep 3; grep "\[CHAT\]" $LOG | tail -1 | sed 's/.*\[CHAT\] //' > "$O/status-$1.txt"; }
gl0=$(grep -c "OpenGL debug message" $LOG)
st start
$XD cmd "radar_farmesh composite owner true"; $XD cmd "radar_farmesh waterdiag 6"
$XD cmd "tp @s 8000 120 -2000 270 20"; sleep 30
for i in $(seq -w 0 29); do CHAT_WAIT=10 $XD cmd "tp @s $((8000 + 10#$i * 50)) 120 -2000 270 20"; sleep 1; r=$(grep "\[CHAT\]" $LOG | tail -1 | sed "s/.*\[CHAT\] //"); echo "$i $r" >> "$O/a1/chat.txt"; case "$r" in *Incorrect*|*Unknown*) DISPLAY=:77 /root/fullbench/tools/venv/bin/python /root/fullbench/tools/xdrive.py key Escape;; esac; sleep 1; shot "$O/a1/hop$i.png"; done   # a failed (mangled) command leaves the chat open: closed with Escape only then; replies kept to check every hop landed
st after-a1
$XD cmd "tp @s 12000 120 -6000 270 20"
for i in $(seq -w 0 19); do sleep 3; shot "$O/a2/t$i.png"; done
st after-a2
$XD cmd "radar_farmesh composite owner false"; $XD cmd "radar_farmesh waterdiag 0"
for k in 1 2 3; do
  $XD cmd "execute in minecraft:the_nether run tp @s 0 100 0"; sleep 25
  $XD cmd "execute in minecraft:overworld run tp @s 4848.5 100 -1356.5 180 17"; sleep 40
done
st after-dims
for k in 1 2 3 4 5; do $XD cmd "radar_farmesh off"; sleep 6; $XD cmd "radar_farmesh on"; sleep 20; done
st after-toggles
echo "OpenGL debug messages during the run: $(( $(grep -c "OpenGL debug message" $LOG) - gl0 ))" > "$O/gl.txt"
grep "OpenGL debug message" $LOG | tail -20 >> "$O/gl.txt"
