#!/bin/bash
# FAR-MESH bench mod: REAL dhground/ (+ client/) and network/SafeClientDispatch of a source tree, its far_mesh shader files,
# stand-ins for RadarAddonMod and VsPhysics (no VS), the driver FmTest. Usage: build.sh <src root> <out jar>
set -e
export JAVA_TOOL_OPTIONS=
W=$1; OUTJAR=$2; D=$(cd "$(dirname "$0")" && pwd); R=$W/src/main/java/com/yourname/radaraddon
T=${FMBUILD:-/root/bench/fmbuild}; M=/root/mcdev
rm -rf $T && mkdir -p $T/pkg/com/yourname/radaraddon/selftest $T/pkg/com/yourname/radaraddon/vs2 $T/jar/META-INF $T/jar/assets/radaraddon/shaders/core
cp $D/RadarAddonMod.java.txt $T/pkg/com/yourname/radaraddon/RadarAddonMod.java
cp $D/VsPhysics.java.txt $T/pkg/com/yourname/radaraddon/vs2/VsPhysics.java
cp $D/FmTest.java.txt $T/pkg/com/yourname/radaraddon/selftest/FmTest.java
$M/compile.sh $T/out $(find $T/pkg -name "*.java") $(find $R/dhground -name "*.java") $R/network/SafeClientDispatch.java 2>&1 | grep -v "^Note:\|Picked up" || true
[ -f $T/out/com/yourname/radaraddon/dhground/client/DhGroundClient.class ] && [ -f $T/out/com/yourname/radaraddon/selftest/FmTest.class ] || { echo "BUILD FAILED"; exit 1; }
cp -r $T/out/* $T/jar/
# a tree from before FAR-MESH (boxes only, e.g. integrate-20261014) has no mesh shaders
# every far_* core shader (far_mesh; far_cloud from the clouds branch on: 11-25 the jar without it crashed at load)
ls $W/src/main/resources/assets/radaraddon/shaders/core/far_* >/dev/null 2>&1 && cp $W/src/main/resources/assets/radaraddon/shaders/core/far_* $T/jar/assets/radaraddon/shaders/core/ || echo "no far_* shaders (boxes-only tree)"
# and the far_* includes (far_cover.glsl, the composite's depth prime, unified-composite 11-25)
mkdir -p $T/jar/assets/radaraddon/shaders/include; cp $W/src/main/resources/assets/radaraddon/shaders/include/far_* $T/jar/assets/radaraddon/shaders/include/ 2>/dev/null || true
printf 'modLoader="javafml"\nloaderVersion="[47,)"\nlicense="self-test"\n[[mods]]\nmodId="radaraddon"\nversion="0.0.0-farmesh-bench"\ndisplayName="FAR-MESH bench"\ndescription="real dhground sources, stand-in main class"\n' > $T/jar/META-INF/mods.toml
printf '{"pack":{"description":"farmesh bench","pack_format":15}}' > $T/jar/pack.mcmeta
(cd $T/jar && jar cf ../official.jar .)
java -jar $M/client/libraries/net/minecraftforge/ForgeAutoRenamingTool/0.1.22/ForgeAutoRenamingTool-0.1.22-all.jar --input $T/official.jar --output $OUTJAR --names $M/official2srg.tsrg --lib $M/mc-forge-official.jar 2>&1 | tail -1
ls -la $OUTJAR
