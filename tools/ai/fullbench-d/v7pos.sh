#!/bin/bash
# v7pos.sh <tag> "<tp args>" : mesh on -> S frame x2 ; mesh off -> R0 x2 ; mesh on again. Screens to shots/.
cd /root/fullbench; X="env DISPLAY=:77 tools/venv/bin/python tools/xdrive.py"; T=$1
CHAT_WAIT=3 $X cmd "tp @s $2"; sleep 40
CHAT_WAIT=3 $X cmd "radar_farmesh on"; sleep 60
for i in 1 2; do CHAT_WAIT=3 $X cmd "stagemark veil $T-S-$i"; sleep 15; done; $X shot shots/v7-$T-S.png
CHAT_WAIT=3 $X cmd "radar_farmesh off"; sleep 20
for i in 1 2; do CHAT_WAIT=3 $X cmd "stagemark veil $T-R0-$i"; sleep 15; done; $X shot shots/v7-$T-R0.png
CHAT_WAIT=3 $X cmd "radar_farmesh on"; sleep 5
cd game/stagemark; python3 /home/user/radaraddon/tools/ai/fullbench-d/veil_analyze.py $T-R0-1-* $T-R0-2-* $T-S-1-* --out /root/fullbench/shots/v7-$T
