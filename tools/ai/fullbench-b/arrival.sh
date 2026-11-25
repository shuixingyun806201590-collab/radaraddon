#!/bin/bash
# Bench B: tiles' arrival after a cold start (meshDiskCacheMB=0 -> every client start is cold for the mesh).
# usage: arrival.sh <jar> <tag> <outdir>
# Starts the client on world fbb, teleports to the deep-ocean spot as soon as the player has joined, then asks for
# /radar_farmesh status every ~15 s until wanted == come == live; writes the time series and the last status text.
J=$1; T=$2; O=$3; mkdir -p "$O"
LOG=/root/fullbench/game/logs/latest.log
XD="env DISPLAY=:77 CHAT_WAIT=${CHAT_WAIT:-8} /root/fullbench/tools/venv/bin/python /root/fullbench/tools/xdrive.py"
cd /root/fullbench && ./launch.sh stop >/dev/null 2>&1; sleep 5
rm -f $LOG   # else the previous run's "joined" line is seen before this client has loaded
RD=${RD:-8} WORLD=fbb RADAR_JAR="$J" EXTRA_MODS=/root/fullbench/jars/stagemark-bench-0.1.jar ./launch.sh start >/dev/null
t0=$(date +%s)
until grep -q "Tester joined the game" $LOG 2>/dev/null; do sleep 5; done
tj=$(date +%s); sleep 10
$XD cmd "tp @s 4848.5 100 -1356.5 180 17"; tt=$(date +%s)
echo "tag $T jar $(sha256sum "$J" | cut -c1-16) start->join $((tj - t0)) s" > "$O/arrival-$T.txt"
while :; do
  $XD cmd "radar_farmesh status"; sleep 3
  S=$(grep "\[CHAT\]" $LOG | grep "FAR-MESH on" | tail -1 | sed 's/.*\[CHAT\] //')
  L=$(echo "$S" | grep -o "wanted [0-9]*: come [0-9]*, on screen (live) [0-9]*")
  now=$(date +%s); echo "$((now - tt)) s after tp: $L" >> "$O/arrival-$T.txt"
  w=$(echo "$L" | awk '{print $2}' | tr -d :); c=$(echo "$L" | awk '{print $4}' | tr -d ,); lv=$(echo "$L" | awk '{print $NF}')
  if [ -n "$w" ] && [ "$w" != 0 ] && [ "$w" = "$c" ] && [ "$w" = "$lv" ]; then echo "ALL LIVE $((now - tt)) s after tp" >> "$O/arrival-$T.txt"; break; fi
  [ $((now - tt)) -gt ${MAXS:-1500} ] && { echo "TIMEOUT" >> "$O/arrival-$T.txt"; break; }
  sleep 12
done
echo "$S" > "$O/status-$T.txt"
