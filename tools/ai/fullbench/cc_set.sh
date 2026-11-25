#!/bin/bash
# CC repro A/B (+ control with riders off on 0.1.6.8). Waits for any FM2-0 run to end first.
cd /root/fullbench
while pgrep -f "fm20_" >/dev/null; do sleep 20; done
bash tools/cc_case.sh A-0168-orig /root/fullbench/pack/jar/early-warning-0.1.6.8.jar 20 > results-ccA.txt 2>&1; echo "A end $(date +%T)"
bash tools/cc_case.sh B-0168a /root/fullbench/jars/radaraddon-0.1.6.8a-af6ca08b7-BENCHKEY-NOT-DEPLOYABLE.jar 12 > results-ccB.txt 2>&1; echo "B end $(date +%T)"
C=/root/fullbench/game/config/radaraddon-vsahead.toml
sed -i -E 's/^(\s*)ridersDoNotWait = true/\1ridersDoNotWait = false/' $C
bash tools/cc_case.sh C-0168-orig-riders-off /root/fullbench/pack/jar/early-warning-0.1.6.8.jar 12 > results-ccC.txt 2>&1; echo "C end $(date +%T)"
sed -i -E 's/^(\s*)ridersDoNotWait = false/\1ridersDoNotWait = true/' $C
grep -n ridersDoNotWait $C
