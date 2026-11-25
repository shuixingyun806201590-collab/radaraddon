#!/bin/bash
# bslset.sh <packtag> : five states at p1 + edge water at deep_ocean; S (mesh on, after arrival) + R0 x2 (mesh off) per state.
cd /root/fullbench; X="env DISPLAY=:77 tools/venv/bin/python tools/xdrive.py"; P=$1; O=results/bsl/$P; mkdir -p $O
c() { CHAT_WAIT=3 $X cmd "$1" >/dev/null 2>&1; sleep 3; }
arrive() { t0=$(date +%s); while [ $(( $(date +%s) - t0 )) -lt ${1:-600} ]; do c "radar_farmesh status"; c "radar_farmesh holes"; sleep 8
  s=$(grep "\[CHAT\].*FAR-MESH on" game/logs/latest.log | tail -1 | grep -oE "wanted [0-9]+: come [0-9]+, on screen \(live\) [0-9]+")
  ho=$(grep "\[CHAT\].*FAR-MESH holes" game/logs/latest.log | tail -1 | grep -oE "holes: [0-9]+" | grep -oE "[0-9]+")
  echo "$(date +%T) $2 $s holes ${ho:-?}" >> $O/arrival.txt; set -- $(echo "$s" | grep -oE "[0-9]+") 
  [ -n "$1" ] && [ "$1" = "$2" ] && [ "$1" = "$3" ] && [ "${ho:-1}" = 0 ] && return 0; sleep 15; done; echo "NOT ARRIVED" >> $O/arrival.txt; }
shot() { # tag
  c "stagemark veil $P-$1-S"; sleep 12; $X shot $O/$1-S.png
  c "radar_farmesh off"; sleep 15; c "stagemark veil $P-$1-R0a"; sleep 12; c "stagemark veil $P-$1-R0b"; sleep 12; $X shot $O/$1-R0.png
  c "radar_farmesh on"; }
c "weather clear"; c "time set 6000"; c "tp @s 3632.5 110 -363.5 -90 15"; sleep 30; c "radar_farmesh on"
for st in "noon 6000 clear" "dusk 12500 clear" "midnight 18000 clear" "rain 6000 rain" "thunder 6000 thunder"; do set -- $st
  c "time set $2"; c "weather $3"; sleep 20; arrive 600 $1; shot $1
done
c "weather clear"; c "tp @s 4848.5 100 -1356.5 90 17"; sleep 40
for st in "edge-noon 6000" "edge-dusk 12500"; do set -- $st; c "time set $2"; sleep 15; arrive 600 $1; shot $1; done
c "time set 6000"; echo done >> $O/arrival.txt
