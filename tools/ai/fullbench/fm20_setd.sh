#!/bin/bash
export JAR=/root/fullbench/jars/radaraddon-fm20-25df9cabd-BENCHKEY-NOT-DEPLOYABLE.jar
cd /root/fullbench
bash tools/fm20_case_d.sh D1-bsl-dh false on on > results-D1.txt 2>&1; echo "D1 end $(date +%T)"
MWS=after bash tools/fm20_case_d.sh D2-bsl-dh-mesh true on on > results-D2.txt 2>&1; echo "D2 end $(date +%T)"
