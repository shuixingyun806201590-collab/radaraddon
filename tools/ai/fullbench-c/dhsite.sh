#!/bin/bash
# 台架 C ① 一个地点的两态：传送 → 区块加载 + 3 分钟 → "刚生成"组 → 原地等到 DH 库 10 分钟增长 <1% 或到达后 60 分钟 → "生成完"组。
# 用法：dhsite.sh <名字> <x> <y> <z>
set -u
NAME=$1; PX=$2; PY=$3; PZ=$4
F=/root/fullbench; G=$F/game; T=/home/user/radaraddon/tools/ai/fullbench-c; R=$F/results/c1
X="env DISPLAY=:77 CHAT_WAIT=${CHAT_WAIT:-10} $F/tools/venv/bin/python $F/tools/xdrive.py"
PYA=$F/tools/anv/bin/python; DB=$G/saves/fbc/data/DistantHorizons.sqlite
mkdir -p $R/$NAME-fresh $R/$NAME-settled
rows() { $PYA -I -c "import sqlite3,shutil,tempfile,os;d=tempfile.mkdtemp();[shutil.copy2('$DB'+s,d+'/d'+s) for s in ('','-wal','-shm') if os.path.exists('$DB'+s)];print(sqlite3.connect(d+'/d').execute('select count(*) from FullData').fetchone()[0])"; }
f3() { $X key F3; sleep 4; $X shot $1; $X key F3; }
$X cmd "tp @s $PX $PY $PZ 180 30"
T0=$(date +%s); echo "arrive $(date -u +%FT%TZ) rows $(rows)" > $R/$NAME-arrive.txt
sleep 300; f3 $R/$NAME-fresh/f3-t5min.png; sleep 180
echo "fresh-start $(date -u +%FT%TZ) +$(( $(date +%s) - T0 ))s rows $(rows)" >> $R/$NAME-arrive.txt
f3 $R/$NAME-fresh/f3-before.png
$T/dhprobe_run.sh $R/$NAME-fresh $(printf %.0f $PX) $(printf %.0f $PZ) > $R/$NAME-fresh/run.out 2>&1
f3 $R/$NAME-fresh/f3-after.png
# settle: every 10 min compare rows; stop when growth < 1% over 10 min or 60 min since arrival
prev=$(rows)
while true; do
  sleep 600
  now=$(rows); el=$(( $(date +%s) - T0 ))
  echo "settle +${el}s rows $now (prev $prev)" >> $R/$NAME-arrive.txt
  if [ $el -ge 3600 ]; then echo "settled-by 60min" >> $R/$NAME-arrive.txt; break; fi
  if [ $now -lt $(( prev + prev / 100 )) ]; then echo "settled-by growth<1%/10min" >> $R/$NAME-arrive.txt; break; fi
  prev=$now
done
f3 $R/$NAME-settled/f3-before.png
$T/dhprobe_run.sh $R/$NAME-settled $(printf %.0f $PX) $(printf %.0f $PZ) > $R/$NAME-settled/run.out 2>&1
f3 $R/$NAME-settled/f3-after.png
echo "done $(date -u +%FT%TZ) +$(( $(date +%s) - T0 ))s rows $(rows)" >> $R/$NAME-arrive.txt
