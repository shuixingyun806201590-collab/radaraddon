#!/bin/bash
# DH-B2 rough-ground bench mod: the REAL dhground/ (+ client/) and network/SafeClientDispatch of a source tree, stand-ins for
# RadarAddonMod and VsPhysics (no VS), the screenshot driver. Usage: build.sh <src root containing src/main/java> <out jar>
set -e
export JAVA_TOOL_OPTIONS=
W=$1; OUTJAR=$2; D=$(cd "$(dirname "$0")" && pwd); R=$W/src/main/java/com/yourname/radaraddon
T=/root/bench/dhbuild-$(basename $OUTJAR .jar); M=/root/mcdev
rm -rf $T && mkdir -p $T/pkg/com/yourname/radaraddon/selftest $T/pkg/com/yourname/radaraddon/vs2 $T/jar/META-INF
cp $D/RadarAddonMod.java.txt $T/pkg/com/yourname/radaraddon/RadarAddonMod.java
cp $D/VsPhysics.java.txt $T/pkg/com/yourname/radaraddon/vs2/VsPhysics.java
cp $D/DhP2Test.java.txt $T/pkg/com/yourname/radaraddon/selftest/DhP2Test.java
[ -n "$DIAG" ] && cp $D/DhP2Diag.java.txt $T/pkg/com/yourname/radaraddon/selftest/DhP2Diag.java
$M/compile.sh $T/out $(find $T/pkg -name "*.java") $(find $R/dhground -name "*.java") $R/network/SafeClientDispatch.java 2>&1 | grep -v "^Note:\|Picked up" || true
[ -f $T/out/com/yourname/radaraddon/dhground/client/DhGroundClient.class ] && [ -f $T/out/com/yourname/radaraddon/selftest/DhP2Test.class ] || { echo "BUILD FAILED"; exit 1; }
cp -r $T/out/* $T/jar/
printf 'modLoader="javafml"\nloaderVersion="[47,)"\nlicense="self-test"\n[[mods]]\nmodId="radaraddon"\nversion="0.0.0-dhp2-bench"\ndisplayName="DH-B2 rough ground bench"\ndescription="real dhground sources, stand-in main class"\n' > $T/jar/META-INF/mods.toml
printf '{"pack":{"description":"dhp2 bench","pack_format":15}}' > $T/jar/pack.mcmeta
(cd $T/jar && jar cf ../official.jar .)
java -jar $M/client/libraries/net/minecraftforge/ForgeAutoRenamingTool/0.1.22/ForgeAutoRenamingTool-0.1.22-all.jar --input $T/official.jar --output $OUTJAR --names $M/official2srg.tsrg --lib $M/mc-forge-official.jar 2>&1 | tail -1
ls -la $OUTJAR
