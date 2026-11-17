#!/bin/bash
# GV-RG one-time setup (docs/ai/tasks/2026-11-17-gvrg-real-game-tanks.md, TK-017): a Forge 1.20.1-47.2.0 client + server in $RG with the
# public mods, an official-names compile classpath, the official->SRG map and a flat test world. Idempotent: re-run skips what is there.
# Usage: RG=/home/user/rg bash tools/ai/ground/realgame/setup.sh        (about 10 min the first time; ~1.5 GB)
# Optional: RG_LIBS=<checkout of the user's private libs repo> also puts its pack-mods/*.jar (TAOV chain) into the client's mods.
set -e
HERE=$(cd "$(dirname "$0")" && pwd); REPO=$(cd "$HERE/../../../.." && pwd)
RG=${RG:-/home/user/rg}; mkdir -p "$RG" && cd "$RG"
export JAVA_TOOL_OPTIONS_SAVED="$JAVA_TOOL_OPTIONS"   # the proxy settings: the installer and gradle need them
FORGE=1.20.1-47.2.0
[ -f forge-installer.jar ] || curl -sSfL -o forge-installer.jar https://maven.minecraftforge.net/net/minecraftforge/forge/$FORGE/forge-$FORGE-installer.jar
mkdir -p server client
[ -f server/run.sh ] || java -jar forge-installer.jar --installServer server > install-server.log 2>&1
[ -f client/launcher_profiles.json ] || echo '{"profiles":{}}' > client/launcher_profiles.json
[ -d client/versions/1.20.1-forge-47.2.0 ] || java -jar forge-installer.jar --installClient client > install-client.log 2>&1
mkdir -p client/versions/1.20.1
if [ ! -f client/versions/1.20.1/1.20.1.json ]; then
  url=$(curl -sS https://piston-meta.mojang.com/mc/game/version_manifest_v2.json | python3 -c "import sys,json; print([v['url'] for v in json.load(sys.stdin)['versions'] if v['id']=='1.20.1'][0])")
  curl -sSf -o client/versions/1.20.1/1.20.1.json "$url"
fi
[ -f client/versions/1.20.1/1.20.1.jar ] || curl -sSf -o client/versions/1.20.1/1.20.1.jar "$(python3 -c "import json; print(json.load(open('client/versions/1.20.1/1.20.1.json'))['downloads']['client']['url'])")"
cp "$HERE/fetch.py" "$HERE/launch.py" client/
(cd client && python3 fetch.py)

# official->SRG member map (classes keep their names in 1.20.1)
L=client/libraries
[ -f official2srg.tsrg ] || python3 "$HERE/mkmap.py" $L/net/minecraft/client/1.20.1-20230612.114412/client-1.20.1-20230612.114412-mappings.txt \
  $L/de/oceanlabs/mcp/mcp_config/1.20.1-20230612.114412/mcp_config-1.20.1-20230612.114412-mappings-merged.txt official2srg.tsrg

# official-names compile classpath (Forge's access transformers applied): a tiny ForgeGradle project, the repo's gradle wrapper
if [ ! -s fg/cp.txt ]; then
  mkdir -p fg
  cat > fg/build.gradle <<'EOF'
plugins { id 'java'; id 'net.minecraftforge.gradle' version '[6.0,6.2)' }
minecraft { mappings channel: 'official', version: '1.20.1' }
repositories { maven { url = 'https://maven.minecraftforge.net/' }; mavenCentral() }
dependencies { minecraft 'net.minecraftforge:forge:1.20.1-47.2.0' }
tasks.register('printCp') { doLast { new File(projectDir, 'cp.txt').text = sourceSets.main.compileClasspath.files.join('\n') } }
EOF
  echo "pluginManagement { repositories { maven { url = 'https://maven.minecraftforge.net/' }; gradlePluginPortal() } }" > fg/settings.gradle
  echo "org.gradle.java.installations.paths=/usr/lib/jvm/java-17-openjdk-amd64" > fg/gradle.properties
  (cd fg && JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 bash "$REPO/gradlew" -p . printCp > gradle.log 2>&1) || { tail -20 fg/gradle.log; exit 1; }
fi

# public mods (Modrinth), same versions as the pack's compile base (AGENTS_DEV_ENV.md)
mkdir -p modcache && python3 - <<'EOF'
import json, os, urllib.request
want = [('valkyrien-skies', '2.3.0-beta.10'), ('kotlin-for-forge', '4.11.0'), ('create', '0.5.1.j'), ('create-big-cannons', '5.8.2'), ('geckolib', '4.7.4')]
for slug, ver in want:
    vs = json.load(urllib.request.urlopen(f"https://api.modrinth.com/v2/project/{slug}/version?game_versions=%5B%221.20.1%22%5D&loaders=%5B%22forge%22%5D"))
    v = next((v for v in vs if v['version_number'].endswith(ver)), None)
    if v is None: raise SystemExit(f"{slug} {ver} not on Modrinth: {[v['version_number'] for v in vs][:10]}")
    f = next((f for f in v['files'] if f['primary']), v['files'][0])
    p = os.path.join('modcache', f['filename'])
    if not os.path.exists(p): urllib.request.urlretrieve(f['url'], p)
    print('mod', f['filename'])
EOF
# the VS core API jar (nested in VS) for compiling the driver
mkdir -p vsx && (cd vsx && unzip -qo ../modcache/valkyrienskies-120-2.3.0-beta.10.jar 'META-INF/jars/*')

mkdir -p client/game/mods
cp modcache/*.jar client/game/mods/
if [ -n "$RG_LIBS" ] && [ -d "$RG_LIBS/pack-mods" ]; then
  # the user's pack jars win over the public ones of the same mod (TAOV chain, edited CBC)
  rm -f client/game/mods/createbigcannons-*.jar
  cp "$RG_LIBS"/pack-mods/*.jar client/game/mods/
fi

# a flat test world (generated once by the vanilla-Forge server, no mods)
if [ ! -d worlds/flat/region ] && [ ! -d worlds/flat/level.dat ]; then
  mkdir -p worlds && rm -rf server/world
  printf 'eula=true\n' > server/eula.txt
  cp "$HERE/server.properties" server/server.properties
  (cd server && echo stop | timeout 300 bash run.sh nogui > gen.log 2>&1) || true
  [ -f server/world/level.dat ] && cp -r server/world worlds/flat && rm -f worlds/flat/session.lock
fi
ls -la client/game/mods worlds
echo "setup done: $RG"
