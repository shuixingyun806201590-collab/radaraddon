#!/bin/bash
# bslan.sh <pack tag> <state> : wait for the state's dumps, run seam_v2
cd /root/fullbench/game/stagemark; P=$1; S=$2
until ls -d $P-$S-R0b-* >/dev/null 2>&1 && [ -f $(ls -d $P-$S-R0b-* | tail -1)/l-last-main-rgba8.bin ]; do sleep 5; done; sleep 3
python3 /home/user/radaraddon/tools/ai/fullbench-d/seam_v2.py $(ls -d $P-$S-S-*|tail -1) $(ls -d $P-$S-R0a-*|tail -1) $(ls -d $P-$S-R0b-*|tail -1) --out /root/fullbench/results/bsl/$P/an-$S > /root/fullbench/results/bsl/$P/an-$S.json
python3 -c "import json;d=json.load(open('/root/fullbench/results/bsl/$P/an-$S.json'));print('$S','M',d['M_px'],'| all',d['all'],'| L',d['left'].get('pass'),'M',d['mid'].get('pass'),'R',d['right'].get('pass'),'| v7',d['v7']['verdict'],d['v7']['V_share_T'],d['v7']['eps'],'MT',d['v7']['MT_px'])"
