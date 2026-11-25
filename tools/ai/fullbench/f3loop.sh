#!/bin/bash
# every $1 s for $2 rounds: a plain shot and an F3 shot into $3
X="env DISPLAY=:77 /root/fullbench/tools/venv/bin/python /root/fullbench/tools/xdrive.py"
for i in $(seq 1 $2); do
  T=$(( $(date +%s) + $1 )); until [ $(date +%s) -ge $T ]; do sleep 5; done
  s=$(date +%H%M%S); $X shot $3/$s.png; $X key F3; sleep 4; $X shot $3/$s-f3.png; $X key F3; echo $s
done
