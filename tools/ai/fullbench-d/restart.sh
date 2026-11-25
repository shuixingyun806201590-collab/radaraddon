#!/bin/bash
# restart.sh <jar tag> : stop, start WORLD=fbd with the jar + probe, wait for join + 60 s, hide HUD
cd /root/fullbench; ./launch.sh stop >/dev/null 2>&1; sleep 3
RADAR_JAR=jars/ew-$1-BENCHKEY-NOT-DEPLOYABLE.jar PROBE_JAR=jars/stagemark-d-bench-0.1.jar WORLD=fbd ./launch.sh start >/dev/null
sleep 20; until grep -qE "joined the game" game/logs/latest.log 2>/dev/null || ! pgrep -f "gameDir /root/fullbench/game" >/dev/null; do sleep 5; done
sleep 60; DISPLAY=:77 tools/venv/bin/python tools/xdrive.py key F1; grep -c "joined the game" game/logs/latest.log
