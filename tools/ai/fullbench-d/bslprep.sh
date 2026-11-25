#!/bin/bash
# bslprep.sh <zipname> : DH back, shaders on with that pack, after + meshComposite=true, options back from V8 values; restart cand
cd /root/fullbench; ./launch.sh stop >/dev/null 2>&1; sleep 3
[ -f parked/DistantHorizons-2.4.5-b-1.20.1-fabric-forge.jar ] && mv parked/DistantHorizons-2.4.5-b-1.20.1-fabric-forge.jar game/mods/
cp dl/$1 game/shaderpacks/; sed -i "s/^shaderPack=.*/shaderPack=$1/; s/^enableShaders=.*/enableShaders=true/" game/config/oculus.properties
f=game/config/radaraddon-dhground.toml
sed -i 's/^\(\s*meshWithShaders\s*=\s*\).*/\1"after"/; s/^\(\s*meshShaderClouds\s*=\s*\).*/\1"blend"/; s/^\(\s*meshShaderDiag\s*=\s*\).*/\1false/' $f
grep -qE '^\s*meshComposite\s*=' $f && sed -i 's/^\(\s*meshComposite\s*=\s*\).*/\1true/' $f || sed -i 's/^\[client\]$/[client]\n\tmeshComposite = true/' $f
sed -i 's/^bobView:.*/bobView:true/; s/^fovEffectScale:.*/fovEffectScale:1.0/; s/^renderClouds:.*/renderClouds:"true"/' game/options.txt
grep -E "meshWithShaders|meshComposite|meshShaderClouds" $f | grep "="; grep -E "shaderPack|enableShaders" game/config/oculus.properties; ls game/mods | grep -c Distant
tools/restart.sh ${2:-cand}
