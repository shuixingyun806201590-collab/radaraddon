"""GUN-1 (user 10-26 "ai机noxes（应该是所有机型）近距离不会使用机炮攻击玩家"): four layers kept the shared fighter AI off its nose gun.

1. Envelopes: FOX2 broke off inside FOX2_MIN (85 m), after every two IR shots until 800 m, and inside 450 m until it had once been
   beyond 450 m; BVR the same plus a SEPARATE out to 2.2 km after radar shots. The nose gun spawns rounds only inside
   AiNoseGun.FIRE_HORIZ (250 m), so the window was almost never open.
2. Campaign hulls fly physical weapons (AiWeaponMode.legacyVirtual false); DsMountedGuns drives RCWS stations and TAOV gun blocks,
   not noxes' CBC fixed gun -> ammoAvailable false -> never fired.
3. learnLease attached once: another module's lease on the hull (shot receipts, decision audit, joint tasks, queued weapons), a
   ShipLostEvent retirement or a new hull id left fireLearned refusing every shot, silently.
4. The default program (no graph, wild TAOV aircraft) gunned only inside 100 m, extended at 300 m, fired RCWS only, flew STRAFE
   (55 deg off the bearing) and a dry fighter never gunned.
Source contracts; --old checks 2b77bd35 and must fail.
Run: python tools/ai/test_ai_close_guns.py [--old]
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
        return subprocess.run(["git", "show", "2b77bd35:" + SRC + rel], cwd=ROOT, capture_output=True, text=True).stdout
    return (ROOT / SRC / rel).read_text(encoding="utf-8")


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


def body(text, head):
    i = text.find(head)
    if i < 0:
        return ""
    j = text.find("\n\t}\n", i)
    return text[i:j if j > 0 else len(text)]


pilot = rd("ai/FighterAirPilot.java")
gun = rd("ai/AiNoseGun.java")
graph = rd("deadlystrike/DsGraphProgram.java")
check("public static final double FIRE_HORIZ = 250.0;" in gun, "the nose gun's reach is 250 m (what the envelopes open for)")

for name in ("applyFox2Envelope", "applyBvrEnvelope"):
    env = body(pilot, "private void " + name + "(double range, long myId)")
    brk = env.find("} else if (range < GUN_BREAK) {\n\t\t\tgraphKind = DsIntentKind.SEPARATE;")
    win = env.find("} else if (range <= AiNoseGun.FIRE_HORIZ) {\n\t\t\tgraphKind = DsIntentKind.FIRE_GUN;")
    first_sep = min([i for i in (env.find("} else if (foxPass)"), env.find("} else if (bvrPass && farLeft > 0)"),
                                 env.find("} else if (foxPassShots >= FOX2_PER_PASS)")) if i >= 0] or [-1])
    check(brk >= 0 and win > brk and first_sep > win,
          name + ": inside 250 m the fighter guns, ahead of every extend/separate rule (below GUN_BREAK it still breaks)")
    check("range < FOX2_MIN" not in env and "!foxSeenStandoff" not in env and "FOX2_PASS_OUT" not in env,
          name + ": no 85 m / 'never been at standoff' break and no 800 m IR pass extension")
    check("if (range > FOX2_PREF) {" in env, name + ": an IR pass extends to 450 m, then re-engages")
check("public static final double GUN_BREAK = 25.0;" in pilot and "public static final double FOX2_MIN = 85.0;" in pilot,
      "collision break 25 m; the IR missile minimum range stays 85 m")
check(graph.count("IF_RANGE_LT, 1400, 248, 31, 70, 0, 0, 25.0f") == 2 and "1400, 248, 31, 70, 0, 0, 85.0f" not in graph,
      "default FOX2 / BVR graph programs break off below 25 m, not 85 m")

tick = pilot[pilot.find("refreshAim(sl);\n\t\tweaponsVirtual(virtual);"):]
check("if (!virtual && !mountedGuns(sl, ship)) {" in tick[:400] and "noseGun.virtual(true);" in tick[:600],
      "a campaign hull with no drivable gun mount fires the virtual CBC nose gun (missiles stay physical)")
mg = body(pilot, "private boolean mountedGuns(ServerLevel sl, Object ship)")
check("DsMountedGuns.guns(sl, ship) > 0" in mg and "MOUNT_RECHECK_TICKS" in mg, "mount scan cached (every 100 ticks)")
check("weaponsVirtual(false); // joint tasks / V2 brains / ACM" in pilot, "joint tasks / V2 / ACM keep the real mounts")

lease = body(pilot, "private DsLearnLease learnLease(ServerLevel sl, long myId)")
check("DsLearnPilot.lease(sl, myId)" in lease, "an existing lease on the hull is adopted, not refused forever")
check("!DsLearnPilot.owns(learnLease, sl, myId)) learnLease = null;" in lease, "a retired lease is dropped and re-attached")
check("learnRemoved = true" not in lease and "myId <= 0L" in lease,
      "a new hull id (or a tick without a hull) does not switch the gun off for the brain's life")
check('gunWhy(sl, myId, "no learn lease")' in lease, "a missing lease is logged ([AiGun])")
why = body(pilot, "private void gunWhy(ServerLevel sl, long myId, String why)")
check("now - gunWhyAt < 200L" in why and '"[AiGun] ship={} hold: {} virtual={}"' in why, "[AiGun] reasons rate-limited to 10 s")
pulse = body(pilot, "private void pulseNoseGun(ServerLevel sl, Object ship, long myId,")
check("gunWhy(sl, myId, noseGun.lastHold())" in pulse, "a refused shot with the nose on target logs why")
fl = body(gun, "public int fireLearned(")
check('lastHold = "learn lease not owned"' in fl and "if (spawned < 0 && aligned) {" in fl
      and "no drivable mount / ammunition" in fl and "learn rule held (range" in fl,
      "fireLearned names the hold: lease, ammunition/mount, or the learn rule (range/lead)")

tk = pilot[pilot.find("public void tick(ServerLevel sl, BlockPos worldPosition, Object ship, long myId)"):]
check("if (h <= AiNoseGun.FIRE_HORIZ) {\n\t\t\t\tgun = true;" in tk, "default program: guns inside 250 m (was 100 m)")
check("} else if (h < EXTEND_IN && horizNose(ship, own) < GUN_PRESS_NOSE) {" in tk,
      "default program: with the target ahead it presses in instead of extending at 300 m")
check("|| horiz(sl, worldPosition) > AiNoseGun.FIRE_HORIZ)) {\n\t\t\tphase = FighterAirPhase.DRY;" in tk
      and "if (roundsLeft <= 0 && !gun) {" in tk, "default program: a dry fighter still guns a target inside 250 m")
strafe = tk[tk.find("AiGunStrafe.fire(sl, yard, new Vec3(tx, ty, tz));"):][:600]
check("pulseNoseGun(sl, ship, myId, AiNoseGun.fireDot(gh))" in strafe, "default program fires the nose gun, not only RCWS")
check(re.search(r"if \(gun && !graphDriven && ship != null && phase != FighterAirPhase\.NOTCH\s+&& horiz\(sl, worldPosition\) >= GUN_BREAK\) \{"
                r"\s+//[^\n]*\n\s+gunToward\(sl, ship, worldPosition\);\s+\}\s+drive\(sl, ship, worldPosition\);", tk) is not None,
      "default program points the nose at the target (gun BFM) before drive, instead of STRAFE's 55 deg offset")

print(("PASS" if FAIL == 0 else "FAIL") + f" ai_close_guns {PASS} passed, {FAIL} failed" + (" (old code)" if OLD else ""))
raise SystemExit(1 if FAIL else 0)
