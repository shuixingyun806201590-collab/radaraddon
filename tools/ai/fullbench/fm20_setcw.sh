#!/bin/bash
export JAR=/root/fullbench/jars/radaraddon-fm20-25df9cabd-BENCHKEY-NOT-DEPLOYABLE.jar
cd /root/fullbench

SETTLE=20 bash tools/fm20_case.sh B-cold true on > results-Bcold.txt 2>&1; echo "Bcold end $(date +%T)"
MWS=after bash tools/fm20_case_dw.sh D2-warm true on on > results-D2w.txt 2>&1; echo "D2w end $(date +%T)"
