"""SP-1 (user 10-26): TAOV's natural AI and the campaign's AI run side by side - "你不删我的怪我也不删你的怪".

TAOV 0.7.21 (decompile on 36b8bfea) facts the contracts rest on:
- AIPool.onServerStarted -> executeLater(reset, 20): every hull is discarded at boot (the 10-25 "pooled hull 419 via AIPool.reset <
  DeferralExecutable" line). Blocking that one in 10-19 (b0ee944a) left already-pooled hulls holding live slots (441ff95a), so it passes.
- TaovBattleUtils.removeShipsInBattle (battle end), AIServerCommands (/cai), AIPool.resetEnemy / resetAlive, InstrumentOfSurrenderItem,
  ShipReturnTipItem discard every isInBattle AI in reach - campaign hulls set isInBattle - single-pass loops, safe to refuse.
- ShipGenerator.onServerTick: listFreeAI().size() >= maxAICount (12) and getAIShipsAroundCount (1600 Manhattan) count campaign hulls.
- AiFarKeep matched every TAOV aircraft by name/type and made it immortal (wild AI piled up to the cap).
- DsRtbRefresh retired pooled hulls TAOV reuses (10-25 log 313/314).
Source contracts; --old checks b497aa04 and must fail.
Run: python tools/ai/test_taov_campaign_separation.py [--old]
"""
from pathlib import Path
import re
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[2]
SRC = "src/main/java/com/yourname/radaraddon/"
OLD = "--old" in sys.argv
PASS = FAIL = 0


def rd(rel):
    if OLD:
        return subprocess.run(["git", "show", "b497aa04:" + SRC + rel], cwd=ROOT, capture_output=True, text=True).stdout
    return (ROOT / SRC / rel).read_text(encoding="utf-8")


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


bodies = rd("campaign/CampaignBodies.java")
m = re.search(r'TAOV_SWEEPS=List\.of\(([^)]*)\)', bodies)
sweeps = re.findall(r'"([^"]+)"', m.group(1)) if m else []
check(set(sweeps) >= {"TaovBattleUtils.", "AIServerCommands.", "AIPool.resetEnemy", "AIPool.resetAlive",
                      "InstrumentOfSurrenderItem.", "ShipReturnTipItem."}, "TAOV sweeps that must leave live campaign hulls alone")
boot = ("AIPool.handler$flg000$radar$blockArenaDiscard:682 < AIPool.reset:103 < DeferralExecutable.run:32 < "
        "Executor.redirect$flp000$radar$safeRun:529 < Executor.tick:22 < ControlCraftEvents.onServerTick:75")
check(sweeps and not any(s in boot for s in sweeps), "the server-start pool reset (10-25 log stack) is not a sweep: it still passes")
battle = "TaovBattleUtils.removeShipsInBattle:247 < TaovBattleUtils.removeBattle:131 < TaovBattleUtils.tick:220"
check(any(s in battle for s in sweeps), "TAOV's battle-end sweep is refused for a live campaign hull")
check("if(u.live()&&TAOV_SWEEPS.stream().anyMatch(caller::contains))" in bodies and "return true;}" in bodies,
      "blocksPoolDiscard keeps a live, healthy campaign hull from a sweep")
check("if(!u.alive()||d.clock-u.lastHit<=QUIET_TICKS){release(l,id);return false;}" in bodies and "POOLED.add(id);\n        release(l,id);" in bodies,
      "a hull handed back to TAOV (shot down or pooled) is released: no program, tickets or campaign slug left on it")
rel = bodies[bodies.find("static void release(ServerLevel l,long id)"):]
check("DsHooks.clear(id)" in rel[:600] and "AiFarKeep.release(l,id)" in rel[:600] and 'vs.setSlug("ai_"+id)' in rel[:600],
      "release clears the DeadlyStrike program, far-keep tickets and gives back TAOV's own slug")
check("info.team.startsWith(\"campaign_\")" in bodies and "return ours&&(info==null" in bodies,
      "matches(): our slug counts only while no foreign team is on the hull (a wild AI on a reused id is not adopted / deleted)")
check("public static List<Long> taovFreeAiWithoutCampaign(List<Long> free)" in bodies
      and "public static int campaignHullsAround(ServerLevel level,double x,double z)" in bodies
      and "Math.abs(p.x-x)+Math.abs(p.z-z)<1600.0" in bodies, "helpers for TAOV's caps (Manhattan 1600 as TAOV)")

mix = rd("mixin/taov/MixinTaovAiSpawnBoost.java")
check('target = "Lcom/verr1/taov/unstable/management/AIPool;listFreeAI()Ljava/util/List;"' in mix
      and 'getMethod("taovFreeAiWithoutCampaign", List.class)' in mix, "TAOV's 12-AI world cap excludes campaign hulls")
check('method = {"commonGeneration", "bomberGeneration"}' in mix
      and 'method = "battleGeneration"' in mix
      and mix.count("return radaraddon$aroundNotCampaign(level, playerPos);") == 2
      and "getAIShipsAroundCount(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/phys/Vec3;)I" in mix
      and "Math.max(0, base - n)" in mix, "TAOV's AI-around caps exclude campaign hulls")
check("import com.yourname" not in mix and "require = 0" in mix, "woven into TAOV: reflection only; optional legacy hooks retained")

keep = rd("ai/AiFarKeep.java")
check("isAir(" not in keep and "isMissileShip(" not in keep and "!owned(id, team, lvl)" in keep,
      "AiFarKeep: no name match over TAOV aircraft; only our own hulls get the long expire range")
check("public static void touch(ServerLevel sl, Object ship, long myId, net.minecraft.core.BlockPos brainPos, boolean ours)" in keep
      and re.search(r"if \(ours \|\| com\.yourname\.radaraddon\.campaign\.CampaignBodies\.member\(sl, myId\)\)\s*\{?\s*bumpManagers\(ship\);", keep),
      "touch(ours=false): tickets only for TAOV's own aircraft")
check("AiFarKeep.touch(sl, ship, myId, worldPosition, false)" in rd("ai/FighterAirPilot.java")
      and "AiFarKeep.touch(level, vs, id, hint, false)" in rd("ai/AiMissileShip.java"),
      "the legacy fighter / missile-ship brains inside TAOV aircraft leave TAOV's lifecycle alone")
check("TaovAiBridge.pooled(shipId)" in rd("deadlystrike/DsRtbRefresh.java"), "RTB refresh never retires a hull parked in TAOV's pool")
check("TaovAiBridge.pooled(myId)) return;" not in rd("ai/FighterAirPilot.java"),
      "the fighter AI pool skip stays reverted (user 10-25 decision)")
check("static final double ENTRY_R=1500;" in rd("campaign/CampaignFront.java"), "contest aircraft enter 1.5 km out (user 10-26)")

print(("PASS" if FAIL == 0 else "FAIL") + f" taov_campaign_separation {PASS} passed, {FAIL} failed" + (" (old code)" if OLD else ""))
raise SystemExit(1 if FAIL else 0)
