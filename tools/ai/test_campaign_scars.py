#!/usr/bin/env python3
"""Campaign terrain repair (user 10-22: "这种地形被完全摧毁了还会在原地刷吗 要不加个和沉船残骸一样的地形复原？").

Static checks: every block the campaign changes at a node and every block weapons break near its components is journaled
(first prior state only); the site is put back when the node leaves (reset) and around a component rebuilt in place;
restore writes only loaded chunks, lowest first, under a budget, and never over a block a player changed; journals live
in their own files, not in the campaign SavedData.
"""
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
FAILS = []


def check(ok, name):
    print(("PASS " if ok else "FAIL ") + name)
    if not ok:
        FAILS.append(name)


rd = lambda rel: (SRC / rel).read_text(encoding="utf-8")
sc = rd("campaign/CampaignScars.java")
bases = rd("campaign/CampaignBases.java")
rt = rd("campaign/CampaignRuntime.java")

check("CampaignScars.notePrior(l,n.id,p,l.getBlockState(p));l.setBlock(p,air,2);" in bases, "pad clearing remembers what it cleared")
check("CampaignScars.notePrior(l,n.id,f,l.getBlockState(f));l.setBlock(f,foundation,2);CampaignScars.notePlaced(l,n.id,f,foundation);" in bases, "foundations remember the ground and that they are ours")
check("for(BlockPos p:ownership.keySet())CampaignScars.notePrior(" in bases and "for(BlockPos p:ownership.keySet())CampaignScars.notePlaced(" in bases, "component blocks: prior before, placed after")
check("CampaignScars.noteBreak(level,p,cell.state)" in rd("destruction/WeaponDestructionService.java") and "if(cell.ref.shipId()==0&&" in rd("destruction/WeaponDestructionService.java"),
      "weapon destruction journals world blocks it breaks")
check("CampaignScars.noteBreak(l,p,l.getBlockState(p))" in rd("campaign/CampaignProtection.java"), "vanilla / CBC explosions journal what they will blow")
check("s.prior.putIfAbsent(p.asLong(), Block.getId(state))" in sc, "only the first prior state is kept (repeated battles still restore the original ground)")
check("AREA = 32" in sc and "Math.abs(areas[i + 1] - x) > AREA" in sc, "weapon damage counts within 32 blocks of a component")
check(re.search(r"static void reset\(ServerLevel l,CampaignSavedData d,CampaignNode n,int zone,Vec3 site,String type\)\{\s*CampaignScars\.retire\(l,n\.id\);", rt) is not None,
      "a node leaving its site (rebuilt elsewhere, retaken, depot) restores the whole site")
check("CampaignScars.healAround(l,d,n,fresh);" in rt and "if (pad) continue;" in sc, "a component rebuilt in place fills its craters first, other pads untouched")
check("getChunkNow(ChunkPos.getX(chunk), ChunkPos.getZ(chunk)) == null) continue;" in sc and "BUDGET = 3000" in sc, "restore only touches loaded chunks, with a per-tick budget")
check("Integer.compare(BlockPos.getY(" in sc, "lowest blocks first (sand and gravel do not fall)")
check("if (cur.isAir() || !cur.getFluidState().isEmpty() || cur.is(BlockTags.FIRE)) return true;" in sc and "if (placed == -1) return false;" in sc,
      "never overwrites a block a player put there")
check('resolve("radaraddon_campaign_scars")' in sc and "CampaignSavedData" not in re.sub(r"CampaignSavedData\.get\(l\)|CampaignSavedData d", "", sc),
      "journals are their own files, the campaign SavedData format is unchanged")
check("CAP = 400_000" in sc and "s.capped = true" in sc, "journal size is capped per node")
check("CampaignScars.status()" in rd("campaign/CampaignDebug.java"), "/campaign debug shows journal and queue size")
for name in ("CampaignScars", "CampaignScar", "CampaignScarBatch"):
    check(re.search(r"^(public )?final class " + name + r"\b", rd("campaign/" + name + ".java"), re.M) is not None, f"{name} is a top-level class")

print(("FAILED: " + "; ".join(FAILS)) if FAILS else "ALL PASS")
sys.exit(1 if FAILS else 0)
