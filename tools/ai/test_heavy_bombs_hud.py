"""HB-2 (user 10-25): "新做的3000 9000的航弹没有适配进机载雷达hud里面" and "这个支线任务是怎么完成的 我炸了没反应".

1. Heavy bombs on the aircraft: every airborne system (radar HUD stores bar, FCR, laser pod, CCRP, wrench tune, loading timer) finds
   racks through LaserPodRackScan.classify, which returned null for HeavyBombRackBlock; fire / fireDirect had no branch either.
   Without a protocol bump (user's choice) the GBU-57 rides the earth penetrator's kind 6 (GPS, or laser when lased) and the FABs the
   free-fall bomb's kind 23 (no lock, CCRP); release is HeavyBombDrop.execute, the redstone path. Flight: BombAero had no drag class
   for HeavyBombEntity, and three class-name checks knew "earthpenetrator" only.
2. Side-mission zones: StrikeZoneOps.nearestZone returned null for every zone while standalone strike zones are off (the default),
   so explosions inside a campaign zone (side mission, strike nodes) never took HP. The side card now shows each zone's HP.
Source contracts on the current tree; --old runs the same contracts on the commit before (31f69d83) and must fail.
Run: python tools/ai/test_heavy_bombs_hud.py [--old]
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
        return subprocess.run(["git", "show", "31f69d83:" + SRC + rel], cwd=ROOT, capture_output=True, text=True).stdout
    return (ROOT / SRC / rel).read_text(encoding="utf-8")


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


scan = rd("LaserPodRackScan.java")
fire_direct = rd("LaserPodRackFire.java")
cls = scan[scan.index("public static Slot classify("):] if "public static Slot classify(" in scan else scan
check("instanceof com.yourname.radaraddon.munitions.heavy.HeavyBombRackBlock hb" in cls
      and "return new Slot(p, true, 1, hb.type.guided ? (byte) 6 : (byte) 23);" in scan,
      "classify: a loaded heavy rack is a slot (GBU-57 kind 6, FABs kind 23), so the HUD / FCR / pod list it")
fire = scan[scan.index("public static boolean fire(ServerLevel sl, BlockPos rackPos)"):]
check("HeavyBombDrop.execute(sl, rackPos, hb.type)" in fire, "LaserPodRackScan.fire releases a heavy rack (the redstone path)")
check("HeavyBombDrop.execute(sl, rackPos, hb.type)" in fire_direct, "LaserPodRackFire.fireDirect (fallback) releases it too")
proto = rd("network/RadarAddonNetwork.java")
check(int(re.search(r'PROTOCOL_VERSION = "(\d+)"', proto).group(1)) >= 364,
      "no protocol bump for heavy bombs (existing kinds reused); later bumps (FCR-W1 365) are other features'")

aero = rd("munition/BombAero.java")
drag = aero[aero.index("public static BombDrag drag("):aero.index("public static boolean guided(")]
guided = aero[aero.index("public static boolean guided("):]
guided = guided[:guided.index("}")]
check("heavy.HeavyBombEntity) return BombDrag.LOW" in drag, "heavy bombs fly the bomb drag model (LOW, as the earth penetrator)")
check("heavy.HeavyBombEntity h && h.kind().guided" in guided, "only the GBU-57 is tail-kit guided (fin-limited turns)")
mgs = rd("MissileGuidanceSystem.java")
check('track.className().contains("heavybombentity")' in mgs, "GBU-57 in coordinate mode keeps its GPS point (no ship-lock takeover)")
check('name.contains("heavybombentity")' in rd("vs2/ShipAimContact.java"), "heavy bombs are armour piercing against hulls")
lsg = rd("guidance/LaserSpotGuidance.java")
check("HeavyBombEntity h) return h.kind().guided;" in lsg, "laser spots guide the GBU-57, not the FABs")

zone = rd("strike/StrikeZoneOps.java")
near = zone[zone.index("public static StrikeZoneState nearestZone("):]
near = near[:near.index("\n\t}\n")]
check("if (!data.enabled || data.zones.isEmpty()) return null;" not in near
      and "(!data.enabled && !zone.campaign())) continue;" in near,
      "nearestZone finds campaign zones with standalone strike zones off (side-mission bombs count)")
check("public static float campaignZoneHp(ServerLevel sl, int node)" in zone, "campaign zone HP fraction for the side card")
view = rd("campaign/CampaignSiegeView.java")
hud = rd("campaign/client/CampaignFrontHud.java")
check('r.putFloat("hp",com.yourname.radaraddon.strike.StrikeZoneOps.campaignZoneHp(' in view
      and 'r.contains("hp")?r.getFloat("hp"):-1f' in hud, "side card shows each zone's HP (optional key; older clients ignore it)")

print(("PASS" if FAIL == 0 else "FAIL") + f" heavy_bombs_hud {PASS} passed, {FAIL} failed" + (" (old code)" if OLD else ""))
raise SystemExit(1 if FAIL else 0)
