#!/usr/bin/env python3
"""PC-7 (PL-021, the paratrooper NPCs): PC-6's static line, free fall and canopy for any living jumper.
Card: docs/ai/tasks/2026-11-17-pc7-npc-parachute.md (section 4, A1-A11).
  A1/A2  NpcJumpRules on the real class through javac: hooked() against StaticLineMath.unhooks/opens on a grid, falling(),
         onCableShip, exitVelocity, resume; A6's light fold (StaticLineMath.lightWith) the same way;
  A3-A8  the glue code's rules on the comment-stripped sources (NpcParachutes, ParachuteEntity, ParachuteLandEvent,
         StaticLineHooks, JumpLightBlock / JumpLightAuto, the cable and its renderer, the pack layers);
  A9     the PC-6 tests, unchanged, still pass (skipped with --quick);
  A10    mutants: each one of the card's must fail a check here;
  A11a   with --compile <dir>: <dir>/pc7compile.sh (TK-017: the real MC 1.20.1 + Forge 47.2.0 classpath) compiles it all.
Run: python tools/ai/test_pc7_npc_parachute.py [--quick] [--root <checkout>] [--compile <mc dir>]
"""
import json
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ARGS = sys.argv[1:]
QUICK = "--quick" in ARGS
ROOT = Path(ARGS[ARGS.index("--root") + 1]).resolve() if "--root" in ARGS else Path(__file__).resolve().parents[2]
MC = Path(ARGS[ARGS.index("--compile") + 1]).resolve() if "--compile" in ARGS else None
J = ROOT / "src/main/java/com/yourname/radaraddon"
RES = ROOT / "src/main/resources/assets/radaraddon"
BASE = "85aef2a71"
PURE = ["parachute/StaticLineMath.java", "parachute/NpcJumpRules.java", "parachute/JumpLightBook.java"]
FILES = PURE + ["parachute/NpcParachutes.java", "parachute/ParachuteEntity.java", "parachute/ParachuteLandEvent.java",
                "parachute/StaticLineHooks.java", "parachute/StaticLineLights.java", "parachute/JumpLightAuto.java",
                "parachute/JumpLightBlock.java", "parachute/StaticLineCableBlockEntity.java", "parachute/StaticLineHook.java",
                "parachute/StaticLineRef.java", "parachute/ParachutePacks.java", "parachute/ParachuteItem.java",
                "parachute/StaticLineEvents.java", "client/StaticLineCableRenderer.java", "client/T5PackHumanoidLayer.java",
                "client/T5PackLayer.java", "mixin/client/MixinHumanoidModelParachute.java"]
NEW = ["parachute/NpcJumpRules.java", "parachute/JumpLightBook.java", "parachute/NpcParachutes.java", "parachute/ParachuteLandEvent.java",
       "parachute/StaticLineLights.java", "parachute/JumpLightAuto.java", "client/T5PackHumanoidLayer.java"]


def rd(rel):
    p = J / rel
    return p.read_text(encoding="utf-8") if p.exists() else ""


HARNESS = r'''
import com.yourname.radaraddon.parachute.*;
import java.util.*;
public class Pc7Harness {
  static void ok(boolean c, String n) { System.out.println((c ? "ok   " : "FAIL ") + n); }
  static int expectHooked(boolean worn, boolean riding, double dist, boolean ground, int air, double below, boolean can, boolean ship) {
    if (!worn || riding) return NpcJumpRules.UNHOOK;
    if (StaticLineMath.unhooks(dist, ground, ship)) return NpcJumpRules.UNHOOK;
    return StaticLineMath.opens(dist, air, below, can, ship) ? NpcJumpRules.ARM : NpcJumpRules.KEEP;
  }
  public static void main(String[] a) {
    final int K = NpcJumpRules.KEEP, U = NpcJumpRules.UNHOOK, A = NpcJumpRules.ARM;
    double L = StaticLineMath.LINE, F = StaticLineMath.FAR;
    // A1 named cases
    ok(NpcJumpRules.hooked(false, false, 1, true, 0, 0, false, true) == U && NpcJumpRules.hooked(true, true, 1, false, 0, 0, false, true) == U,
       "A1 pack off or riding: off the cable");
    ok(NpcJumpRules.hooked(true, false, L - 0.1, true, 0, 0, false, true) == K, "A1 walking the deck within the line: stays hooked");
    ok(NpcJumpRules.hooked(true, false, F + 0.1, false, 9, 0, false, true) == U, "A1 past FAR: off");
    ok(NpcJumpRules.hooked(true, false, L + 0.1, true, 0, 0, false, false) == U, "A1 standing on other ground past the line: off");
    ok(NpcJumpRules.hooked(true, false, F - 1, true, 0, 0, false, true) == K, "A1 on the cable's ship: never off by the distance");
    ok(NpcJumpRules.hooked(true, false, L + 0.1, false, StaticLineMath.AIRBORNE, StaticLineMath.BELOW_DECK + 0.1, true, false) == A,
       "A1 out of the door (off the deck 4 ticks, under it, the line out, free to open): armed");
    ok(NpcJumpRules.hooked(true, false, L + 0.1, false, StaticLineMath.AIRBORNE, StaticLineMath.BELOW_DECK + 0.1, false, false) != A,
       "A1 not free to open: never armed");
    ok(NpcJumpRules.hooked(true, false, L + 0.1, false, StaticLineMath.AIRBORNE - 1, 2, true, false) == K
       && NpcJumpRules.hooked(true, false, L + 0.1, false, 9, StaticLineMath.BELOW_DECK, true, false) == K,
       "A1 a step down or a hop in the cabin: not out of the door");
    // A1 grid parity with StaticLineMath (the player's rules)
    boolean[] tf = {true, false}; int n = 0, bad = 0; String first = "";
    for (boolean w : tf) for (boolean r : tf) for (double d : new double[] {0, 2, L - 0.01, L + 0.01, 10, F - 0.01, F + 0.01})
    for (boolean g : tf) for (int air : new int[] {0, 3, 4, 10}) for (double b : new double[] {0, 0.4, 0.6, 3}) for (boolean c : tf) for (boolean s : tf) {
      n++;
      int got = NpcJumpRules.hooked(w, r, d, g, air, b, c, s), exp = expectHooked(w, r, d, g, air, b, c, s);
      if (got != exp) { bad++; if (first.isEmpty()) first = w + "," + r + "," + d + "," + g + "," + air + "," + b + "," + c + "," + s; }
    }
    ok(bad == 0 && n == 3584, "A1 the same as the player's rules on " + n + " cases (" + bad + " differ " + first + ")");
    // A2
    final int FA = NpcJumpRules.FALL, D = NpcJumpRules.DISARM, O = NpcJumpRules.OPEN;
    ok(NpcJumpRules.falling(true,false,false,false,true,12,100,1,true,true)==O
       && NpcJumpRules.falling(true,false,false,false,true,11.99,80.1,1,true,true)==FA
       && NpcJumpRules.falling(true,false,false,false,true,1,80,1,true,true)==O
       && NpcJumpRules.falling(true,false,false,false,true,12,80,1,true,false)==FA
       && NpcJumpRules.falling(true,false,false,false,true,12,80,1,false,true)==FA
       && NpcJumpRules.falling(true,true,false,false,true,12,80,1,true,true)==D
       && NpcJumpRules.probeRange(true,1)>=80, "player trooper early opening and disarm");
    ok(NpcJumpRules.falling(false, false, false, false, true, 60, 1e9, 2, true) == D && NpcJumpRules.falling(true, true, false, false, true, 60, 1e9, 2, true) == D
       && NpcJumpRules.falling(true, false, true, false, true, 60, 1e9, 2, true) == D && NpcJumpRules.falling(true, false, false, true, true, 60, 1e9, 2, true) == D
       && NpcJumpRules.falling(true, false, false, false, false, 60, 1e9, 2, true) == D, "A2 another level / riding / ground / fluid / pack off: disarmed");
    ok(NpcJumpRules.falling(true, false, false, false, true, StaticLineMath.FREEFALL, 1e9, 2, true) == O
       && NpcJumpRules.falling(true, false, false, false, true, StaticLineMath.FREEFALL - 0.1, 1e9, 2, true) == FA, "A2 50 fallen: open; 49.9: falling");
    ok(NpcJumpRules.falling(true, false, false, false, true, 5, StaticLineMath.safeHeight(1.5), 1.5, true) == O
       && NpcJumpRules.falling(true, false, false, false, true, 20, 300, 1.5, true) == FA, "A2 the ground within safeHeight: open; 20 down, high: falling");
    ok(NpcJumpRules.falling(true, false, false, false, true, 80, 3, 2, false) != O, "A2 never without canDeploy");
    ok(NpcJumpRules.falling(true, false, false, false, true, Double.NaN, Double.POSITIVE_INFINITY, 1, true) != O
       && NpcJumpRules.falling(true, false, false, false, true, 10, Double.NaN, 1, true) != O
       && NpcJumpRules.falling(true, false, false, false, true, 10, 40, Double.NaN, true) != O, "A2 not a number: never open");
    ok(NpcJumpRules.onCableShip(true, 999) && NpcJumpRules.onCableShip(false, 0) && NpcJumpRules.onCableShip(false, NpcJumpRules.SHIP_GRACE)
       && !NpcJumpRules.onCableShip(false, NpcJumpRules.SHIP_GRACE + 1) && !NpcJumpRules.onCableShip(false, -1) && NpcJumpRules.SHIP_GRACE == 5,
       "A2 onCableShip: on it, or within SHIP_GRACE (5) ticks of it");
    double[] v = NpcJumpRules.exitVelocity(0.1, -0.2, 0.0, 100, 0, -40), w = NpcJumpRules.exitVelocity(0, 0, 0, Double.NaN, 1, 0);
    ok(Math.abs(v[0] - 5.1) < 1e-9 && Math.abs(v[1] + 0.2) < 1e-9 && Math.abs(v[2] + 2.0) < 1e-9 && w[0] == 0 && Math.abs(w[1] - 0.05) < 1e-9,
       "A2 exitVelocity: his own plus the ship's per second / 20 (not a number: 0)");
    int H = NpcJumpRules.PHASE_HOOKED, M = NpcJumpRules.PHASE_ARMED;
    ok(NpcJumpRules.resume(H, true, false, true, true) == NpcJumpRules.RESUME_NONE && NpcJumpRules.resume(M, true, false, true, false) == NpcJumpRules.RESUME_NONE,
       "A2 resume: riding - nothing (vanilla brought the canopy back)");
    ok(NpcJumpRules.resume(H, false, true, true, false) == NpcJumpRules.RESUME_HOOK && NpcJumpRules.resume(H, false, true, false, false) == NpcJumpRules.RESUME_NONE
       && NpcJumpRules.resume(M, false, true, true, true) == NpcJumpRules.RESUME_NONE, "A2 resume on the ground: hooked again only with the cable there");
    ok(NpcJumpRules.resume(M, false, false, false, false) == NpcJumpRules.RESUME_ARM && NpcJumpRules.resume(H, false, false, true, false) == NpcJumpRules.RESUME_OPEN
       && NpcJumpRules.resume(H, false, false, false, true) == NpcJumpRules.RESUME_OPEN,
       "A2 resume in the air: armed again / out of the door, the hook lost - open at once");
    ok(NpcJumpRules.resume(H, false, false, true, true) == NpcJumpRules.RESUME_HOOK,
       "A2 resume in mid-step in the cabin (hooked, in the air, within the line of its cable): hooked again, not opened (code r1 #8)");
    ok(NpcJumpRules.resume(0, false, false, true, true) == NpcJumpRules.RESUME_NONE && NpcJumpRules.resume(7, false, false, true, true) == NpcJumpRules.RESUME_NONE,
       "A2 resume: a phase it does not know - nothing");
    ok(NpcJumpRules.inheritsShipSpeed(0) && NpcJumpRules.inheritsShipSpeed(NpcJumpRules.EXIT_WINDOW) && !NpcJumpRules.inheritsShipSpeed(NpcJumpRules.EXIT_WINDOW + 1)
       && !NpcJumpRules.inheritsShipSpeed(-1) && NpcJumpRules.EXIT_WINDOW == 20, "A2 the aircraft's speed taken only within VS's 20 ticks of drag (code r1 #7)");
    ok(NpcJumpRules.leftAircraft(false, true, Double.POSITIVE_INFINITY) && NpcJumpRules.leftAircraft(false, true, NpcJumpRules.EXIT_CLEAR + 0.01)
       && !NpcJumpRules.leftAircraft(false, true, 1.0) && !NpcJumpRules.leftAircraft(true, true, 1e9) && !NpcJumpRules.leftAircraft(false, false, 1e9)
       && !NpcJumpRules.leftAircraft(false, true, Double.NaN) && NpcJumpRules.EXIT_CLEAR == 3.0,
       "A2 left the aircraft: off the deck, on it lately, nothing under him within 3 (a hop in the cabin has its floor)");
    ok(NpcJumpRules.belowDeck(true, 10, 8.5, false) == 1.5 && NpcJumpRules.belowDeck(true, 10, 8.5, true) == 1.5 && NpcJumpRules.belowDeck(false, 0, -50, false) == 0
       && NpcJumpRules.belowDeck(false, 0, 5, true) == Double.POSITIVE_INFINITY,
       "A2 below the deck: known - the difference; unknown - 0, but hooked again in the air when read back - under it (code r2 R1)");
    ok(NpcJumpRules.hooked(true, false, L + 0.1, false, 9, NpcJumpRules.belowDeck(false, 0, 5, true), true, false) == A
       && NpcJumpRules.hooked(true, false, L - 0.1, false, 9, NpcJumpRules.belowDeck(false, 0, 5, true), true, false) == K,
       "A2 read back just out of the door: armed past the line; read back mid-hop in the cabin: stays hooked");
    ok(NpcJumpRules.PULL_RETRY == 5, "A2 a refused seat tried again every 5 ticks (code r2 R2)");
    // A6 the drop runs' lights, by cable (code r1 #1 #2)
    JumpLightBook b = new JumpLightBook();
    Set<String> c1 = b.light("c1", List.of("L1", "L2"));
    ok(c1.equals(Set.of("L1", "L2")) && b.on("L1") && b.on("L2") && !b.on("L3"), "A6 a run lights its lights");
    b.light("c2", List.of("L2", "L3"));
    Set<String> out1 = b.putOut("c1");
    ok(out1.equals(Set.of("L1", "L2")) && !b.on("L1") && b.on("L2") && b.on("L3"), "A6 putting a run out keeps a light another run lit");
    ok(b.putOut("c1").isEmpty() && b.putOut("nope").isEmpty(), "A6 putting out twice, or a run that lit nothing: nothing");
    Set<String> re = b.light("c2", List.of("L4"));
    ok(re.equals(Set.of("L2", "L3", "L4")) && !b.on("L2") && !b.on("L3") && b.on("L4"), "A6 a run lit again puts out what it lit before");
    b.light("c3", List.of());
    ok(b.putOut("c3").isEmpty(), "A6 a run that found no light lights nothing");
    Set<String> all = b.clear();
    ok(all.equals(Set.of("L4")) && !b.on("L4") && b.putOut("c2").isEmpty(), "A6 clear: every lit light handed back to be read again, nothing kept");
    // A6 the light fold
    int G = StaticLineMath.LIGHT_GREEN, R = StaticLineMath.LIGHT_RED, N = StaticLineMath.LIGHT_NONE;
    ok(StaticLineMath.lightWith(N, false) == R && StaticLineMath.lightWith(N, true) == G && StaticLineMath.lightWith(R, true) == G
       && StaticLineMath.lightWith(G, false) == G && StaticLineMath.lightWith(R, false) == R, "A6 lights: any green - green, else any - red (none read: none)");
  }
}
'''


def run_harness(S):
    jc, jv = shutil.which("javac"), shutil.which("java")
    if not jc or not jv:
        raise SystemExit("javac / java not found")
    with tempfile.TemporaryDirectory(prefix="pc7-") as tmp:
        t = Path(tmp)
        pk = t / "src/com/yourname/radaraddon/parachute"
        pk.mkdir(parents=True)
        for rel in PURE:
            (pk / Path(rel).name).write_text(S[rel], encoding="utf-8")
        (t / "src/Pc7Harness.java").write_text(HARNESS, encoding="utf-8")
        c = subprocess.run([jc, "-d", str(t / "out"), *map(str, (t / "src").rglob("*.java"))], capture_output=True, text=True)
        if c.returncode:
            return {"A0 the pure classes compile": False}
        r = subprocess.run([jv, "-cp", str(t / "out"), "Pc7Harness"], capture_output=True, text=True, timeout=120)
        out = {"A0 harness ran": r.returncode == 0}
        for line in r.stdout.splitlines():
            if line.startswith(("ok ", "FAIL ")):
                out[line[5:].split(" (")[0].strip()] = line.startswith("ok")
        return out


def code(text):
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    return re.sub(r"//[^\n]*", "", text)


def body(text, sig):
    i = text.find(sig)
    if i < 0:
        return ""
    j = text.find("\n\t}\n", i)
    return text[i:j if j > 0 else len(text)]


def tops(text):
    return re.findall(r"^(?:public |final |abstract )*(?:class|record|enum|interface) (\w+)", text, re.M)


def order(text, *parts):
    idx = [text.find(p) for p in parts]
    return all(i >= 0 for i in idx) and idx == sorted(idx)


def source_checks(S):
    raw = S
    S = {k: code(v) for k, v in S.items()}
    res = {}
    NP, PE, H = S["parachute/NpcParachutes.java"], S["parachute/ParachuteEntity.java"], S["parachute/StaticLineHooks.java"]
    # A3 NpcParachutes
    lt = body(NP, "public static void onLevelTick(")
    res["A3 the driver: level tick END, server, live first, its own level's entries, over snapshots"] = (
        "e.phase != TickEvent.Phase.END" in lt and "e.level instanceof ServerLevel level" in lt
        and "HOOKED.isEmpty() && ARMED.isEmpty()\n\t\t\t\t|| !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {" in lt
        and "new ArrayList<>(HOOKED.keySet())" in lt and "new ArrayList<>(ARMED.keySet())" in lt
        and "ref.dim.equals(level.dimension())" in lt and "f.dim.equals(level.dimension())" in lt and lt.count("ticking(level, mob)") == 2
        and "forget(level.getServer(), id);" in lt and "@SubscribeEvent\n\tpublic static void onLevelTick(TickEvent.LevelTickEvent e)" in NP)
    tg = body(NP, "private static boolean ticking(")
    res["A3 a jumper whose chunk is not loaded or not ticking entities waits"] = "getChunkNow(at.getX() >> 4, at.getZ() >> 4) != null" in tg and "&& level.isPositionEntityTicking(at)" in tg
    th = body(NP, "static void tickHooked(")
    res["A3 hooked: the cable's chunk never loaded, UNLOADED_MAX, cable gone / shipyard without ship / no frame: off"] = (
        order(th, "if (level.getChunkSource().getChunkNow(ref.cable.getX() >> 4, ref.cable.getZ() >> 4) == null) {", "StaticLineHooks.UNLOADED_MAX",
              "level.getBlockEntity(ref.cable)") and "ship == null && VsPhysics.isShipyardBlock(level, ref.cable)" in th
        and "VsPhysics.pointToLocal(ship, mob.position(), false)" in th and "if (feet == null) {\n\t\t\tunhook(mob);" in th
        and "cable.addHook(mob.getUUID(), mob.getId());" in th)
    res["A3 hooked: decided by NpcJumpRules only (its ship by onCableShip)"] = (
        "NpcJumpRules.hooked(ParachutePacks.worn(mob), mob.isPassenger(), dist, mob.onGround(), ref.airborne, belowDeck,\n\t\t\t\tParachuteItem.canDeploy(mob), onShip)" in th
        and "NpcJumpRules.onCableShip(nowOnIt, now - ref.onShipAt)" in th and "StaticLineMath.opens(" not in th and "StaticLineMath.unhooks(" not in th)
    arm = th[th.find("act == NpcJumpRules.ARM"):]
    la = body(NP, "private static void leaveAircraft(")
    res["A3 out of the door: the line left at the door, armed (no pull)"] = (
        "cable.hookToTrail(mob.getUUID(), cable.along(snap), sill, now, false);" in arm
        and "ARMED.put(mob.getUUID(), new StaticLineFall(level.dimension(), mob.getY()));" in arm and "pull(" not in th)
    res["A3 off the aircraft (S6): VS's drag cleared and its speed taken the tick he leaves it, once; at the arming only if not yet"] = (
        "if (ship != null && !ref.exited && !mob.onGround() && onShip\n\t\t\t\t&& NpcJumpRules.leftAircraft(mob.onGround(), onShip, StaticLineHooks.groundBelow(level, mob.position(), NpcJumpRules.EXIT_CLEAR + 1.0))) {" in th
        and "ref.airborne = 0;\n\t\t\tref.exited = false;" in th
        and order(th, "NpcJumpRules.leftAircraft(", "leaveAircraft(mob, ship, now - ref.onShipAt);\n\t\t\tref.exited = true;", "NpcJumpRules.hooked(")
        and "if (ship != null && !ref.exited) {" in arm and "leaveAircraft(mob, ship, now - ref.onShipAt);" in arm
        and order(la, "VsPhysics.clearShipDrag(mob);", "NpcJumpRules.inheritsShipSpeed(ticksOffShip)", "VsPhysics.pointVelocity(ship, mob.position())",
                  "NpcJumpRules.exitVelocity(", "mob.setDeltaMovement(") and "mob.hurtMarked = true;" in la)
    tf = body(NP, "static void tickFall(")
    res["A3 armed: NpcJumpRules.falling, the ground down his own column, OPEN pulls, a refused seat tried again in a few ticks"] = (
        "NpcJumpRules.falling(" in tf and "StaticLineHooks.groundBelow(level, mob.position()" in tf
        and "act == NpcJumpRules.OPEN && level.getGameTime() >= f.nextPull" in tf
        and order(tf, "if (pull(mob) == null) {", "f.nextPull = level.getGameTime() + NpcJumpRules.PULL_RETRY;", "ARMED.put(mob.getUUID(), f);")
        and "speed = Math.max(0.0, f.lastY - y)" in tf and "f.lastY = y;" in tf)
    hk = body(NP, "public static boolean hook(")
    res["A3 hook: checked first, false and nothing changed; a player to PC-6"] = (
        all(x in hk for x in ("cable.getLevel() != level", "cable.isRemoved()", "!mob.isAlive()", "mob.isRemoved()", "mob.isPassenger()",
                              "!ParachutePacks.worn(mob)", "isLiveMinecraftLevel(level)", "return false;", "StaticLineHooks.hook(p, cable);"))
        and order(hk, "return false;", "HOOKED.put(", "cable.addHook(mob.getUUID(), mob.getId());"))
    lv, dt, jn = body(NP, "public static void onLeave("), body(NP, "public static void onDeath("), body(NP, "public static void onJoin(")
    res["A5 the event's jumper may be dead (its death first) - documented"] = "isAlive()" in raw["parachute/ParachuteLandEvent.java"]
    res["A3 the entity events: server levels only (they fire on clients too)"] = (
        lv.find("e.getLevel() instanceof ServerLevel level") >= 0 and lv.find("e.getLevel() instanceof ServerLevel level") < lv.find("forget(")
        and "mob.level() instanceof ServerLevel level" in dt and "e.getLevel() instanceof ServerLevel level" in jn)
    res["A3 leaving the level: off the tables, his saved phase kept; death: both"] = (
        "forget(level.getServer(), mob.getUUID());" in lv and "clearTag(" not in lv and "forget(level.getServer(), mob.getUUID());" in dt and "clearTag(mob);" in dt)
    wl = body(NP, "private static boolean withinLine(")
    res["A3 hooked again in the air when read back: deck unknown, taken as above him (code r2 R1)"] = (
        "ref.resumedInAir = !mob.onGround();" in jn
        and "NpcJumpRules.belowDeck(ref.deck != null, ref.deck == null ? 0.0 : ref.deck.y, feet.y, ref.resumedInAir)" in th)
    res["A3 read back: resumed by NpcJumpRules.resume (near his cable in its frame), the cable's chunk never loaded, open-at-once by a full free fall"] = (
        "NpcJumpRules.resume(sameDim ? t.getInt(\"Phase\") : 0, mob.isPassenger(), mob.onGround(), be != null, near)" in jn
        and "boolean near = be != null && !mob.onGround() && withinLine(level, be, mob);" in jn
        and "VsPhysics.pointToLocal(ship, mob.position(), false)" in wl and "cable.runFor(mob.getUUID())" in wl and "<= StaticLineMath.LINE" in wl
        and "getChunkNow(cable.getX() >> 4, cable.getZ() >> 4) != null" in jn and "armAgain(mob, level, mob.getY() + StaticLineMath.FREEFALL)" in jn
        and "armAgain(mob, level, t.getDouble(\"ExitY\"))" in jn and "f.lastY = mob.getY();" in body(NP, "private static void armAgain("))
    fg = body(NP, "private static void forget(")
    res["A3 forget: the cable's hook too, a loaded cable only"] = "level.isLoaded(ref.cable)" in fg and "cable.removeHook(id);" in fg and "ARMED.remove(id);" in fg
    res["A3 cleared when the server stops; no messages; players to PC-6"] = (
        "clear(e.getServer());" in body(NP, "public static void onStopping(")
        and all(x in body(NP, "static void clear(@Nullable MinecraftServer server) {") for x in ("HOOKED.clear();", "ARMED.clear();", "JumpLightAuto.clear(server);"))
        and "displayClientMessage" not in NP and "StaticLineHooks.unhook(p, null);" in NP and "ParachutePacks.pull(p, false);" in NP
        and "!(l instanceof Player)" in body(NP, "private static LivingEntity living("))
    pl = body(NP, "public static ParachuteEntity pull(")
    res["A3 pull: worn and canDeploy first, a refused seat leaves no canopy, one use, the phase cleared"] = (
        order(pl, "ParachuteItem.canDeploy(mob)", "ParachuteEntity.deploy(mob.level(), mob,", "if (mob.getVehicle() != chute) {", "chute.discard();", "hurtAndBreak(1, mob,",
              "forget(mob.getServer(), mob.getUUID());", "clearTag(mob);"))
    sv = body(NP, "private static void save(")
    res["A3 the saved phase: radaraddon_jump {Phase, Dim, Cable, ExitY when armed}"] = (
        'TAG = "radaraddon_jump"' in NP and all(x in sv for x in ('t.putInt("Phase", phase);', 't.putString("Dim",', 't.putLong("Cable",', 't.putDouble("ExitY", exitY);'))
        and "mob.getPersistentData().put(TAG, t);" in sv)
    # A4 ParachuteEntity
    sf = body(PE, "private void serverFlying() {")
    res["A4 an NPC rider flies on (mobFlying); none or a non-living rider is still a cut-away"] = (
        order(sf, "if (!(rider instanceof Player)) {", "if (rider instanceof LivingEntity mob) {\n\t\t\t\tmobFlying(mob);\n\t\t\t\treturn;",
              "if (rider != null) {\n\t\t\t\tejectPassengers();", "\t\t\tsetState(CUT);\n\t\t\tcoolCutPack();\n\t\t\tpostEnd(CUT, 0.0F);"))
    tk = body(PE, "public void tick() {")
    res["A4 the server flies an NPC's canopy"] = "} else if (!level().isClientSide() && mobRider() != null) {\n\t\t\t\tfly();" in tk
    res["A4 its sink counts (server, SELF, flying, an NPC)"] = (
        "type == MoverType.SELF && !level().isClientSide() && state() == FLYING && mobRider() != null" in body(PE, "private boolean mobFlown(")
        and "if (type == MoverType.PLAYER && !level().isClientSide() || mobFlown(type)) {" in body(PE, "public void move(MoverType type, Vec3 delta) {"))
    mf = body(PE, "private void mobFlying(")
    res["A4 mobFlying: a dead rider is cut away (no landing); ground, a ship's deck, still, water, lava land him"] = (
        order(mf, "serverRider = mob.getUUID();", "if (!mob.isAlive() || mob.isRemoved()) {", "postEnd(CUT, 0.0F);", "land(mob);")
        and "onGroundProbe() || deckBelow() || stillMoves >= STILL_LANDED || isInWater() || isInLava()" in mf
        and "StaticLineHooks.groundBelow(sl, position().add(0.0, 0.5, 0.0), reach + 0.1) <= reach" in body(PE, "private boolean deckBelow() {")
        and "double reach = 0.5 + GROUND_PROBE + Math.max(0.0, sink0);" in body(PE, "private boolean deckBelow() {"))
    ld = body(PE, "private void land(LivingEntity rider) {")
    res["A4 land(LivingEntity) as land(Player): landed, ejected, fall reset, the worst of three sinks hurts, then the event"] = (
        order(ld, "Math.max(sink0, Math.max(sink1, sink2))", "setState(LANDED);", "ejectPassengers();", "rider.resetFallDistance();",
              "ParachuteMath.landingDamage(sink)", "postEnd(LANDED, dmg);"))
    pr = body(PE, "protected void positionRider(")
    res["A4 an NPC's feet at the canopy's position (his own riding offset undone)"] = (
        "if (hasPassenger(passenger) && !(passenger instanceof Player)) {" in pr and "move.accept(passenger, getX(), getY(), getZ());" in pr)
    res["A4 only a player rolls on landing"] = "lastRider != null && lastRiderPlayer" in PE and "lastRiderPlayer = rider instanceof Player;" in PE
    res["A4 deploy takes any living jumper; mobRider is never a player"] = (
        "public static ParachuteEntity deploy(Level level, LivingEntity jumper, int color, byte kind) {" in PE
        and "getFirstPassenger() instanceof LivingEntity l && !(l instanceof Player) ? l : null" in body(PE, "public LivingEntity mobRider() {"))
    # A5 the event
    EV = S["parachute/ParachuteLandEvent.java"]
    pe = body(PE, "private void postEnd(")
    res["A5 ParachuteLandEvent: top-level, not cancellable, its fields"] = (
        tops(EV) == ["ParachuteLandEvent"] and "public class ParachuteLandEvent extends Event" in EV and "Cancelable" not in EV
        and all(x in EV for x in ("public final LivingEntity jumper;", "public final UUID jumperId;", "public final ParachuteEntity chute;",
                                  "public final byte outcome;", "public final float damage;", "public final Vec3 at;"))
        and "At most once a canopy" in raw["parachute/ParachuteLandEvent.java"])
    res["A5 posted at most once, server only, never for a riderless canopy; four ends post it"] = (
        order(pe, "if (ended || serverRider == null || level().isClientSide()) {", "ended = true;", "MinecraftForge.EVENT_BUS.post(new ParachuteLandEvent(")
        and "level().getPlayerByUUID(serverRider)" in pe and "sl.getEntity(serverRider) instanceof LivingEntity l" in pe
        and PE.count("postEnd(") == 5 and "postEnd(LANDED, dmg);" in body(PE, "private void land(Player rider) {"))
    # A6 lights
    lg, ln, rl = body(H, "public static int light("), body(H, "static List<BlockPos> lightsNear("), body(H, "static int readLights(")
    res["A6 light(): live first, the cable's chunk never loaded, cached by level and cable (StaticLineLights), rescanned, pruned"] = (
        "lightsNear(level, cable)" in lg and "readLights(level, lights)" in lg and "isLiveMinecraftLevel(level)" in ln
        and "getChunkNow(cable.getX() >> 4, cable.getZ() >> 4) == null" in ln and 'level.dimension().location() + "@" + cable.asLong()' in ln
        and "now - c.scanned >= StaticLineMath.LIGHT_RESCAN" in ln and "4L * StaticLineMath.LIGHT_RESCAN" in ln
        and "Map<String, StaticLineLights> LIGHTS" in H and tops(S["parachute/StaticLineLights.java"]) == ["StaticLineLights"]
        and "LIGHTS.clear();" in body(H, "public static void clear() {"))
    res["A6 the lights read every time, loaded ones only, by the one fold, shared with the commands"] = (
        "if (!level.isLoaded(lp)) {\n\t\t\t\tcontinue;" in rl and "StaticLineMath.lightWith(light, s.getValue(JumpLightBlock.GO))" in rl
        and "int light = readLights(level, ref.lights);" in body(H, "private static void commands("))
    JL, JA = S["parachute/JumpLightBlock.java"], S["parachute/JumpLightAuto.java"]
    res["A6 a jump light is green on redstone or the drop run's switch; refresh by the same rule"] = (
        "boolean on = level.hasNeighborSignal(pos) || JumpLightAuto.on(level, pos);" in body(JL, "public void neighborChanged(")
        and "boolean on = level.hasNeighborSignal(pos) || JumpLightAuto.on(level, pos);" in body(JL, "public static void refresh(")
        and "isLiveMinecraftLevel(level)" in body(JL, "public static void refresh(") and "!level.isLoaded(pos)" in body(JL, "public static void refresh(")
        and tops(JA) == ["JumpLightAuto"] and "!level.isClientSide() && BOOK.on(" in JA and "refreshAll(server, BOOK.clear());" in JA
        and "refreshAll(level.getServer(), go ? BOOK.light(c, keys) : BOOK.putOut(c));" in JA and "JumpLightBlock.refresh(level, BlockPos.of(" in JA
        and "JumpLightAuto.set(level, cable, go ? StaticLineHooks.lightsNear(level, cable) : java.util.List.of(), go);" in body(NP, "public static void greenLight("))
    res["A6 a light green by no one is put right when it is looked for (code r1 #1)"] = "JumpLightBlock.refresh(level, m.immutable());" in body(H, "static List<BlockPos> findLights(")
    res["A6 refresh reads no redstone next to an unloaded block (code r2 R3)"] = (
        "for (Direction d : Direction.values()) {\n\t\t\tif (!level.isLoaded(pos.relative(d))) {\n\t\t\t\treturn;" in body(JL, "public static void refresh("))
    bs = RES / "blockstates/jump_light.json"
    res["A6 the jump light's blockstate unchanged (8 variants)"] = bs.exists() and len(json.loads(bs.read_text(encoding="utf-8"))["variants"]) == 8
    # A7 the cable
    BE, RR = S["parachute/StaticLineCableBlockEntity.java"], S["client/StaticLineCableRenderer.java"]
    res["A7 the cable keeps NPC hooks (hookedTo asks NpcParachutes)"] = "|| NpcParachutes.hookedTo(id, dim, pos);" in body(H, "public static boolean hookedTo(")
    res["A7 the hook's entity id synced as E, never saved"] = (
        'if (h.entity >= 0) {\n\t\t\t\tt.putInt("E", h.entity);' in BE and 't.contains("E") ? t.getInt("E") : -1' in BE
        and "saveAdditional" not in BE and "setChanged" not in BE and "deck" not in BE.lower()
        and "this.entity = entity;" in S["parachute/StaticLineHook.java"] and "this(player, lo, hi, -1);" in S["parachute/StaticLineHook.java"])
    jp = body(RR, "static LivingEntity jumper(")
    res["A7 the renderer finds an NPC by his synced id, checked against the UUID; a player by UUID; FAR kept"] = (
        "if (h.entity < 0) {\n\t\t\treturn level.getPlayerByUUID(h.player);" in jp
        and "level.getEntity(h.entity) instanceof LivingEntity l && h.player.equals(l.getUUID()) ? l : null" in jp
        and "LivingEntity p = jumper(level, h);" in RR and "snap.distanceTo(pack) > StaticLineMath.FAR" in RR and "static Vec3 packTop(LivingEntity p, float pt)" in RR)
    # A8 client
    HL, TL = S["client/T5PackHumanoidLayer.java"], S["client/T5PackLayer.java"]
    res["A8 the humanoid pack layer: generic, not final; the player's a final subclass, its constructor unchanged"] = (
        "public class T5PackHumanoidLayer<T extends LivingEntity, M extends HumanoidModel<T>> extends RenderLayer<T, M> {" in HL
        and "ParachutePacks.worn(e)" in HL and "StaticLineClient.hooked(e.getUUID())" in HL
        and "public final class T5PackLayer extends T5PackHumanoidLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {" in TL
        and "public T5PackLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent, EntityModelSet models) {" in TL
        and tops(HL) == ["T5PackHumanoidLayer"] and tops(TL) == ["T5PackLayer"])
    IT = S["parachute/ParachuteItem.java"]
    res["A8 worn(LivingEntity); canDeploy for an NPC (a player to his own)"] = (
        "public static boolean worn(LivingEntity p) {" in S["parachute/ParachutePacks.java"]
        and "if (e instanceof Player player) {\n\t\t\treturn canDeploy(player);" in body(IT, "public static boolean canDeploy(LivingEntity e) {")
        and IT.find("public static boolean canDeploy(Player p) {") < IT.find("public static boolean canDeploy(LivingEntity e) {"))
    mx = subprocess.run(["git", "-C", str(ROOT), "show", f"{BASE}:src/main/java/com/yourname/radaraddon/mixin/client/MixinHumanoidModelParachute.java"],
                        capture_output=True, text=True)
    if mx.returncode == 0:
        res["A8 the hanging pose's mixin untouched"] = mx.stdout == raw["mixin/client/MixinHumanoidModelParachute.java"]
    # general
    res["G the new classes: one top-level class each"] = all(len(tops(S[f])) == 1 for f in NEW)
    res["G no empty catch"] = not any(re.search(r"catch\s*\([^)]*\)\s*\{\s*\}", S[f]) for f in FILES)
    res["G common classes carry no client classes, no packets"] = not any(
        x in S[f] for f in FILES if f.startswith("parachute/") for x in ("net.minecraft.client", "SimpleChannel", "registerMessage", "PacketDistributor"))
    res["G StaticLineEvents untouched (disarm(p) three times)"] = S["parachute/StaticLineEvents.java"].count("StaticLineHooks.disarm(p);") == 3
    return res


MUTANTS = [
    ("an NPC rider is still cut away", "parachute/ParachuteEntity.java", "\t\t\tif (rider instanceof LivingEntity mob) {\n\t\t\t\tmobFlying(mob);\n\t\t\t\treturn;\n\t\t\t}\n", ""),
    ("the server does not fly an NPC's canopy", "parachute/ParachuteEntity.java", "} else if (!level().isClientSide() && mobRider() != null) {", "} else if (false) {"),
    ("mobFlown counts no sink", "parachute/ParachuteEntity.java", " || mobFlown(type)) {", ") {"),
    ("hookedTo forgets NPCs", "parachute/StaticLineHooks.java", " || NpcParachutes.hookedTo(id, dim, pos)", ""),
    ("no live check in the driver", "parachute/NpcParachutes.java", "HOOKED.isEmpty() && ARMED.isEmpty()\n\t\t\t\t|| !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {",
     "HOOKED.isEmpty() && ARMED.isEmpty()) {"),
    ("loads the cable's chunk", "parachute/NpcParachutes.java", "if (level.getChunkSource().getChunkNow(ref.cable.getX() >> 4, ref.cable.getZ() >> 4) == null) {",
     "if (level.getChunkSource().getChunk(ref.cable.getX() >> 4, ref.cable.getZ() >> 4, true) == null) {"),
    ("runs in a chunk not ticking entities", "parachute/NpcParachutes.java", " && level.isPositionEntityTicking(at)", ""),
    ("the leave event on any side", "parachute/NpcParachutes.java",
     "if (!(e.getLevel() instanceof ServerLevel level) || e.getEntity() instanceof Player || !(e.getEntity() instanceof LivingEntity mob)) {\n\t\t\treturn;\n\t\t}\n\t\tforget(level.getServer(), mob.getUUID());",
     "if (!(e.getEntity() instanceof LivingEntity mob)) {\n\t\t\treturn;\n\t\t}\n\t\tforget(mob.getServer(), mob.getUUID());"),
    ("leaving keeps him in the tables", "parachute/NpcParachutes.java", "\t\tforget(level.getServer(), mob.getUUID());\n\t}\n\n\t@SubscribeEvent\n\tpublic static void onDeath(",
     "\t}\n\n\t@SubscribeEvent\n\tpublic static void onDeath("),
    ("leaving drops his saved phase", "parachute/NpcParachutes.java", "\t\tforget(level.getServer(), mob.getUUID());\n\t}\n\n\t@SubscribeEvent\n\tpublic static void onDeath(",
     "\t\tforget(level.getServer(), mob.getUUID());\n\t\tclearTag(mob);\n\t}\n\n\t@SubscribeEvent\n\tpublic static void onDeath("),
    ("the event posted twice", "parachute/ParachuteEntity.java", "\t\tended = true;\n", ""),
    ("an NPC hangs at his own riding offset", "parachute/ParachuteEntity.java", "\t\t\tmove.accept(passenger, getX(), getY(), getZ());\n", ""),
    ("the door pulls at once", "parachute/NpcParachutes.java", "\t\t\tARMED.put(mob.getUUID(), new StaticLineFall(level.dimension(), mob.getY()));\n", "\t\t\tpull(mob);\n"),
    ("VS's drag not cleared at the door", "parachute/NpcParachutes.java", "\t\tVsPhysics.clearShipDrag(mob);\n", ""),
    ("left only when the line arms", "parachute/NpcParachutes.java", "\t\t\tleaveAircraft(mob, ship, now - ref.onShipAt);\n\t\t\tref.exited = true;\n", ""),
    ("the speed taken twice", "parachute/NpcParachutes.java", "\t\t\tif (ship != null && !ref.exited) {", "\t\t\tif (ship != null) {"),
    ("left once for good (back on a deck, never again)", "parachute/NpcParachutes.java", "\t\t\tref.exited = false;", ""),
    ("a hop in the cabin taken for leaving", "parachute/NpcJumpRules.java", "return !onGround && onShipLately && groundBelow > EXIT_CLEAR;", "return !onGround && onShipLately;"),
    ("the hook's id not synced", "parachute/StaticLineCableBlockEntity.java", '\t\t\t\tt.putInt("E", h.entity);\n', ""),
    ("the renderer trusts the id", "client/StaticLineCableRenderer.java", "instanceof LivingEntity l && h.player.equals(l.getUUID()) ? l : null", "instanceof LivingEntity l ? l : null"),
    ("lights read unloaded", "parachute/StaticLineHooks.java", "\t\t\tif (!level.isLoaded(lp)) {\n\t\t\t\tcontinue;\n\t\t\t}\n", ""),
    ("the run's green not or-ed with redstone", "parachute/JumpLightBlock.java",
     "VS2ReflectionHelper.isLiveMinecraftLevel(level)) {\n\t\t\treturn;\n\t\t}\n\t\tboolean on = level.hasNeighborSignal(pos) || JumpLightAuto.on(level, pos);",
     "VS2ReflectionHelper.isLiveMinecraftLevel(level)) {\n\t\t\treturn;\n\t\t}\n\t\tboolean on = level.hasNeighborSignal(pos);"),
    ("hooked in the air after a reload: no opening", "parachute/NpcJumpRules.java", "return cableThere && nearCable ? RESUME_HOOK : RESUME_OPEN;",
     "return cableThere && nearCable ? RESUME_HOOK : RESUME_NONE;"),
    ("riding NPC stays hooked", "parachute/NpcJumpRules.java", "if (!packWorn || riding) {\n\t\t\treturn UNHOOK;", "if (!packWorn) {\n\t\t\treturn UNHOOK;"),
    ("no ship grace", "parachute/NpcJumpRules.java", "SHIP_GRACE = 5;", "SHIP_GRACE = 0;"),
    ("the ship's speed per tick taken as per second", "parachute/NpcJumpRules.java", "perSecond / TICKS_PER_SECOND", "perSecond"),
    ("a red light hides a green one", "parachute/StaticLineMath.java", "return green || sofar == LIGHT_GREEN ? LIGHT_GREEN : LIGHT_RED;", "return green ? LIGHT_GREEN : LIGHT_RED;"),
    ("a dead NPC lands", "parachute/ParachuteEntity.java", "\t\tif (!mob.isAlive() || mob.isRemoved()) {\n", "\t\tif (false) {\n"),
    ("a refused seat leaves a canopy", "parachute/NpcParachutes.java", "\t\t\tchute.discard();\n", ""),
    ("refresh not or-ed with the run's green", "parachute/JumpLightBlock.java",
     "\t\tBlockState state = level.getBlockState(pos);\n\t\tif (!(state.getBlock() instanceof JumpLightBlock)) {\n\t\t\treturn;\n\t\t}\n\t\tboolean on = level.hasNeighborSignal(pos) || JumpLightAuto.on(level, pos);",
     "\t\tBlockState state = level.getBlockState(pos);\n\t\tif (!(state.getBlock() instanceof JumpLightBlock)) {\n\t\t\treturn;\n\t\t}\n\t\tboolean on = level.hasNeighborSignal(pos);"),
    ("read back just out of the door never arms", "parachute/NpcJumpRules.java", "return resumedInAir ? Double.POSITIVE_INFINITY : 0.0;", "return 0.0;"),
    ("the in-air reload not marked", "parachute/NpcParachutes.java", "\t\t\t\tref.resumedInAir = !mob.onGround();\n", ""),
    ("a refused seat tried every tick", "parachute/NpcParachutes.java", "act == NpcJumpRules.OPEN && level.getGameTime() >= f.nextPull", "act == NpcJumpRules.OPEN"),
    ("refresh reads an unloaded neighbour", "parachute/JumpLightBlock.java", "\t\t\tif (!level.isLoaded(pos.relative(d))) {\n\t\t\t\treturn;", "\t\t\tif (false) {\n\t\t\t\treturn;"),
    ("the join event on any side", "parachute/NpcParachutes.java", "if (!(e.getLevel() instanceof ServerLevel level) || e.getEntity() instanceof Player || !(e.getEntity() instanceof LivingEntity mob)\n\t\t\t\t|| !mob.getPersistentData().contains(TAG)) {",
     "ServerLevel level = (ServerLevel) e.getLevel();\n\t\tif (e.getEntity() instanceof Player || !(e.getEntity() instanceof LivingEntity mob)\n\t\t\t\t|| !mob.getPersistentData().contains(TAG)) {"),
    ("the death event on any side", "parachute/NpcParachutes.java", "if (!(mob.level() instanceof ServerLevel level) || mob instanceof Player) {", "ServerLevel level = (ServerLevel) mob.level();\n\t\tif (mob instanceof Player) {"),
    ("pull keeps the saved phase", "parachute/NpcParachutes.java", "\t\tforget(mob.getServer(), mob.getUUID());          // off his cable too, if he was still hooked (Fable code r1 #4)\n\t\tclearTag(mob);\n",
     "\t\tforget(mob.getServer(), mob.getUUID());          // off his cable too, if he was still hooked (Fable code r1 #4)\n"),
    ("pull leaves the cable's hook", "parachute/NpcParachutes.java", "\t\tforget(mob.getServer(), mob.getUUID());          // off his cable too", "\t\tARMED.remove(mob.getUUID());          // off his cable too"),
    ("hook takes a rider", "parachute/NpcParachutes.java", "|| !mob.isAlive() || mob.isRemoved() || mob.isPassenger() || !ParachutePacks.worn(mob)", "|| !mob.isAlive() || mob.isRemoved() || !ParachutePacks.worn(mob)"),
    ("no deck probe", "parachute/ParachuteEntity.java", "onGroundProbe() || deckBelow() || stillMoves", "onGroundProbe() || stillMoves"),
    ("mobFlown when not flying", "parachute/ParachuteEntity.java", " && state() == FLYING && mobRider() != null;", " && mobRider() != null;"),
    ("putting a run out drops another run's light", "parachute/JumpLightBook.java", "lit.computeIfPresent(l, (k, n) -> n > 1 ? n - 1 : null);", "lit.remove(l);"),
    ("a run lit again keeps its old lights", "parachute/JumpLightBook.java", "Set<String> changed = new HashSet<>(putOut(cable));", "Set<String> changed = new HashSet<>();"),
    ("a refused seat not tried again", "parachute/NpcParachutes.java", "\t\t\t\tARMED.put(mob.getUUID(), f);", "\t\t\t\tclearTag(mob);"),
    ("the speed taken whenever", "parachute/NpcJumpRules.java", "return ticksOffShip >= 0 && ticksOffShip <= EXIT_WINDOW;", "return true;"),
    ("opens in the cabin after a reload", "parachute/NpcJumpRules.java", "return cableThere && nearCable ? RESUME_HOOK : RESUME_OPEN;", "return RESUME_OPEN;"),
    ("no self-heal of a stale green", "parachute/StaticLineHooks.java", "\t\t\t\t\t\tJumpLightBlock.refresh(level, m.immutable());", ""),
    ("the deck probe ignores the sink", "parachute/ParachuteEntity.java", "double reach = 0.5 + GROUND_PROBE + Math.max(0.0, sink0);", "double reach = 0.5 + GROUND_PROBE;"),
]


def all_checks(S):
    res = run_harness(S)
    res.update(source_checks(S))
    return res


def main():
    S = {rel: rd(rel) for rel in FILES}
    missing = [rel for rel in FILES if not S[rel]]
    res = all_checks(S)
    if missing:
        res["A0 the PC-7 files exist (" + ", ".join(missing) + ")"] = False
    if not QUICK and "--root" not in ARGS:
        for t in ("test_parachute.py", "test_t5_static_line.py", "test_static_line_freefall.py"):
            r = subprocess.run([sys.executable, str(ROOT / "tools/ai" / t)], capture_output=True, text=True, timeout=1800)
            last = (r.stdout.strip().splitlines() or ["?"])[-1]
            res[f"A9 {t} unchanged passes ({last})"] = r.returncode == 0
    if not missing:
        caught = []
        for name, rel, old, new in MUTANTS:
            if S[rel].count(old) != 1:
                res[f"A10 mutant anchor unique: {name} ({S[rel].count(old)})"] = False
                continue
            m = dict(S)
            m[rel] = S[rel].replace(old, new)
            caught.append(not all(all_checks(m).values()))
            if not caught[-1]:
                print("  mutant missed:", name)
        res[f"A10 mutants caught {sum(caught)}/{len(MUTANTS)}"] = len(caught) == len(MUTANTS) and all(caught)
    if MC is not None:
        r = subprocess.run(["bash", str(MC / "pc7compile.sh"), str(ROOT), str(MC / "out-test")], capture_output=True, text=True, timeout=1200)
        res["A11a compiles against MC 1.20.1 (official names) + Forge 47.2.0 (TK-017)"] = "javac exit 0" in r.stdout and " error" not in r.stdout
        print("  " + "\n  ".join(r.stdout.strip().splitlines()[-3:]))
    bad = [k for k, v in res.items() if not v]
    for k, v in res.items():
        print(("ok   " if v else "FAIL ") + k)
    print(f"{len(res) - len(bad)}/{len(res)} passed")
    sys.exit(1 if bad else 0)


if __name__ == "__main__":
    main()
