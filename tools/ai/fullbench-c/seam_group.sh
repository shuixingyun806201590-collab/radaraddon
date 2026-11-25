#!/bin/bash
# 台架 C ② 一个机位一个 jar：网格开下 5 个条件各一张 → /radar_farmesh off → 同 5 个条件各一张 → on。玩家已在机位、视角已定、区块已稳定。
# 用法：seam_group.sh <输出目录>
set -u
OUT=$1; F=/root/fullbench; G=$F/game
X="env DISPLAY=:77 CHAT_WAIT=${CHAT_WAIT:-8} $F/tools/venv/bin/python $F/tools/xdrive.py"
mkdir -p $OUT
cond() { case $1 in
  noon) $X cmd "weather clear"; sleep 2; $X cmd "time set 6000" ;;
  dusk) $X cmd "weather clear"; sleep 2; $X cmd "time set 12500" ;;
  midnight) $X cmd "weather clear"; sleep 2; $X cmd "time set 18000" ;;
  rain) $X cmd "time set 6000"; sleep 2; $X cmd "weather rain" ;;
  thunder) $X cmd "time set 6000"; sleep 2; $X cmd "weather thunder" ;;
esac; sleep ${SETTLE:-25}; }
for m in on off; do
  if [ $m = off ]; then $X cmd "radar_farmesh off"; sleep 30; fi
  for c in ${CONDS:-noon dusk midnight rain thunder}; do
    cond $c
    $X key F1; sleep 3
    if [ $c = rain ] || [ $c = thunder ]; then   # rain streaks move every frame: median of 3 frames
      for i in 1 2 3; do $X shot $OUT/$c-$m-f$i.png; sleep 3; done
      $F/tools/anv/bin/python -I -c "import numpy as np,sys;from PIL import Image;o=sys.argv[1];a=np.stack([np.asarray(Image.open(o+'-f%d.png'%i).convert('RGB')) for i in (1,2,3)]);Image.fromarray(np.median(a,0).astype(np.uint8)).save(o+'.png')" $OUT/$c-$m
    else
      $X shot $OUT/$c-$m.png
    fi
    $X key F1; sleep 1
    echo "$c-$m $(date -u +%FT%TZ)" >> $OUT/shots.txt
  done
done
$X cmd "radar_farmesh on"; sleep 5
$X cmd "weather clear"; sleep 2; $X cmd "time set 6000"; sleep 3
grep -a "\[CHAT\]" $G/logs/latest.log | tail -30 > $OUT/chat-tail.txt
