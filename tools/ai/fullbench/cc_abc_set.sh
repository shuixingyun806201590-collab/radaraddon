#!/bin/bash
# order A -> B1 -> B2 -> B2 -> B1 -> A on fb3; each run pushed right away
F=/root/fullbench; cd $F
while pgrep -f cc_mkfb3.sh >/dev/null; do sleep 15; done
[ -d $F/worlds/fb3 ] || { echo "no fb3"; exit 1; }
A=$F/pack/jar/early-warning-0.1.6.8.jar; B1=$F/jars/radaraddon-B1-186d035d7-BENCHKEY-NOT-DEPLOYABLE.jar; B2=$F/jars/radaraddon-0.1.6.8a-af6ca08b7-BENCHKEY-NOT-DEPLOYABLE.jar
i=0
for spec in "1-A:$A" "2-B1:$B1" "3-B2:$B2" "4-B2:$B2" "5-B1:$B1" "6-A:$A"; do
  n=${spec%%:*}; j=${spec#*:}
  bash tools/cc_abc.sh $n $j > $F/results-abc-$n.txt 2>&1; echo "$n end $(date +%T): $(grep -E 'no crash|game exited|VOID' $F/results-abc-$n.txt | tail -1)"
  P=$F/pushwt/docs/ai/tasks/img/farmesh/fm20/cc/abc/$n; mkdir -p $P
  (cd $F/results/cc/abc/$n && cp summary.txt samples.txt events.txt probe.txt jar.txt javas-before.txt $P/ 2>/dev/null; cp bench.log crash-*.txt $P/ 2>/dev/null; ls | grep -E "^crash-20" | xargs -r -I{} cp {} $P/)
  cp $F/tools/cc_abc.sh $F/tools/cc_abc_sum.py $F/tools/cc_abc_set.sh $F/tools/cc_mkfb3.sh $F/pushwt/tools/ai/fullbench/ ; mkdir -p $F/pushwt/tools/ai/fullbench/cc; cp -r $F/cc/bench_dp3 $F/pushwt/tools/ai/fullbench/cc/
  (cd $F/pushwt && git add -A docs/ai/tasks/img/farmesh/fm20/cc/abc tools/ai/fullbench && git -c user.name="Claude" -c user.email="noreply@anthropic.com" commit -q -m "整机台架门控三方对比 run $n（llvmpipe，canary 偏差）

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>
Claude-Session: https://claude.ai/code/session_01AcTM7PXtsogitpcZEVbi7R" && git fetch -q origin test/fm2-0-baseline && git rebase -q origin/test/fm2-0-baseline && git push -q origin HEAD:test/fm2-0-baseline && echo "$n pushed $(git log -1 --format=%h)")
done
