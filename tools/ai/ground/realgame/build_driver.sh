#!/bin/bash
# GV-RG: builds the test driver mod gvreal.jar (driver/*.java.txt): javac against the official-names Forge classpath (+ the VS API for
# GvRealShips) -> jar -> ForgeAutoRenamingTool to SRG names -> $RG/client/game/mods/gvreal.jar.   Usage: RG=/home/user/rg bash build_driver.sh
set -e
HERE=$(cd "$(dirname "$0")" && pwd); RG=${RG:-/home/user/rg}
export JAVA_TOOL_OPTIONS=
T=$RG/driver; rm -rf "$T" && mkdir -p "$T/src/gvreal" "$T/out" "$T/jar/META-INF"
for f in "$HERE"/driver/*.java.txt; do b=$(basename "$f" .txt); cp "$f" "$T/src/gvreal/$b"; done
VSAPI=$(ls "$RG"/vsx/META-INF/jars/api-*.jar | head -1); PRIM=$(ls "$RG"/vsx/META-INF/jars/joml-primitives-*.jar | head -1)
VS=$(ls "$RG"/modcache/valkyrienskies-*.jar | head -1); KFF=$(ls "$RG"/modcache/kotlinforforge-*-all.jar | head -1)
CP="$(tr '\n' ':' < "$RG/fg/cp.txt"):$VSAPI:$PRIM:$VS:$KFF"
javac -nowarn -encoding UTF-8 --release 17 -proc:none -cp "$CP" -d "$T/out" "$T"/src/gvreal/*.java
cp -r "$T"/out/* "$T/jar/"
cp "$HERE/driver/mods.toml.txt" "$T/jar/META-INF/mods.toml"
printf '{"pack":{"description":"gvreal","pack_format":15}}' > "$T/jar/pack.mcmeta"
(cd "$T/jar" && jar cf ../gvreal-official.jar .)
MC=$(grep -m1 "forge-1.20.1-47.2.0_mapped_official" "$RG/fg/cp.txt")
FART=$(ls "$RG"/client/libraries/net/minecraftforge/ForgeAutoRenamingTool/*/ForgeAutoRenamingTool-*-all.jar | head -1)
java -jar "$FART" --input "$T/gvreal-official.jar" --output "$T/gvreal.jar" --names "$RG/official2srg.tsrg" --lib "$MC" --lib "$VS" > "$T/rename.log" 2>&1 || { tail "$T/rename.log"; exit 1; }
mkdir -p "$RG/client/game/mods" && cp "$T/gvreal.jar" "$RG/client/game/mods/gvreal.jar"
ls -la "$RG/client/game/mods/gvreal.jar"
