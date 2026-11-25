#!/bin/bash
# One FM2-0 case: fresh copy of the base world, given mesh / DH settings, join, settle, /radar_farmesh selfcheck ${SC:-watch 3}, collect.
# Usage: fm20_case.sh <case-name> <mesh true|false> <dh on|off> [shaders on|off] ; env: JAR (radaraddon jar), SETTLE (s, 90)
F=/root/fullbench; G=$F/game; CASE=$1; MESH=$2; DH=$3; SH=${4:-off}
OUT=$F/results/fm20/$CASE; rm -rf $OUT; mkdir -p $OUT
X="env CHAT_WAIT=6 DISPLAY=:77 $F/tools/venv/bin/python $F/tools/xdrive.py"
$F/launch.sh stop >/dev/null 2>&1; sleep 3
while pgrep -f "Dfm.on=" >/dev/null; do sleep 20; done
rm -rf $G/saves/fb1 && cp -a $F/worlds/fb2 $G/saves/fb1
rm -f $G/radaraddon-selfcheck-*
C=$G/config/radaraddon-dhground.toml; D=$G/config/DistantHorizons.toml; O=$G/config/oculus.properties
cp $D $OUT/DistantHorizons.before.toml
sed -i -E "s/^(\s*)mesh = (true|false)/\1mesh = $MESH/" $C
sed -i -E "s/^(\s*)meshWithShaders = \"[a-z]+\"/\1meshWithShaders = \"${MWS:-off}\"/" $C
if [ "$DH" = off ]; then
  sed -i -E 's/^(\s*)rendererMode = "[A-Z]+"/\1rendererMode = "DISABLED"/; s/^(\s*)enableDistantGeneration = (true|false)/\1enableDistantGeneration = false/' $D
fi
sed -i -E "s/^enableShaders=(true|false)/enableShaders=$([ $SH = on ] && echo true || echo false)/" $O
cp $C $D $O $OUT/
XMX=${XMX:-6G} RADAR_JAR=${JAR:?} WORLD=fb1 $F/launch.sh start > $OUT/launch.txt
T0=$(date +%s); sleep 30
until grep -q "joined the game" $G/logs/latest.log 2>/dev/null; do sleep 5; pgrep -f "java.*gameDir $G" >/dev/null || { echo "$CASE: game exited before joining"; break; }; [ $(( $(date +%s) - T0 )) -gt 900 ] && { echo "$CASE: join timeout"; break; }; done
echo "$CASE joined after $(( $(date +%s) - T0 )) s"
# facing is stored in the fb2 snapshot (yaw 180, pitch 10)
TW=$(date +%s)
while true; do
  $X cmd "radar_farmesh status"; sleep 20
  l=$(grep -o "wanted [0-9]*: come [0-9]*" $G/logs/latest.log | tail -1); w=$(echo "$l" | awk '{print $2}' | tr -d :); c=$(echo "$l" | awk '{print $4}')
  echo "$(date +%T) warm-wait: $l"
  [ -n "$w" ] && [ "$w" -gt 0 ] && [ "$c" = "$w" ] && break
  [ $(( $(date +%s) - TW )) -gt ${WARM_MAX:-2400} ] && { echo "warm-wait timeout"; break; }
  sleep 40
done
CHAT_WAIT=6 $X cmd "radar_farmesh selfcheck ${SC:-watch 3}"; sleep 8
grep "\[CHAT\]" $G/logs/latest.log | tail -2 | cut -c90-400
grep -q "self-check started" $G/logs/latest.log || { sleep 20; grep -q "self-check started" $G/logs/latest.log; } || { echo "$CASE: VOID, selfcheck did not start (keys went to the game)"; $F/launch.sh stop >/dev/null 2>&1; sed -i -E "s/^enableShaders=(true|false)/enableShaders=false/" $O; exit 1; }
T1=$(date +%s)
ps aux | grep "[j]ava.*-Xmx" | cut -c1-160 > $OUT/javas-at-start.txt; free -m > $OUT/mem-at-start.txt
until ls $G/radaraddon-selfcheck-*-frames.csv >/dev/null 2>&1; do sleep 10; pgrep -f "java.*gameDir $G" >/dev/null || { echo "$CASE: game exited during selfcheck"; break; }; [ $(( $(date +%s) - T1 )) -gt 2700 ] && { echo "$CASE: selfcheck timeout"; break; }; done
sleep 5; echo "$CASE selfcheck took $(( $(date +%s) - T1 )) s"
ps aux | grep "[j]ava.*-Xmx" | cut -c1-160 > $OUT/javas-at-end.txt
$X shot $OUT/end.png
cp $G/radaraddon-selfcheck-* $OUT/ 2>/dev/null; cp $G/logs/latest.log $OUT/; ls $G/crash-reports/ > $OUT/crash-list.txt 2>/dev/null
$F/launch.sh stop >/dev/null 2>&1; sleep 3
# restore the user's values
sed -i -E "s/^(\s*)mesh = (true|false)/\1mesh = true/" $C
cp $OUT/DistantHorizons.before.toml $D
sed -i -E "s/^enableShaders=(true|false)/enableShaders=false/" $O
sed -i -E "s/^(\s*)meshWithShaders = \"[a-z]+\"/\1meshWithShaders = \"off\"/" $C
ls $OUT
