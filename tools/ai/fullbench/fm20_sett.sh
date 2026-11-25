#!/bin/bash
export JAR=/root/fullbench/jars/radaraddon-fm20-25df9cabd-BENCHKEY-NOT-DEPLOYABLE.jar
cd /root/fullbench
bash tools/fm20_case_t.sh A-turn false on > results-At.txt 2>&1; echo "At end $(date +%T)"
bash tools/fm20_case_t.sh B-turn true on > results-Bt.txt 2>&1; echo "Bt end $(date +%T)"
