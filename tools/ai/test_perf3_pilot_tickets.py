"""PERF-3 (CZ-3 plan A, user 10-28 "那你做A吧"): TAOV pilots of our own AI hulls hold no view-distance tickets.

Checks (source contracts; the chunk map itself is vanilla and the switch is the spectator path vanilla already has):
1. MixinChunkMapSkipAiPilot is registered, injects at RETURN of ChunkMap.skipPlayer under the dev name and the SRG name,
   and only turns a false answer into true when AiPilotTickets.skip agrees (never makes a skipped player count).
2. The SRG name matches the 1.20.1 mappings in the gradle cache (client_mappings + obf_to_srg), when they are there.
3. AiPilotTickets: only the TAOV AiBoundFakePlayer class, only with a live level, only when a participating hull, a held follow ticket or a campaign shell owns the pilot;
   off switch; a reflection failure turns the feature off (pilots load chunks as before) instead of guessing.
4. AiFarKeep.holdsChunksFor needs all of: ownership noted within CLAIM_TICKS, our follow ticket held, same dimension.
   Ownership is noted only after the campaign / owned() test in keepFromManager, and in touch() for ours / campaign hulls.
Run: python tools/ai/test_perf3_pilot_tickets.py
"""
from pathlib import Path
import glob
import os
import re
import sys

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


mixin = (SRC / "mixin/perf/MixinChunkMapSkipAiPilot.java").read_text(encoding="utf-8")
tick = (SRC / "ai/AiPilotTickets.java").read_text(encoding="utf-8")
keep = (SRC / "ai/AiFarKeep.java").read_text(encoding="utf-8")
cfg = (ROOT / "src/main/resources/mixins.radaraddon.json").read_text(encoding="utf-8")

check('"perf.MixinChunkMapSkipAiPilot"' in cfg, "mixin registered")
check('"skipPlayer(Lnet/minecraft/server/level/ServerPlayer;)Z"' in mixin and '"m_140329_(Lnet/minecraft/server/level/ServerPlayer;)Z"' in mixin
      and 'at = @At("RETURN")' in mixin, "RETURN of skipPlayer, dev + SRG names")
check("if (!cir.getReturnValueZ() && AiPilotTickets.skip(player)) cir.setReturnValue(true);" in mixin
      and mixin.count("setReturnValue") == 1, "only false -> true, and only when AiPilotTickets agrees")

maps = glob.glob(os.path.expanduser("~/.gradle/caches/forge_gradle/mcp_repo/de/oceanlabs/mcp/mcp_config/1.20.1*/**/client_mappings.txt"), recursive=True)
srg = glob.glob(os.path.expanduser("~/.gradle/caches/forge_gradle/mcp_repo/de/oceanlabs/mcp/mcp_config/1.20.1/mcp_config-1.20.1-obf_to_srg.tsrg"))
if maps and srg:
    text = Path(maps[0]).read_text(encoding="utf-8")
    cls = re.search(r"^net\.minecraft\.server\.level\.ChunkMap -> (\S+):\n((?:    .*\n)+)", text, re.M)
    sp = re.search(r"^net\.minecraft\.server\.level\.ServerPlayer -> (\S+):", text, re.M)
    obf = re.search(r"boolean skipPlayer\(net\.minecraft\.server\.level\.ServerPlayer\) -> (\S+)", cls.group(2)) if cls else None
    tsrg = Path(srg[0]).read_text(encoding="utf-8")
    block = re.search(r"^" + re.escape(cls.group(1)) + r" \S+\n((?:\t.*\n)+)", tsrg, re.M) if cls else None
    name = re.search(r"\t" + re.escape(obf.group(1)) + r" \(L" + re.escape(sp.group(1)) + r";\)Z (\S+)", block.group(1)) if block and obf and sp else None
    check(name is not None and name.group(1) == "m_140329_", "SRG name of ChunkMap.skipPlayer is m_140329_ (" + (name.group(1) if name else "?") + ")")
else:
    print("SKIP SRG check: 1.20.1 mappings not in the gradle cache")

check('"com.verr1.taov.unstable.blocks.AiBoundFakePlayer"' in tick and "if (c != known) return false;" in tick, "only TAOV's AiBoundFakePlayer")
check("VS2ReflectionHelper.isLiveMinecraftLevel(sl)" in tick, "FakeLevel guard")
check(re.search(r"if \(!com\.yourname\.radaraddon\.ai\.distant\.CombatRetention\.participant\(sl, id\)\s*"
                r"&& !AiFarKeep\.holdsChunksFor\(sl, id\)\s*"
                r"&& !com\.yourname\.radaraddon\.campaign\.CampaignShell\.isShell\(sl, id\)\) return false;", tick),
      "fake pilot requires same-world combat membership, a held follow ticket, or a campaign shell")
check('System.getProperty("radaraddon.aiPilotTickets")' in tick and '"true".equalsIgnoreCase' in tick, "off switch -Dradaraddon.aiPilotTickets=true")
check("broken = true;" in tick and "if (!ENABLED || broken" in tick, "reflection failure turns the feature off")
check(not re.search(r"->|::", re.sub(r"/\*.*?\*/|//[^\n]*", "", tick, flags=re.S)), "AiPilotTickets: no lambdas (chunk path)")

m = re.search(r"public static boolean holdsChunksFor\(ServerLevel sl, long id\) \{(.*?)\n\t\}", keep, re.S)
body = m.group(1) if m else ""
check("sl.getGameTime() - at > CLAIM_TICKS" in body and "TICKETS.containsKey(id)" in body
      and "dim == System.identityHashCode(sl.dimension())" in body, "holdsChunksFor: recent ownership + our ticket + same dimension")
kf = keep[keep.index("public static boolean keepFromManager"):keep.index("/** Drop this ship's follow ticket")]
check(kf.index("if (!campaign && !owned(id, team, lvl))") < kf.index("noteOurs(osl, id)"), "ownership noted only after the ownership test")
tc = keep[keep.index("public static void touch(ServerLevel sl, Object ship, long myId, net.minecraft.core.BlockPos brainPos, boolean ours)"):]
tc = tc[:tc.index("private static void noteOurs")]
check("if (ours || com.yourname.radaraddon.campaign.CampaignBodies.member(sl, myId)) {" in tc and "noteOurs(sl, myId);" in tc,
      "touch notes ownership only for ours / campaign hulls (not the legacy brains in TAOV's own aircraft)")
rel = keep[keep.index("public static void release(ServerLevel sl, long shipId)"):]
check("TICKETS.remove(shipId)" in rel[:300], "release drops the ticket, so a released hull's pilot loads chunks again")

print(f"test_perf3_pilot_tickets: pass={PASS} fail={FAIL}")
sys.exit(0 if FAIL == 0 else 1)
