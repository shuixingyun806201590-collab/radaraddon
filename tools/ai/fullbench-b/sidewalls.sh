#!/bin/bash
# Bench B side walls: the three set-ups at fixed cameras, one tag per run (e.g. composite-off / composite-on); mesh-off shots too.
# usage: sidewalls.sh <tag>   (client in the world, mesh on)
T=$1; R=/home/user/radaraddon/docs/ai/tasks/img/farmesh/fullbench-b/3-sidewalls
XD="env DISPLAY=:77 CHAT_WAIT=${CHAT_WAIT:-8} /root/fullbench/tools/venv/bin/python /root/fullbench/tools/xdrive.py"
sh() { sleep "${2:-8}"; DISPLAY=:77 /root/fullbench/tools/venv/bin/python /root/fullbench/tools/xdrive.py shot "$1.png"; }
off_on() { $XD cmd "radar_farmesh off"; sh "$1-mesh-off" 10; $XD cmd "radar_farmesh on"; }
# S1: the DH-covered region seen from outside it (user's "wall over mesh"), and from inside at h300
mkdir -p $R/S1-region-edge $R/S3-dh-sparse
$XD cmd "tp @s 4848.5 300 -2200.5 0 30"; sh $R/S1-region-edge/out-h300-p30-$T 60; off_on $R/S1-region-edge/out-h300-p30-$T
# S3: isolated DH section north of the deep-ocean spot (DH sparse there)
$XD cmd "tp @s 4848.5 300 -1356.5 180 35"; sh $R/S3-dh-sparse/h300-p35-$T 45; off_on $R/S3-dh-sparse/h300-p35-$T
# S2: scattered loaded chunks left behind by fast travel (tp hops 200 m, 4 s apart), looked back at
mkdir -p $R/S2-scattered-after-fast
for x in 5100 5300 5500 5700 5900 6100; do $XD cmd "tp @s $x 150 -2200 270 10"; sleep 4; done
$XD cmd "tp @s 6300 300 -2200 90 40"; sh $R/S2-scattered-after-fast/lookback-h300-p40-$T 20; off_on $R/S2-scattered-after-fast/lookback-h300-p40-$T
$XD cmd "radar_farmesh status"; sleep 3; grep "\[CHAT\]" /root/fullbench/game/logs/latest.log | tail -1 | sed 's/.*\[CHAT\] //' > $R/status-$T.txt
