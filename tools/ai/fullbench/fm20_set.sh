#!/bin/bash
# A, B, C on one jar, in order (stationary watch 3 from fb2)
export JAR=/root/fullbench/jars/radaraddon-fm20-25df9cabd-BENCHKEY-NOT-DEPLOYABLE.jar
cd /root/fullbench
bash tools/fm20_case.sh A false on > results-A.txt 2>&1; echo "A end $(date +%T)"
bash tools/fm20_case.sh B true on > results-B.txt 2>&1; echo "B end $(date +%T)"
bash tools/fm20_case.sh C true off > results-C.txt 2>&1; echo "C end $(date +%T)"
