#!/bin/bash
# Rider-gate three-way run on fb3. Usage: cc_abc.sh <name> <jar>
# 5 min segment ii (generated, unloaded; back and forth x 1300..4300 z -600 over the CC monitor at 2800,100,-600), then
# 5 min segment i (never generated; one way east along z -6000 from x 1300), both at y 700, 60 m/s.
# Samples every 50 s: /forge tps + /radar_vsahead. Phase markers MPHASE in the log.
F=/root/fullbench; G=$F/game; NAME=$1; JAR=$2
OUT=$F/results/cc/abc/$NAME; rm -rf $OUT; mkdir -p $OUT
X="env CHAT_WAIT=6 DISPLAY=:77 $F/tools/venv/bin/python $F/tools/xdrive.py"
$F/launch.sh stop >/dev/null 2>&1; sleep 3
while pgrep -f "Dfm.on=" >/dev/null; do sleep 20; done
ps aux | grep "[j]ava" | cut -c1-160 > $OUT/javas-before.txt
W=$G/saves/cc1; rm -rf $W && cp -a $F/worlds/fb3 $W
sed -i 's/^enableShaders=true/enableShaders=false/' $G/config/oculus.properties
ls $G/crash-reports/ > $OUT/crash-before.txt 2>/dev/null
sha256sum $JAR > $OUT/jar.txt
XMX=${XMX:-6G} RADAR_JAR=$JAR WORLD=cc1 $F/launch.sh start > $OUT/launch.txt
T0=$(date +%s); sleep 30
until grep -q "joined the game" $G/logs/latest.log 2>/dev/null; do sleep 5; pgrep -f "java.*gameDir $G" >/dev/null || { echo "$NAME: exited before join"; exit 1; }; done
echo "$NAME joined after $(( $(date +%s) - T0 )) s"
T=$(( $(date +%s) + 60 )); until [ $(date +%s) -ge $T ]; do sleep 5; done
$X cmd "forge tps"; sleep 8; $X cmd "radar_vsahead"; sleep 8
RESULT="no crash"
for PH in start start_fresh; do
  $X cmd "function bench:$PH"; sleep 3
  grep -q "MPHASE" $G/logs/latest.log || { sleep 15; grep -q "MPHASE" $G/logs/latest.log; } || { echo "$NAME: VOID, phase command not received"; RESULT=void; break; }
  T1=$(date +%s); NEXT=$(( T1 + 50 ))
  while [ $(( $(date +%s) - T1 )) -lt 300 ]; do
    if ! pgrep -f "java.*gameDir $G" >/dev/null; then RESULT="game exited"; break 2; fi
    if [ $(date +%s) -ge $NEXT ]; then $X cmd "forge tps"; sleep 8; $X cmd "radar_vsahead"; NEXT=$(( $(date +%s) + 50 )); fi
    sleep 5
  done
  echo "$NAME phase $PH done $(date +%T)"
done
echo "$NAME: $RESULT"
$X cmd "function bench:stop" 2>/dev/null; sleep 5; $X cmd "radar_vsahead" 2>/dev/null; sleep 10
cp $G/logs/latest.log $G/out.txt $OUT/ 2>/dev/null; cp $W/computercraft/computer/0/bench.log $OUT/ 2>/dev/null
ls $G/crash-reports/ > $OUT/crash-after.txt 2>/dev/null
for c in $(comm -13 $OUT/crash-before.txt $OUT/crash-after.txt); do cp $G/crash-reports/$c $OUT/; done
$F/launch.sh stop >/dev/null 2>&1; sleep 3
grep -h -E "HITCH|stall|Can't keep up|MonitorBlockEntity|Expected CC|RiderChunkGate|MPHASE" $OUT/latest.log | cut -c1-300 > $OUT/events.txt
grep "\[CHAT\]" $OUT/latest.log | grep -E "Overall|riders do not wait|MPHASE" | cut -c1-40,90-700 > $OUT/samples.txt
grep -o "MPROBE x=[-0-9]* loaded=[01]" $OUT/latest.log > $OUT/probe.txt
python3 -I $F/tools/cc_abc_sum.py $OUT | tee $OUT/summary.txt
