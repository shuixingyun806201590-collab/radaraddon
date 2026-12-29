"""Campaign node ground vehicles (Tor / Gepard / T-72, user 10-21) + thermal emitters for BER-only blocks.

Source + resource contracts and a decode of the packed meshes (no running game here).
Run: python tools/ai/test_campaign_vehicles.py
"""
from pathlib import Path
import base64
import json
import re
import struct
import sys

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
A = ROOT / "src/main/resources/assets/radaraddon"
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


def rd(rel):
    return (J / rel).read_text(encoding="utf-8")


kind = rd("campaign/CampaignKind.java")
veh = rd("campaign/CampaignVehicles.java")
be = rd("campaign/CampaignVehicleBlockEntity.java")
bases = rd("campaign/CampaignBases.java")
rt = rd("campaign/CampaignRuntime.java")
comb = rd("campaign/CampaignCombat.java")
cfg = rd("campaign/CampaignConfig.java")
flir = rd("client/LaserPodFlirEffects.java")

# 1. kinds: appended (saved by name), fixed (speed 0)
check(kind.index("CIWS(") < kind.index("TOR(") < kind.index("GEPARD(") < kind.index("T72("), "vehicle kinds appended after CIWS")
for k in ("TOR", "GEPARD", "T72"):
    m = re.search(k + r"\(([\d.]+),([\d.]+),([\d.]+),([\d.]+),([\d.]+)\)", kind)
    check(m and float(m.group(5)) == 0, f"{k} is a fixed component (speed 0)")
hp = {k: float(re.search(k + r"\(([\d.]+),", kind).group(1)) for k in ("TOR", "GEPARD", "T72", "CIWS")}
check(hp["T72"] < hp["GEPARD"] < hp["TOR"], "T-72 is the softest target")

# 2. placement and life cycle
check("CampaignVehicles.add(l,d,n);" in rt.split("static void createComponents")[1].split("static void addCiws")[0], "new nodes get vehicles (depot too)")
check(rt.count("CampaignVehicles.add(l,d,n);") == 3, "PAC/radar/coastal, depot and strike nodes")
check("CampaignVehicles.ensure(l,d,n);" in rt, "old saves backfilled once")
addv = veh.split("static void add(")[1].split("static Vec3 spot(")[0]
check("n.strike() || n.depot() ? new CampaignKind[0]" in addv, "strike and depot nodes: tanks only, no air defence")
check("SPREAD_MIN = 200, SPREAD_MAX = 800" in veh and "spot(l, r, n.pos, SPREAD_MIN, SPREAD_MAX, taken, VEHICLE_GAP)" in addv, "air defence spread 200-800 blocks from the node")
check("TANK_AREA = 300" in veh and "TANKS = 5" in veh and "spot(l, r, group, 0, TANK_AREA, taken, TANK_GAP)" in addv, "optional mobile group: ~5 vehicles inside a 600-block area")
check("deploy(l,d,n,true,CampaignGroundTanks.enabled(d))" in addv and addv.index("if (!tanks) return;") < addv.index("Vec3 group = spot"), "no default node tanks")
check("u.kind!=CampaignKind.ARMOR&&(!partial||only.contains(u))" in bases and "case ARMOR,T72->null;" in bases, "never seat a static T-72")
check("CampaignVehicles.nodeTank(u) && !CampaignGroundTanks.enabled(d)" in rt, "no static replacement")
check("CampaignScars.removeStaticTanks(l,d)" in rt and "u.group == 0" in veh, "migrate ordinary node guards only")
check("CampaignTerrain.dry(l, x, z)" in veh.split("static Vec3 spot(")[1], "vehicles only on dry ground")
check("if(partial&&only.size()==1&&CampaignVehicles.vehicle(u.kind))CampaignVehicles.reroll(l,d,n,u);" in bases, "an unplaceable vehicle moves instead of waiting forever")
check("(partial||!CampaignVehicles.vehicle(u.kind))" in bases, "whole-node placement never fails (or relocates the node) because of a far vehicle")
check("place(l,d,n,Set.of(vehicle))" in bases, "vehicles laid one at a time")
check("if(!any&&!CampaignPacCycle.manages(n)){CampaignVehicles.abandon(l,d,n);" in rt, "a downed node scraps its garrison (rebuild is not held up)")
check("{repairComponents(l,d,n);if(!n.strike())ensureCiws(l,d,n);CampaignVehicles.ensure(l,d,n);}" in rt, "strike-node tanks are repaired too")
blk = rd("campaign/CampaignVehicleBlock.java")
check("!state.getValue(WRECK)) return;" in blk and "ChequeCurrency.dropChequePoints(sl, pos, amount)" in blk, "mining a wreck drops emerald cheques")
check(not (ROOT / "src/main/resources/data/radaraddon/loot_tables/blocks/campaign_t72.json").exists(), "no loot table: the vehicle itself never drops")
check('Map.entry("wreck_cheques",40d)' in cfg, "salvage amount configurable")
check("long wait=CampaignVehicles.vehicle(u.kind)?vehicleWait:componentWait;" in rt, "vehicles respawn on their own timer")
check('Map.entry("vehicle_recovery",180d)' in cfg and '"vehicle_recovery",' in cfg.split("SECONDS=")[1][:400], "vehicle_recovery in seconds")
check('Map.entry("tor_range",2500d)' in cfg and 'Map.entry("gepard_range",500d)' in cfg and 'Map.entry("t72_range",400d)' in cfg, "ranges configurable")
dest = bases.split("public static void destroy(")[1]
check("setValue(CampaignVehicleBlock.WRECK,true)" in dest and "be.markWreck(l)" in dest and "n.blocks.remove(row.getKey());" in dest, "destroyed vehicle -> wreck block, no longer a campaign block")
check("CampaignVehicles.forget(l,u);" in dest, "dead Tor stops radiating")
check("if(s.getBlock() instanceof CampaignVehicleBlock)return true;" in bases, "a wreck never blocks its replacement's pad")
check("CampaignVehicles.vehicle(k)?4:3" in bases or "CampaignVehicles.vehicle(k)?4" in bases, "vehicle pads do not overlap")
check("CampaignVehicles.facing(u)" in bases, "parked heading is fixed per unit (state(u) is stable)")
check("CampaignVehicles.vehicle(k);" in rd("campaign/CampaignCookoff.java"), "vehicles cook off on death")

# 3. Tor
tor = veh.split("static void tor(")[1].split("private static boolean launch(")[0]
check("CampaignIntel.airborne(l, p)" in tor and "CampaignIntel.enemySees(l, u, p, range)" in tor, "Tor: own radar, air targets only")
check("RadiatingEmitterIndex.upsert(l, BlockPos.containing(u.pos), u.contact, RadiatingEmitterKind.SEARCH, true)" in tor, "Tor radiates (ARM target)")
check("if (torFireBlocked(d, u, CampaignCombat.shots(l))) continue;" in tor and "TOR_CELLS = 8" in veh
      and "s.source == u.contact && !s.ended && !s.torReleased" in veh
      and 'saved.getLong("source") == u.contact && !saved.getBoolean("torReleased")' in veh,
      "8 ready rounds, one guided round per Tor including restored shots")
check("if(!n.disabled)CampaignVehicles.tor(l,d,n);" in bases.split("public static void tick(")[1].split("CampaignUnit radar=")[0], "Tor runs from the campaign tick (no loaded chunk needed)")
check(comb.count("CampaignVehicles.torGuides(d,launcher,actual)") == 2, "command guidance on ships and on flying players")
check("!(launcher!=null&&launcher.kind==CampaignKind.TOR)" in comb, "Tor rounds do not depend on the node radar")

# 4. Gepard / T-72
check('d.config.get("gepard_range")' in be and "CampaignCiws.pickShip(l, muzzle, keepShip, range)" in be, "Gepard: CIWS rules, longer reach")
check("CampaignCiws.pickGround(l, eye, keepShip, range)" in be and "a.aircraft()||airborne(l,a.shipId())" in rd("campaign/CampaignCiws.java"),
      "T-72 does not shoot aircraft, TAOV-classed or player-built in the air (user 10-23)")
check("pickPerson(l, eye, keepPerson, Math.min(range, 300), true)" in be and "if(groundOnly&&(p.isFallFlying()||CampaignIntel.airborne(l,p)))continue;" in rd("campaign/CampaignCiws.java"),
      "T-72 leaves players in the air alone")
gun, shot = rd("campaign/CampaignTankGun.java"), rd("compat/cbcms/CbcMsTankShot.java")
check('new ResourceLocation(CbcMsApSpawn.CBCMS, "normal_ap_shot")' in shot and "proj.shoot(dir.x, dir.y, dir.z, (float) p.vel(), 0f);" in shot and "proj.setLifetime(Math.max(proj.getLifetime(), lifetime));" in shot,
      "T-72 fires a CBCMS standard AP shot at its JSON muzzle velocity, living long enough to arrive (user 10-23)")
check("if (!ModList.get().isLoaded(CBCMS)) return false;" in gun and "FireControlSolver.solveCbc(muzzle, Vec3.ZERO, aim, targetVel, p.vel(), p.gravity(), p.drag(), p.quadratic(), MAX_TICKS)" in gun,
      "drop and lead from the shot's own ballistics; CBCMS classes only touched when it is loaded")
check("if (CampaignTankGun.fire(l, muzzle, aim, targetVel)) return;" in be, "the instant explosion is only the fallback without CBCMS")
check(re.search(r"^public final class CbcMsTankShot\b", shot, re.M) is not None and re.search(r"^final class CampaignTankGun\b", gun, re.M) is not None, "top-level classes")
check("Level.ExplosionInteraction.NONE" in be, "T-72 near a person on foot does not crater land")
check("switch" not in re.sub(r"//[^\n]*", "", be), "no enum switch on the tick path")
ciws = rd("campaign/CampaignCiws.java")
check("pickShip(l,muzzle,keep,RANGE);" in ciws and "pickPerson(l,muzzle,keep,RANGE);" in ciws, "node CIWS keeps its 300-block rules")

# 5. thermal emitters
for rel in ("campaign/CampaignVehicleBlockEntity.java", "fleet/FleetLauncherBlockEntity.java", "array/ArrayCoreEntity.java", "block/entity/AiCiwsBlockEntity.java"):
    src = rd(rel)
    check("ThermalEmitter" in src and "ThermalEmitters.loaded(this)" in src and src.count("ThermalEmitters.removed(this)") >= 2, f"{rel}: thermal emitter registered and released")
check("drawEmitters(event,pose);" in flir and "ThermalEmitters.snapshot()" in flir, "thermal pass draws emitter renderers")
emit = rd("thermal/ThermalEmitters.java")
check("!be.getLevel().isClientSide" in emit and "WeakHashMap" in emit, "client-only weak registry")

# 6. registration + resources + meshes
mod = rd("RadarAddonMod.java")
for b in ("campaign_tor", "campaign_gepard", "campaign_t72"):
    check(f'BLOCKS.register("{b}"' in mod, f"{b} registered")
    check((A / f"blockstates/{b}.json").exists(), f"{b} blockstate")
check('BLOCK_ENTITIES.register(\n      "campaign_vehicle"' in mod, "vehicle block entity type")
check("CampaignVehicleRenderer::new" in rd("client/screen/ClientSetup.java"), "renderer registered")
for mid, names in (("tor", {"combat_module", "search_radar", "tracking_radar", "missile_1", "missile_8"}),
                   ("gepard", {"turret", "search_radar", "gun_left", "gun_right", "tracking_radar"}),
                   ("t72", {"turret", "gun"}), ("tor_wreck", set()), ("gepard_wreck", set()), ("t72_wreck", set())):
    path = A / f"vehicle_models/{mid}.json"
    check(path.exists() and (A / f"textures/vehicle/{mid}.png").exists(), f"{mid}: mesh + texture")
    if not path.exists():
        continue
    data = json.loads(path.read_text(encoding="utf-8"))
    seen, zs, tris = set(), [], 0

    def walk(n):
        global tris
        seen.add(n["name"])
        raw = base64.b64decode(n["t"])
        assert len(raw) % 39 == 0
        tris += len(raw) // 39
        for k in range(0, len(raw), 13):
            zs.append(struct.unpack_from("<hhh", raw, k)[2] / 1024)
        for c in n["children"]:
            walk(c)
    for n in data["nodes"]:
        walk(n)
    check(names <= seen, f"{mid}: articulated nodes {sorted(names - seen)} present")
    check(tris > 1000 and min(zs) < -3 and max(zs) > 3, f"{mid}: decodes ({tris} triangles), vehicle-length along z")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} campaign_vehicles {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
