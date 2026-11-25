#!/bin/bash
# 台架 C ③ 高空一组：海拔 2000/5000/10000 × 视线中心落地 2/4/8 km（俯角 atan(h/d)），另每海拔一张俯 15° 地平线镜头；最后 status。
# 用法：altshots.sh <输出目录> [x z yaw]     默认 4848.5 -1356.5 180（朝北）
set -u
OUT=$1; PX=${2:-4848.5}; PZ=${3:--1356.5}; YAW=${4:-180}
F=/root/fullbench; G=$F/game
X="env DISPLAY=:77 CHAT_WAIT=${CHAT_WAIT:-8} $F/tools/venv/bin/python $F/tools/xdrive.py"
mkdir -p $OUT
$X cmd "weather clear"; sleep 2; $X cmd "time set 6000"; sleep 3
for h in ${ALTS:-2000 5000 10000}; do
  for d in ${DISTS:-2000 4000 8000 horizon}; do
    if [ $d = horizon ]; then p=15; else p=$(python3 -c "import math;print(round(math.degrees(math.atan($h/$d)),2))"); fi
    $X cmd "tp @s $PX $h $PZ $YAW $p"; sleep ${SETTLE:-45}
    $X key F1; sleep 3; $X shot $OUT/h$h-$d.png; $X key F1; sleep 1
    echo "h$h-$d pitch $p $(date -u +%FT%TZ)" >> $OUT/shots.txt
  done
done
if [ "${STATUS:-1}" = 1 ]; then
  ls0=$(wc -l < $G/logs/latest.log); $X cmd "radar_farmesh status"; sleep 12
  tail -n +$ls0 $G/logs/latest.log | grep -a "CHAT" > $OUT/status-chat.txt
fi
