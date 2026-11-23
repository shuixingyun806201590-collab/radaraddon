#!/bin/bash
# VSPEED-3 bench: makes the template world with the vanilla 1.20.1 server: spawn at 0,0; a 41x41-chunk "base" (chunks x 80..120,
# z -20..20, centre chunk (100,0), 1600 blocks east of spawn) force-loaded, generated and saved (the forced chunks stay forced in the save).
# Usage: gen_world.sh <srvdir with server.jar, eula.txt, server.properties>
cd "$1" || exit 1
rm -rf world logs; rm -f in.fifo; mkfifo in.fifo
export JAVA_TOOL_OPTIONS=
( java -Xmx3G -jar server.jar nogui < in.fifo > gen.out 2>&1 ) &
exec 3> in.fifo
until grep -q "Done (" gen.out; do sleep 2; done
echo "setworldspawn 0 80 0" >&3
for z in -20 -14 -8 -2 4 10 16; do
  z2=$((z + 5)); [ $z2 -gt 20 ] && z2=20
  echo "forceload add $((80*16)) $((z*16)) $((120*16+15)) $((z2*16+15))" >&3
done
sleep 5; echo "forceload query" >&3
# wait until the server stops being busy (CPU of the java process low for 3 checks in a row)
PID=$(pgrep -f "server.jar nogui" | head -1); calm=0; t=0
while [ $calm -lt 3 ] && [ $t -lt 900 ]; do
  c=$(ps -o %cpu= -p $PID | cut -d. -f1); sleep 10; t=$((t+10))
  c2=$(top -b -n 2 -d 3 -p $PID | awk -v p=$PID '$1==p{v=$9} END{print int(v)}')
  if [ "$c2" -lt 40 ]; then calm=$((calm+1)); else calm=0; fi
  echo "t=$t cpu=$c2"
done
echo "save-all flush" >&3; sleep 10; echo "stop" >&3; exec 3>&-
wait
tail -5 gen.out; du -sh world; ls world/region | wc -l
