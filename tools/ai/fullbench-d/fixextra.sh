#!/bin/bash
# fix jar, NODH, no shaders: (1) h578 noon west + back-sunset east ratio shots (mesh on, arrival); (2) island truth: mesh off, top-down over estimated spots
cd /root/fullbench; X="env DISPLAY=:77 tools/venv/bin/python tools/xdrive.py"; O=results/v8/Ufix2; mkdir -p $O results/v8/islands
c() { CHAT_WAIT=3 $X cmd "$1" >/dev/null 2>&1; sleep 3; }
c "radar_farmesh on"; c "weather clear"; c "tp @s 808.5 578 -223.5 90 0"; c "time set 6000"
for i in $(seq 30); do c "radar_farmesh status"; c "radar_farmesh holes"; sleep 6
  s=$(grep "\[CHAT\].*FAR-MESH on" game/logs/latest.log | tail -1 | grep -oE "wanted [0-9]+: come [0-9]+, on screen \(live\) [0-9]+"); ho=$(grep "\[CHAT\].*FAR-MESH holes" game/logs/latest.log | tail -1 | grep -oE "holes: [0-9]+" | grep -oE "[0-9]+")
  echo "$(date +%T) $s holes ${ho:-?}" >> $O/arrival.txt; set -- $(echo "$s" | grep -oE "[0-9]+"); [ -n "$1" ] && [ "$1" = "$2" ] && [ "$1" = "$3" ] && [ "${ho:-1}" = 0 ] && break; sleep 15; done
c "tp @s 808.5 578 -223.5 90 0"; sleep 6; $X shot $O/fm_sc_h578_t6000_west_Ufix2.png
c "time set 12500"; sleep 4; c "tp @s 808.5 578 -223.5 -90 0"; sleep 6; $X shot $O/fm_sc_h578_t12500_east_Ufix2.png
c "time set 6000"; c "radar_farmesh off"; $X key F1; sleep 2
for p in "a -1789 1216" "b -2119 793" "c -1634 -1226"; do set -- $p
  c "tp @s $2 300 $3 90 90"; sleep 60; $X shot results/v8/islands/$1-off-down.png; done
$X key F1; c "radar_farmesh on"; echo done >> $O/arrival.txt
