#!/bin/bash
# v8run.sh <tag> <on|off> : V8 shots at 808.5/-223.5, h578 and h200, times 12500/6000/18000, west/westd10/east/eastd10.
# Output: results/v8/<tag>/fm_sc_<shot>_<tag>.png (+ arrival.txt). Waits for wanted=come=live and holes 0 (mesh on), max 15 min.
cd /root/fullbench; X="env DISPLAY=:77 tools/venv/bin/python tools/xdrive.py"; T=$1; M=$2; O=results/v8/$T; mkdir -p $O
c() { CHAT_WAIT=3 $X cmd "$1" >/dev/null 2>&1; sleep 3; }
c "radar_farmesh $M"; c "weather clear"
for H in 578 200; do
  c "tp @s 808.5 $H -223.5 90 0"; c "time set 12500"
  if [ $M = on ]; then
    ok=0; t0=$(date +%s)
    while [ $(( $(date +%s) - t0 )) -lt 900 ]; do
      c "radar_farmesh status"; c "radar_farmesh holes"; sleep 6
      s=$(grep "\[CHAT\].*FAR-MESH on" game/logs/latest.log | tail -1 | grep -oE "wanted [0-9]+: come [0-9]+, on screen \(live\) [0-9]+")
      ho=$(grep "\[CHAT\].*FAR-MESH holes" game/logs/latest.log | tail -1 | grep -oE "holes: [0-9]+" | grep -oE "[0-9]+")
      set -- $(echo "$s" | grep -oE "[0-9]+")
      echo "$(date +%T) h$H $s holes ${ho:-?}" >> $O/arrival.txt
      if [ -n "$1" ] && [ "$1" = "$2" ] && [ "$1" = "$3" ] && [ "${ho:-1}" = 0 ]; then ok=1; break; fi
      sleep 20
    done
    echo "h$H arrived=$ok" >> $O/arrival.txt
  else sleep 60; fi
  for TM in 12500 6000 18000; do
    c "time set $TM"; sleep 4
    for F in "west 90 0" "westd10 90 10" "east -90 0" "eastd10 -90 10"; do
      set -- $F; c "tp @s 808.5 $H -223.5 $2 $3"; sleep 6
      $X shot $O/fm_sc_h${H}_t${TM}_$1_$T.png
    done
  done
done
c "time set 6000"; echo done >> $O/arrival.txt
