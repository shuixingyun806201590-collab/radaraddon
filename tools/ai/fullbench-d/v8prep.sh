#!/bin/bash
# v8prep.sh <jar tag> <meshComposite> : NODH, no shaders, V8 options; restart
cd /root/fullbench; ./launch.sh stop >/dev/null 2>&1; sleep 3
mkdir -p parked; [ -f game/mods/DistantHorizons-2.4.5-b-1.20.1-fabric-forge.jar ] && mv game/mods/DistantHorizons-2.4.5-b-1.20.1-fabric-forge.jar parked/
sed -i 's/^enableShaders=.*/enableShaders=false/' game/config/oculus.properties
sed -i 's/^bobView:.*/bobView:false/; s/^fovEffectScale:.*/fovEffectScale:0.0/; s/^renderClouds:.*/renderClouds:"false"/; s/^fov:.*/fov:0.0/' game/options.txt
f=game/config/radaraddon-dhground.toml
grep -qE '^\s*meshComposite\s*=' $f && sed -i "s/^\(\s*meshComposite\s*=\s*\).*/\1$2/" $f || sed -i "s/^\[client\]$/[client]\n\tmeshComposite = $2/" $f
grep -E '^\s*meshComposite' $f; ls game/mods | grep -c Distant; tools/restart.sh $1
