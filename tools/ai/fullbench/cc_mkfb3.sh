#!/bin/bash
# fb3 = fb2 + datapack bench_dp3 + CC computer/monitor at 2800,100,-600 + segment ii (x 1300..4300, z -600) flown 3 times, then left to unload
F=/root/fullbench; G=$F/game; X="env CHAT_WAIT=6 DISPLAY=:77 $F/tools/venv/bin/python $F/tools/xdrive.py"
$F/launch.sh stop >/dev/null 2>&1; sleep 3
W=$G/saves/cc1; rm -rf $W && cp -a $F/worlds/fb2 $W
mkdir -p $W/datapacks $W/computercraft/computer/0 && cp -r $F/cc/bench_dp3 $W/datapacks/ && cp $F/cc/startup.lua $W/computercraft/computer/0/startup.lua
RADAR_JAR=$F/jars/radaraddon-0.1.6.8a-af6ca08b7-BENCHKEY-NOT-DEPLOYABLE.jar WORLD=cc1 $F/launch.sh start
sleep 30; until grep -q "joined the game" $G/logs/latest.log; do sleep 5; done; echo joined
sleep 60
$X cmd "tp @s 2802 101 -590 180 5"; sleep 90
$X cmd "function bench:place"; sleep 25; $X shot $F/shots/fb3-monitor.png
$X cmd "function bench:start"; echo "flying $(date +%T)"
T=$(( $(date +%s) + 330 )); until [ $(date +%s) -ge $T ]; do sleep 10; done
$X cmd "function bench:stop"; sleep 5; $X cmd "tp @s -200 191 -600 180 10"; echo "left $(date +%T)"
T=$(( $(date +%s) + 120 )); until [ $(date +%s) -ge $T ]; do sleep 10; done
grep -o "MPROBE x=[-0-9]* loaded=[01]" $G/logs/latest.log | tail -3
$F/launch.sh stop; sleep 5
rm -f $W/computercraft/computer/0/bench.log
rm -rf $F/worlds/fb3; cp -a $W $F/worlds/fb3; du -sh $F/worlds/fb3; ls $F/worlds/fb3/region | wc -l
