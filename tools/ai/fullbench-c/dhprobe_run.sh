#!/bin/bash
# 台架 C ① dhprobe 一组（一个地点、一个状态）：resetstats → dhprobe 8 ×2 → dhprobe 512 ×2 → status；期间线程采样；前后 DH 库环统计。
# 用法：dhprobe_run.sh <输出目录> <x> <z>      （玩家已在该处；x/z 为玩家方块坐标，供数据库环统计）
set -u
OUT=$1; PX=$2; PZ=$3
F=/root/fullbench; G=$F/game; T=/home/user/radaraddon/tools/ai/fullbench-c
X="env DISPLAY=:77 CHAT_WAIT=${CHAT_WAIT:-8} $F/tools/venv/bin/python $F/tools/xdrive.py"
PY=$F/tools/anv/bin/python
DB=$G/saves/fbc/data/DistantHorizons.sqlite
mkdir -p $OUT
PID=$(pgrep -f "gameDir $G" | head -1)
log0=$(wc -l < $G/logs/latest.log)
rows() { $PY -I -c "import sqlite3,shutil,tempfile,os;d=tempfile.mkdtemp();[shutil.copy2('$DB'+s,d+'/d'+s) for s in ('','-wal','-shm') if os.path.exists('$DB'+s)];print(sqlite3.connect(d+'/d').execute('select count(*) from FullData').fetchone()[0])"; }
echo "start $(date -u +%FT%TZ) rows $(rows)" > $OUT/timeline.txt
$PY -I $T/dhdb_rings.py $DB $PX $PZ > $OUT/rings-before.csv
$PY -I $T/threadsample.py $PID 30 $OUT/threads-idle.csv > $OUT/threads-idle.txt
echo "idle-sampled $(date -u +%FT%TZ) rows $(rows)" >> $OUT/timeline.txt
$X cmd "radar_farmesh resetstats"; sleep 4
waitline() { # wait until the n-th dhprobe line after log0 shows up
  local n=$1; for i in $(seq 1 240); do c=$(tail -n +$log0 $G/logs/latest.log | grep -c "FM2-1a dhprobe at"); [ "$c" -ge "$n" ] && return 0; sleep 2; done; return 1; }
k=0
for s in 8 8 512 512; do
  SP=
  if [ $((k % 2)) = 1 ]; then  # sample only the repeat run: jstack safepoints would perturb the first (clean) timing
    $PY -I $T/threadsample.py $PID 60 $OUT/threads-probe$k-s$s.csv > $OUT/threads-probe$k-s$s.txt & SP=$!
  fi
  sleep 1; $X cmd "radar_farmesh dhprobe $s"; k=$((k+1))
  waitline $k || echo "probe $k timed out" >> $OUT/timeline.txt
  echo "probe$((k-1)) s$s done $(date -u +%FT%TZ) rows $(rows)" >> $OUT/timeline.txt
  [ -n "$SP" ] && wait $SP
done
ls0=$(wc -l < $G/logs/latest.log)
$X cmd "radar_farmesh status"; sleep 10
tail -n +$ls0 $G/logs/latest.log | grep -a "CHAT" > $OUT/status-chat.txt
tail -n +$log0 $G/logs/latest.log | grep -a "FM2-1a dhprobe at" > $OUT/dhprobe-lines.txt
$PY -I $T/dhdb_rings.py $DB $PX $PZ > $OUT/rings-after.csv
echo "end $(date -u +%FT%TZ) rows $(rows)" >> $OUT/timeline.txt
cat $OUT/timeline.txt; cat $OUT/dhprobe-lines.txt | cut -c1-600
