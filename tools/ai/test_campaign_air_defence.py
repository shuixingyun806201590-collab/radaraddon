"""Campaign air defence + vehicle render cost (user 10-21).

- "道尔怎么会打玩家": the Tor engages aircraft only (a player in an airborne VS craft), never a player's body.
- "道尔...每个导弹之间有8秒的强CD": 160 ticks between Tor rounds.
- "猎豹几乎没有伤害，直接用CBC的机炮...发射速度为600": real CBC autocannon rounds at gepard_rpm (600/min),
  our sound / muzzle flash, barrel recoil in the renderer.
- "近防炮怎么在打自己的ai飞机": a player's CIWS never engages hired / player-friendly TAOV AI (the team checks
  were skipped off a ship and needed a registered team on one).
- "T72的模型很掉帧": distance LOD meshes (tools/ai/vehicle_lod.py).
Source contracts + mesh checks (no game here). Run: python tools/ai/test_campaign_air_defence.py
"""
from pathlib import Path
import base64
import json
import sys

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
VEH = (J / "campaign/CampaignVehicles.java").read_text(encoding="utf-8")
BE = (J / "campaign/CampaignVehicleBlockEntity.java").read_text(encoding="utf-8")
GUN = (J / "campaign/CampaignGepardGun.java").read_text(encoding="utf-8")
CFG = (J / "campaign/CampaignConfig.java").read_text(encoding="utf-8")
HITS = (J / "campaign/CampaignCbcHits.java").read_text(encoding="utf-8")
CIWS = (J / "aps/CiwsVsTargeting.java").read_text(encoding="utf-8")
IFF = (J / "compat/taov/TaovAllyIff.java").read_text(encoding="utf-8")
REN = (J / "campaign/client/CampaignVehicleRenderer.java").read_text(encoding="utf-8")
POSE = (J / "campaign/client/VehiclePose.java").read_text(encoding="utf-8")
NODE = (J / "campaign/client/VehicleNode.java").read_text(encoding="utf-8")
MODELS = ROOT / "src/main/resources/assets/radaraddon/vehicle_models"
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


# Tor
tor = VEH.split("static void tor(ServerLevel l, CampaignSavedData d, CampaignNode n) {")[1].split("\n    }\n")[0]
check("CampaignIntel.playerShip(p) == 0) continue;" in tor, "Tor: only a player inside an airborne VS craft")
launch = VEH.split("private static boolean launch(")[1].split("\n    }\n")[0]
check('putLong("target_ship", CampaignIntel.playerShip(target));' in launch and "NBT_TARGET_PLAYER" not in launch,
      "Tor round always homes on the craft, never on a player")
check("static final long TOR_GAP = 160, TOR_RELOAD = 1200;" in VEH, "8 s (160 ticks) hard gap between Tor rounds")
check("u.restartAfter = d.clock + (u.ammo == 0 ? TOR_RELOAD : TOR_GAP);" in launch, "gap applied after every round")

# Gepard
gep = BE.split("private void gepardTick(ServerLevel l) {")[1].split("\n    }\n")[0]
check("CampaignGepardGun.fire(l, m, at, air, range, unit.contact)" in gep and "CampaignGepardGun.effects(l, m, dir)" in gep,
      "every shot is a real round + our effects")
check("applyHit" not in gep and "hitPerson" not in gep, "no more dice-roll damage")
check("shotAcc += CampaignGepardGun.perTick(d);" in gep and "barrel++ & 1" in gep, "rate from config, barrels alternate")
check('Map.entry("gepard_rpm",600d)' in CFG and 'd.config.get("gepard_rpm")) / 1200.0' in GUN, "600 rounds a minute = 0.5 per tick")
check("/ CampaignGepardGun.SPEED" in gep, "lead uses the CBC round speed")
check('"ap_autocannon"' in GUN and '"flak_autocannon"' in GUN and '"proximity_fuze"' in GUN, "AP at ground, proximity flak at aircraft")
check("instanceof AbstractAutocannonProjectile round" in GUN and "round.setLifetime(" in GUN and '"setTracer"' in GUN,
      "CBC round with lifetime for the range, tracer")
check("ModSounds.AUTO_CANNON_FIRE.get()" in GUN and "MianbaosModernwarfareModParticleTypes.MORTARFIRE" in GUN, "our sound + muzzle flash")
check('putLong("CampaignSource", source)' in GUN, "rounds tagged as the campaign's")
kin = HITS.split("public static boolean kinetic(")[1].split("\n    }\n")[0]
check('getLong("CampaignSource")!=0L)return true;' in kin, "own rounds never damage campaign components")
stamp = HITS.split("static void stamp(ServerLevel l,Entity e){")[1][:200]
check('tag.getLong("CampaignSource")!=0L)return;' in stamp, "own rounds are not credited to a player")
check("float recoil(String name)" in POSE and 'p.translate(0, 0, -recoil);' in NODE, "barrel run-back along the bore")
check("kind == CampaignKind.GEPARD && time - be.firedAt < 6" in REN, "recoil while the synced firedAt is recent")

# Gepard friendly fire (user 10-21 "猎豹也会攻击自己的ai战斗机": real rounds hit own fighters near the target)
GUN = (J / "campaign/CampaignGepardGun.java").read_text(encoding="utf-8")
HITS = (J / "campaign/CampaignCbcHits.java").read_text(encoding="utf-8")
gep = BE.split("private void gepardTick(ServerLevel l) {")[1].split("\n    }\n")[0]
check("CampaignGepardGun.friendlyInLine(l, muzzle, at, keepShip)) { shotAcc = 0; return; }" in gep, "hold fire with own hull on the line")
side = GUN.split("static boolean campaignSide(ServerLevel l, long shipId) {")[1].split("\n    }\n")[0]
check("CampaignRuntime.unit(l, shipId) != null" in side and "isTaovAi(shipId)" in side and "!com.yourname.radaraddon.compat.taov.TaovAllyIff.isPlayerSideAi(l, shipId)" in side,
      "campaign side = campaign unit or non-player TAOV AI")
line = GUN.split("static boolean friendlyInLine(")[1].split("\n    }\n")[0]
check("s.id() == target" in line and "along > len + LINE_PAST" in line and "LINE_CLEAR" in line, "line to the aim and past it, target excluded")
kin = HITS.split("public static boolean kinetic(")[1].split("\n    }\n")[0]
check('getLong("CampaignSource")!=0L&&CampaignGepardGun.campaignSide(l,' in kin and kin.index("campaignSide") < kin.index("CampaignBases.at"),
      "a Gepard round on a campaign-side hull stops without damage")

# CIWS IFF
snap = CIWS.split("private static Aim snapshot(ServerLevel level, Vec3 muzzle, long ownShipId,\n                                VsShipCache.CachedShip ship, boolean engageHostileVs) {")[1].split("\n    }\n")[0]
check("!AiCombatMass.isTaovAi(ownShipId) && TaovAllyIff.isPlayerSideAi(level, ship.id())) return null;" in snap,
      "player CIWS skips hired / friendly AI, on land too")
check(snap.index("isPlayerSideAi") < snap.index("if (ownShipId != 0L) {"), "before the ship-only team checks")
check("return snap != null && snap.hasBb && snap.allyLike;" in IFF, "allyLike = TAOV hired || isFriendly")

# LOD
VM = (J / "campaign/client/VehicleModels.java").read_text(encoding="utf-8")
check('texture(lod < 0 ? id : id.substring(0, lod))' in VM, "LODs use the base palette texture (no missing-texture)")
check("return 384;" in REN, "drawn out to 384 blocks (LOD2 is cheap)")
for name in ("tor", "gepard", "t72", "tor_wreck", "gepard_wreck", "t72_wreck"):
    check((ROOT / f"src/main/resources/assets/radaraddon/textures/vehicle/{name}.png").exists(), f"{name}.png exists")
FXS = (J / "campaign/CampaignLaunchFx.java").read_text(encoding="utf-8")
check("CampaignLaunchFx.coldLaunch(l, start.x, start.y, start.z);" in VEH and "WeaponSpectacle" not in launch,
      "Tor launch: smoke + launch sound, no explosion spectacle")
check("WeaponSpectacle" not in FXS and "ModSounds.MISSILE_LAUNCH" in FXS, "launch FX has no blast")
BASES = (J / "campaign/CampaignBases.java").read_text(encoding="utf-8")
check("CampaignLaunchFx.coldLaunch(l,u.pos.x,u.pos.y+ASM_STRUCTURE_TOP,u.pos.z);" in BASES, "coastal ASM launch too")
check('String lod = d2 > LOD2 ? "_lod2" : d2 > LOD1 ? "_lod1" : "";' in REN and 'id + lod' in REN and '"_wreck" + lod' in REN,
      "renderer picks the LOD by camera distance (wrecks too)")


def tris(nodes):
    return sum(len(base64.b64decode(n["t"])) // 39 + tris(n.get("children", [])) for n in nodes)


def names(nodes):
    out = []
    for n in nodes:
        out.append((n["name"], tuple(n["p"])))
        out += names(n.get("children", []))
    return out


for i in ("tor", "gepard", "t72", "tor_wreck", "gepard_wreck", "t72_wreck"):
    full = json.loads((MODELS / f"{i}.json").read_text(encoding="utf-8"))["nodes"]
    for lod, cap in (("lod1", .4), ("lod2", .15)):
        f = MODELS / f"{i}_{lod}.json"
        if not f.exists():
            check(False, f"{f.name} missing")
            continue
        low = json.loads(f.read_text(encoding="utf-8"))["nodes"]
        check(names(low) == names(full), f"{i}_{lod}: same nodes and pivots (pose still articulates)")
        check(0 < tris(low) <= tris(full) * cap, f"{i}_{lod}: {tris(full)} -> {tris(low)} triangles (<= {cap:.0%})")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} campaign_air_defence {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
