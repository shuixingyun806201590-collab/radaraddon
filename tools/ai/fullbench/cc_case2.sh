#!/bin/bash
# CC:Tweaked monitor crash repro on the full pack. Usage: cc_case.sh <name> <radaraddon jar> <max minutes>
# World: copy of fb2 + datapack bench_dp (computer + 3x2 monitor at -200 100 -600, a tick function that carries the player
# 2 m/tick = 40 m/s east/west for 10 s each at y 700 from x -200 to +200, i.e. across the 10-chunk view edge of the monitor)
# + startup.lua refreshing the monitor every 0.05 s. Every 2 min: /forge tps and /radar_vsahead to the log. Stops on crash or time.
F=/root/fullbench; G=$F/game; NAME=$1; JAR=$2; MAXMIN=${3:-20}
OUT=$F/results/cc/$NAME; rm -rf $OUT; mkdir -p $OUT
X="env CHAT_WAIT=6 DISPLAY=:77 $F/tools/venv/bin/python $F/tools/xdrive.py"
$F/launch.sh stop >/dev/null 2>&1; sleep 3
while pgrep -f "Dfm.on=" >/dev/null; do sleep 20; done
W=$G/saves/cc1; rm -rf $W && cp -a $F/worlds/fb2 $W
mkdir -p $W/datapacks $W/computercraft/computer/0 && cp -r $F/cc/${DP:-bench_dp} $W/datapacks/ && cp $F/cc/startup.lua $W/computercraft/computer/0/startup.lua
sed -i 's/^enableShaders=true/enableShaders=false/' $G/config/oculus.properties
ls $G/crash-reports/ > $OUT/crash-before.txt 2>/dev/null
sha256sum $JAR > $OUT/jar.txt
XMX=${XMX:-6G} RADAR_JAR=$JAR WORLD=cc1 $F/launch.sh start > $OUT/launch.txt
T0=$(date +%s); sleep 30
until grep -q "joined the game" $G/logs/latest.log 2>/dev/null; do sleep 5; pgrep -f "java.*gameDir $G" >/dev/null || { echo "$NAME: exited before join"; break; }; done
echo "$NAME joined after $(( $(date +%s) - T0 )) s"
T=$(( $(date +%s) + 60 )); until [ $(date +%s) -ge $T ]; do sleep 5; done
$X cmd "tp @s ${MX:-2802} 101 -590 180 5"; T=$(( $(date +%s) + 90 )); until [ $(date +%s) -ge $T ]; do sleep 5; done
$X cmd "function bench:place"; sleep 25; $X shot $OUT/monitor.png
$X cmd "forge tps"; sleep 8; $X cmd "radar_vsahead"; sleep 8
$X cmd "function bench:start"; sleep 5
grep "\[CHAT\]" $G/logs/latest.log | tail -6 | cut -c90-300
T1=$(date +%s); NEXT=$T1; RESULT="no crash"
while [ $(( $(date +%s) - T1 )) -lt $(( MAXMIN * 60 )) ]; do
  if ! pgrep -f "java.*gameDir $G" >/dev/null; then RESULT="game exited"; break; fi
  if [ $(date +%s) -ge $NEXT ]; then $X cmd "forge tps"; sleep 8; $X cmd "radar_vsahead"; NEXT=$(( $(date +%s) + ${EVERY:-120} )); echo "$(date +%T) sample"; fi
  sleep 10
done
echo "$NAME: $RESULT after $(( $(date +%s) - T1 )) s of flight"
$X shot $OUT/end.png 2>/dev/null
$X cmd "function bench:stop" 2>/dev/null; sleep 5; $X cmd "radar_vsahead" 2>/dev/null; sleep 8
cp $G/logs/latest.log $OUT/; cp $W/computercraft/computer/0/bench.log $OUT/ 2>/dev/null; cp $G/out.txt $OUT/ 2>/dev/null
ls $G/crash-reports/ > $OUT/crash-after.txt 2>/dev/null
for c in $(comm -13 $OUT/crash-before.txt $OUT/crash-after.txt); do cp $G/crash-reports/$c $OUT/; done
$F/launch.sh stop >/dev/null 2>&1; sleep 3
grep -h -E "HITCH|stall|Can.t keep up|MonitorBlockEntity|RiderChunkGate" $OUT/latest.log | cut -c1-300 > $OUT/hitch-lines.txt
grep "\[CHAT\]" $OUT/latest.log | grep -i -E "tps|mspt|tick time|vsahead|fastPlayers|on their way|vanilla" | cut -c90-600 > $OUT/samples.txt
grep -o "MPROBE x=[-0-9]* loaded=[01]" $OUT/latest.log > $OUT/probe.txt
wc -l $OUT/hitch-lines.txt $OUT/samples.txt; ls $OUT
