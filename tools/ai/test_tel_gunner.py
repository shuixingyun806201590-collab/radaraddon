"""Turret structures used like ships (user 10-21): gunner seat on the turret, ladders on contraptions, nested child
bounds, rack loading by hand and via the TEL, all reaching the second-level structure. See TK-005 (section "交互层").

Source contracts + numeric checks (no game here).
Run: python tools/ai/test_tel_gunner.py
"""
from pathlib import Path
import json
import math
import random
import sys

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
R = ROOT / "src/main/resources"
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


mixins = json.loads((R / "mixins.radaraddon.json").read_text(encoding="utf-8"))
gun = rd("ordnance/OrdinanceTelGunner.java")
cli = rd("client/TelGunnerClient.java")
be = rd("ordnance/OrdinanceTelBlockEntity.java")
ops = rd("ordnance/OrdinanceTelNestOps.java")
ext = rd("network/ExtNetwork.java")
rack = rd("bread/cannon/ContraptionRackAccess.java")

# 1. ladders on contraptions
climb = rd("contraption/ContraptionClimb.java")
lm = rd("mixin/MixinLivingEntityContraptionClimb.java")
pm = rd("mixin/client/MixinLocalPlayerContraptionLadder.java")
check('"MixinLivingEntityContraptionClimb"' in json.dumps(mixins["mixins"]) and '"client.MixinLocalPlayerContraptionLadder"' in json.dumps(mixins["client"]),
      "climb mixins registered (common + client)")
check('{"onClimbable", "m_6147_"}' in lm and '@At("RETURN")' in lm, "onClimbable hooked by dev and SRG name (m_6147_ from MCP joined.tsrg)")
check('{"move", "m_6478_"}' in pm and "self.horizontalCollision = true;" in pm and "self.zza > 0.0F" in pm,
      "walking into a contraption ladder climbs (Create's collider never sets horizontalCollision)")
check("ace.toLocalVector(world, 1.0F)" in climb and "BlockTags.CLIMBABLE" in climb and "ScaffoldingBlock" in climb, "local block lookup, climbable tag + scaffolding")
check("p.isPassenger()" in climb and "getAbilities().flying" in climb, "seated / flying players do not climb")

# 2. nested child bounds
sb = ops.split("static void sphereBounds(AbstractContraptionEntity child) {")[1].split("\n\t}\n")[0]
check("sphereBounds(nested);" in ops.split("public static void tick(OrdinanceTelBlockEntity tel) {")[1].split("\n\t}\n")[0], "every nested child widened (both sides)")
check("SPHERED.containsKey(c)" in sb and "b.minX + b.maxX - 1.0" in sb, "never widened twice, even after reload (bounds are saved)")


def rot(axis, deg):
    r = math.radians(deg); c, s = math.cos(r), math.sin(r)
    return {"x": [[1, 0, 0], [0, c, -s], [0, s, c]], "y": [[c, 0, s], [0, 1, 0], [-s, 0, c]], "z": [[c, -s, 0], [s, c, 0], [0, 0, 1]]}[axis]


def app(m, v):
    return [sum(m[i][k] * v[k] for k in range(3)) for i in range(3)]


rnd = random.Random(3)
ok = True
for _ in range(300):
    lo = [rnd.uniform(-6, 0) for _ in range(3)]
    hi = [rnd.uniform(1, 9) for _ in range(3)]
    rr = max(math.dist([x, y, z], [.5, .5, .5]) for x in (lo[0], hi[0]) for y in (lo[1], hi[1]) for z in (lo[2], hi[2]))
    p = [rnd.uniform(lo[i], hi[i]) for i in range(3)]
    q = app(rot(rnd.choice("xyz"), rnd.uniform(-180, 180)), app(rot(rnd.choice("xyz"), rnd.uniform(-180, 180)), [p[i] - .5 for i in range(3)]))
    ok &= all(abs(q[i]) <= rr + 1e-9 for i in range(3))
check(ok, "sphere bounds hold every block of the child under any parent∘child rotation")

# 3. gunner seat
# ext protocol: 5 (TelGunnerAction) -> 6 (NG-D2 NavalGunFx appended after it; gunner id unchanged); later packets are
# appended after it too (RLV-5/6 took it to 10), so only "at least 6" is pinned here.
import re as _re
_proto = _re.search(r'PROTOCOL = "(\d+)"', ext)
check(_proto is not None and int(_proto.group(1)) >= 6 and ext.index("TelGunnerActionPacket.class") < ext.index("NavalGunFxPacket.class") and "TelGunnerActionPacket::handle" in ext and ext.split("TelGunnerActionPacket::handle")[1][:120].count("PLAY_TO_SERVER") == 1,
      "ext channel protocol >= 6 (gunner id unchanged), gunner packet is C2S")
pkt = rd("network/TelGunnerActionPacket.java")
check("BlockPos" not in pkt and "OrdinanceTelGunner.action(sender, pkt.action)" in pkt, "packet carries no position: the server only trusts the sender's vehicle")
check("OrdinanceTelGunner.tick(this);" in be, "aim applied from the TEL server tick")
act = gun.split("public static void action(ServerPlayer p, int action) {")[1]
check("root(p.getVehicle())" in act and "FIRE_GAP" in act and "tel.taov$fire(15, true);" in act, "fire: only from a seat on that turret, rate-limited, same fire path as the controller")
check("PlayerCannonControllerBlockEntity.yawDeg(v)" in gun and "PlayerCannonControllerBlockEntity.pitchDeg(v)" in gun and "VsPhysics.directionToLocal(ship, look, false)" in gun,
      "aim uses the controllers' conversion, in the TEL's ship frame")
check("AIM_STEP_DEG" in gun and "AIM_GAP" in gun, "aim re-commanded only on change (each command sends the TEL packet)")
rt = gun.split("public static AbstractContraptionEntity root(")[1].split("\n    }\n")[0]
check("instanceof OrdinanceTelContraption" in rt and "OrdinanceTelNestOps.rootOf(ace)" in rt, "seat on the turret or on any level riding it")
check("!RELEASED.contains" in gun, "a released player neither aims nor fires")
check("event.isAttack()" in cli and "event.setCanceled(true);" in cli and "!seated || !active" in cli, "attack is taken over only while seated and active")
check("isUse" not in cli, "right click stays normal on the seat (use blocks on the structure)")
check("KeyBindings.TEL_GUNNER.consumeClick()" in cli and "GLFW.GLFW_KEY_O" in rd("client/KeyBindings.java").split("TEL_GUNNER")[1][:200]
      and "event.register(TEL_GUNNER);" in rd("client/KeyBindings.java"), "O takes / releases, registered")
for lang in ("zh_cn", "en_us"):
    d = json.loads((R / f"assets/radaraddon/lang/{lang}.json").read_text(encoding="utf-8"))
    check(all(k in d for k in ("key.radaraddon.tel_gunner", "message.radaraddon.tel_gunner.on", "message.radaraddon.tel_gunner.off")), f"{lang} strings")

# 4. weapons on the second level: load and fire
rl = be.split("public ItemStack taov$reloadCannon(")[1].split("\n\t}\n")[0]
check("OrdinanceTelNestOps.tree(movedContraption)" in rl and "ContraptionRackAccess.tryInsert(rider, left, simulate)" in rl, "TEL reload also fills racks on every riding level")
check("OrdinanceTelNestOps.fireRiders(sl, ace);" in be, "TEL fire reaches riding structures")
ci = rack.split("public static boolean clickInsert(")[1].split("\n\t}\n")[0]
check("matchAce(ace, c.anchor.offset(local), true)" in ci and "player.level().isClientSide()" in ci and "held.copy()" in ci,
      "hand loading: rack-family cells only, client returns true so Create sends the packet, server inserts")
check('"create.MixinContraptionRackInteract"' in json.dumps(mixins["mixins"]) and "!cir.getReturnValueZ()" in rd("mixin/create/MixinContraptionRackInteract.java"),
      "rack click only when Create did not handle the interaction")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} tel_gunner {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
