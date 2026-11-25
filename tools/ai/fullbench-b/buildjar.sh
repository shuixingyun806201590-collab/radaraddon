#!/bin/bash
# buildjar.sh <worktree> <tag> : reobfJar+sealCores with the bench key, retrying Maven 429s; copies the jar to jars/ew-<tag>-BENCHKEY-NOT-DEPLOYABLE.jar
W=$1; T=$2; L=/root/fullbench/build-$T.log
cd $W || exit 1
export LANG=C.UTF-8 LC_ALL=C.UTF-8 JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
for i in $(seq 20); do
  bash ./gradlew reobfJar --max-workers=1 -Dorg.gradle.jvmargs=-Xmx3g -PewSealKeyFile=/root/fullbench/benchkey.bin > $L 2>&1 && break
  grep -q 429 $L || { echo "$T: build failed"; grep -E "error:|What went wrong" -A3 $L | head -20; exit 2; }
  sleep 45
done
j=$(ls -t build/libs/early-warning-*.jar | head -1)
cp "$j" /root/fullbench/jars/ew-$T-BENCHKEY-NOT-DEPLOYABLE.jar
echo "$T $(git rev-parse HEAD) $(sha256sum /root/fullbench/jars/ew-$T-BENCHKEY-NOT-DEPLOYABLE.jar | cut -d' ' -f1)" | tee -a /root/fullbench/jars/SHAS.txt
