#!/bin/bash
# U (uc2, meshComposite=true), U' (cand, meshComposite=true), A (after, meshComposite=false); no shaders, NODH.
cd /root/fullbench
setc() { f=game/config/radaraddon-dhground.toml; if grep -qE '^\s*meshComposite\s*=' $f; then sed -i "s/^\(\s*meshComposite\s*=\s*\).*/\1$1/" $f; else sed -i "s/^\[client\]$/[client]\n\tmeshComposite = $1/" $f; fi; grep -E '^\s*meshComposite' $f; }
for v in "uc2 U true" "cand Uc true" "after A false"; do set -- $v
  setc $3; tools/restart.sh $1 >/dev/null; setc $3; tools/v8run.sh $2 on; echo "$2 done"
done
