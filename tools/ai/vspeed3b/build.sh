#!/bin/bash
# VSPEED-3b bench mod: REAL VSPEED-2/3/3b world + mixin sources of the work tree (ChunkSendAhead etc.; no VS: VsPhysics stand-in),
# the VSPEED-3 driver, client measurements (Vs3bAheadClient) and the server side of the bench (Vs3bAhead: its own send-ahead
# hook stays off unless -Dvs3b.ahead=true; here it logs the real ChunkSendAhead and does the block-change check).
# Usage: build.sh [worktree with VSPEED-3 sources=/home/user/wt-vs3] ; output /root/bench/vs3b2.jar
set -e
export JAVA_TOOL_OPTIONS=
W=${1:-/home/user/wt-vs3}; D=$(cd "$(dirname "$0")" && pwd); R=$W/src/main/java/com/yourname/radaraddon
T=/root/bench/build3b2; M=/root/mcdev
rm -rf $T && mkdir -p $T/pkg/com/yourname/radaraddon/selftest $T/pkg/com/yourname/radaraddon/vs2 $T/pkg/com/yourname/radaraddon/mixin $T/jar/META-INF
cp $D/RadarAddonMod.java.txt $T/pkg/com/yourname/radaraddon/RadarAddonMod.java
cp $D/VsPhysics.java.txt $T/pkg/com/yourname/radaraddon/vs2/VsPhysics.java
cp $D/Vs3Bench.java.txt $T/pkg/com/yourname/radaraddon/selftest/Vs3Bench.java
cp $D/Vs3Count.java.txt $T/pkg/com/yourname/radaraddon/selftest/Vs3Count.java
cp $D/Vs3bAhead.java.txt $T/pkg/com/yourname/radaraddon/selftest/Vs3bAhead.java
cp $D/Vs3bAheadClient.java.txt $T/pkg/com/yourname/radaraddon/selftest/Vs3bAheadClient.java
cp $D/MixinVs3CountSends.java.txt $T/pkg/com/yourname/radaraddon/mixin/MixinVs3CountSends.java
cp $D/MixinVs3bRadiusClient.java.txt $T/pkg/com/yourname/radaraddon/mixin/MixinVs3bRadiusClient.java
cp $D/MixinVs3bRadiusServer.java.txt $T/pkg/com/yourname/radaraddon/mixin/MixinVs3bRadiusServer.java
REAL="$R/vs2/VsAheadConfig.java $R/world/RiderChunkGate.java $R/world/RiderTrack.java $R/world/ChunkDemand.java $R/world/ChunkDemandWorld.java $R/world/FastPlayerPlace.java $R/world/FastPlayerPlaced.java $R/world/ChunkSendSpread.java $R/world/ChunkSendQueue.java $R/world/ChunkSendOwed.java $R/world/ChunkSendAhead.java $R/world/ChunkAheadTable.java $R/world/ChunkAheadPlayer.java $R/world/ChunkAheadPending.java $R/mixin/MixinChunkHolderAheadDirty.java $R/mixin/MixinServerPlayerTrackAhead.java $R/mixin/MixinChunkMapSendSpread.java $R/mixin/MixinChunkMapFastPlayerMove.java $R/mixin/MixinPlayerTicketTrackerNoNewWhileFast.java $R/mixin/MixinDistanceManagerDemandScope.java $R/mixin/MixinDistanceManagerNullPlayerSet.java $R/mixin/MixinServerChunkCacheRiderNoWait.java $R/mixin/MixinEntityRiderNoSyncChunk.java $R/mixin/MixinServerLevelRiderScope.java $R/mixin/MixinServerPlayerRiderScope.java $R/mixin/MixinServerGamePacketRiderScope.java"
$M/compile.sh $T/out $(find $T/pkg -name "*.java") $REAL 2>&1 | grep -v "^Note:" || true
[ -f $T/out/com/yourname/radaraddon/world/ChunkSendSpread.class ] && [ -f $T/out/com/yourname/radaraddon/selftest/Vs3Bench.class ] || { echo "BUILD FAILED"; exit 1; }
cp -r $T/out/* $T/jar/ && cp $D/mods.toml.txt $T/jar/META-INF/mods.toml && cp $D/mixins.radaraddon.json.txt $T/jar/mixins.radaraddon.json
printf '{"pack":{"description":"vspeed3 bench","pack_format":15}}' > $T/jar/pack.mcmeta
printf 'Manifest-Version: 1.0\nMixinConfigs: mixins.radaraddon.json\n' > $T/manifest.txt
(cd $T/jar && jar cfm ../vs3-official.jar ../manifest.txt .)
FART=$(find $M/client/libraries /root/bench/client/libraries -name "ForgeAutoRenamingTool-*-all.jar" | head -1)
java -jar $FART --input $T/vs3-official.jar --output /root/bench/vs3b2.jar --names $M/official2srg.tsrg --lib $M/mc-forge-official.jar 2>&1 | tail -1
(cd $W && git rev-parse --short HEAD && git status --short src) > /root/bench/vs3b2.jar.src.txt
ls -la /root/bench/vs3b2.jar
