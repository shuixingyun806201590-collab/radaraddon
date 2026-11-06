#!/usr/bin/env python3
"""LANCE-1 CBC light lance - offline tests (no Gradle/MC in the container).

The real pure classes (LanceTuning / LanceCore / LanceLayout / LanceRayMath / BeamWeatherMath / LanceStage / LancePhase)
are compiled with javac and driven by a harness:
  1 stage progression + colours      2 radiator stretch (same ratio to max stage and to overload)
  3 cooling formula                  4 overload cannot stop, 5 s self-destruct, ignores power
  5 weather 100/75/50, clear when not raining here
  6 FE gate (no power: no charge, abort after 1 s; power cut while firing stops; charge cost)
  7 module chain, model length, muzzle exit       8 ray truncated at the first unloaded chunk
  9 broadcast radius (distance to the beam segment)
 10 mutations of the production source that the harness must catch
 11 source / resource checks (mixin CNF + no cancel, destruction queue, no projectile pin/discard, VsPhysics,
    isLiveMinecraftLevel, own channel, new ids only, sounds = art hand-off converted to mono, sound timing, art copied as-is)
Run: python tools/ai/test_light_lance.py
"""
import json
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from test_munition_terrain import java_tools  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
RES = ROOT / "src/main/resources"
L = "cannon/lance/"
PURE = {
    L + "LanceTuning.java", L + "LanceCore.java", L + "LanceStep.java", L + "LanceLayout.java",
    L + "LanceRayMath.java", L + "LanceStage.java", L + "LancePhase.java", L + "LanceModuleKind.java",
    "beam/BeamWeatherMath.java", L + "LanceBurn.java",
}
BASE = "34db07f1"   # integrate-20261014 head this branch started from
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


HARNESS = r"""
package com.yourname.radaraddon.cannon.lance;
import com.yourname.radaraddon.beam.BeamWeatherMath;
import java.util.*;
public class LanceHarness {
    static int fails = 0;
    static void ok(boolean c, String m) { if (!c) { fails++; System.out.println("FAIL " + m); } }
    static final class Bank implements LanceCore.Energy { long fe; long taken; Bank(long fe){this.fe=fe;}
        public boolean take(long a){ if (a > fe) return false; fe -= a; taken += a; return true; } }
    static final long INF = Long.MAX_VALUE / 4;

    /** Hold the trigger until the beam starts; return ticks spent charging. */
    static int chargeUp(LanceCore c, int r, Bank b) {
        int n = 0; LanceStep s;
        do { s = c.tick(true, r, b); n++; } while (!s.fired && n < 1000);
        return n;
    }

    public static void main(String[] a) {
        // ---------- 1 stages + colours (1 radiator)
        LanceCore c = new LanceCore(); Bank b = new Bank(INF);
        int ch = chargeUp(c, 1, b);
        ok(ch == LanceTuning.CHARGE_TICKS, "charge takes 70 ticks (3.5 s), got " + ch);
        ok(c.phase() == LancePhase.FIRING && c.stage() == LanceStage.RED, "beam starts red");
        Map<LanceStage, Integer> first = new EnumMap<>(LanceStage.class);
        int t = 0; LanceStep s = null;
        while (c.phase() != LancePhase.DESTROYED && t < 2000) {
            s = c.tick(true, 1, b); t++;
            if (s.beamOn) first.putIfAbsent(s.stage, c.fireTicks());
        }
        ok(first.get(LanceStage.RED) != null && first.get(LanceStage.YELLOW) != null && first.get(LanceStage.WHITE) != null
                && first.get(LanceStage.BLUE) != null, "all four colours appear " + first);
        ok(first.get(LanceStage.YELLOW) - 1 == 80 && first.get(LanceStage.WHITE) - 1 == 160 && first.get(LanceStage.BLUE) - 1 == 240,
                "red 0-4 s, yellow 4-8 s, white 8-12 s, blue from 12 s " + first);
        ok(LanceStage.RED.shell != LanceStage.YELLOW.shell && LanceStage.WHITE.shell != LanceStage.BLUE.shell
                && (LanceStage.BLUE.shell & 0xFF) > ((LanceStage.BLUE.shell >> 16) & 0xFF), "colours red/yellow/white/pale blue");
        ok(LanceStage.RED.index < LanceStage.YELLOW.index && LanceStage.WHITE.index < LanceStage.BLUE.index, "stage order");
        for (int st = 1; st < 4; st++) {
            ok(LanceTuning.ENTITY_DPS[st] < LanceTuning.ENTITY_DPS[st + 1], "entity dps rises with stage " + st);
            ok(LanceTuning.BLOCK_DPS[st] < LanceTuning.BLOCK_DPS[st + 1], "block dose rises with stage " + st);
        }
        ok(LanceTuning.BLOCK_DPS[4] == Arrays.stream(LanceTuning.BLOCK_DPS).max().getAsDouble(), "blue has the highest block damage");
        ok(LanceTuning.ENTITY_DPS[1] == 30.0 && LanceTuning.ENTITY_DPS[4] == 240.0,
           "user 11-06: lance entity damage x5 (30/60/120/240 HP/s in clear weather)");
        ok(Math.abs(LanceTuning.BLOCK_DPS[1] - 350.0) < 1e-6 && Math.abs(LanceTuning.BLOCK_DPS[4] - 200.0 * 5 * 7 / 1.5) < 1e-6
                && Math.abs(LanceTuning.BLOCK_DPS[2] / LanceTuning.BLOCK_DPS[1] - 35.0 / 15.0) < 1e-9,
           "user 11-06: red burns one layer of locometal in 1.5 s, not 7 s at x5 -> blocks x5x7/1.5 (350/817/1867/4667 per s), same stage ratios");
        ok(LanceTuning.blockDosePerHit(1, 0.5) >= 1.0, "red dose in a thunderstorm still reaches the 1-point damageCell floor");
        { // 11-06 reassembly must not skip cooling: what is owed carries to a fresh core
            LanceCore ra = new LanceCore(); Bank fe = new Bank(1L << 40);
            while (ra.phase() != LancePhase.FIRING) ra.tick(true, 1, fe);
            for (int i = 0; i < 100; i++) ra.tick(true, 1, fe);
            int owedFiring = ra.pendingCool();
            ra.tick(false, 1, fe);
            ok(ra.phase() == LancePhase.COOLING && owedFiring > 0 && Math.abs(ra.coolLeft() - owedFiring) <= 2, "reassembly: a firing lance already owes the cooling stopping would cost (" + owedFiring + " vs " + ra.coolLeft() + ")");
            for (int i = 0; i < 30; i++) ra.tick(false, 1, fe);
            int owed = ra.pendingCool();
            LanceCore rb = new LanceCore();
            rb.resumeCooling(owed, ra.coolLeft() + 30, ra.heat());
            ok(rb.phase() == LancePhase.COOLING && rb.coolLeft() == owed && !rb.tick(true, 1, fe).chargeStarted, "reassembly: a fresh core resumes the owed cooling and cannot charge");
            LanceCore idle = new LanceCore(); idle.resumeCooling(0, 0, 0);
            ok(idle.phase() == LancePhase.IDLE && idle.pendingCool() == 0, "reassembly: nothing owed, nothing changes");
        }
        { // 11-06 moving target: the burn follows the beam (LanceBurn)
            double hd = 100;
            LanceBurn still = new LanceBurn(); double sb = 0;
            for (int i = 0; i < 6; i++) sb += still.dose(7, 5, 5, 5, 0, 0, 1, 100 + 5 * i, hd);
            ok(LanceTuning.BLOCK_PERIOD == 1 && LanceBurn.SLIDE >= 3 && LanceBurn.CARRY_HITS * LanceTuning.BLOCK_PERIOD == 30,
               "burn: every tick, 3-block slides, carry 1.5 s (user 11-06: moving hulls still too hard)");
            ok(sb == 600, "burn: a still target gets exactly one hit's dose per hit (1.5 s calibration kept): " + sb);
            LanceBurn slide = new LanceBurn(); double last = 0, top = 0;
            for (int i = 0; i < 60; i++) { last = slide.dose(7, 5 + i, 5, 5, 0, 0, 1, 100 + i, hd); top = Math.max(top, last); }
            ok(top == hd * (1 + LanceBurn.CARRY_HITS) && last == top, "burn: a beam sliding across a moving hull carries its burn, capped at 1+CARRY_HITS hits: " + top);
            LanceBurn deep = new LanceBurn(); deep.dose(7, 5, 5, 5, 0, 0, 1, 100, hd); deep.dose(7, 5, 5, 5, 0, 0, 1, 105, hd);
            ok(deep.dose(7, 5, 5, 6, 0, 0, 1, 110, hd) == hd, "burn: the next layer behind (deeper along the beam) starts fresh, no chain through the hull");
            LanceBurn gap = new LanceBurn(); gap.dose(7, 5, 5, 5, 0, 0, 1, 100, hd);
            ok(gap.dose(7, 6, 5, 5, 0, 0, 1, 100 + LanceBurn.GAP + 1, hd) == hd, "burn: lost after a gap without hits");
            LanceBurn other = new LanceBurn(); other.dose(7, 5, 5, 5, 0, 0, 1, 100, hd);
            ok(other.dose(8, 6, 5, 5, 0, 0, 1, 105, hd) == hd, "burn: another ship starts fresh");
            LanceBurn jump = new LanceBurn(); jump.dose(7, 5, 5, 5, 0, 0, 1, 100, hd);
            ok(jump.dose(7, 5 + LanceBurn.SLIDE + 1, 5, 5, 0, 0, 1, 105, hd) == hd, "burn: a jump past SLIDE starts fresh");
        }

        // ---------- 4 overload: cannot stop, 5 s, ignores power
        ok(t == 240 + LanceTuning.OVERLOAD_TICKS + 1 || t == 240 + LanceTuning.OVERLOAD_TICKS, "explodes 5 s after blue, t=" + t);
        ok(s != null && s.exploded, "destroyed step reports explosion");
        LanceCore o = new LanceCore(); Bank ob = new Bank(INF); chargeUp(o, 1, ob);
        while (o.phase() != LancePhase.OVERLOAD) o.tick(true, 1, ob);
        Bank empty = new Bank(0); int k = 0; boolean boom = false;
        while (k < 200 && !boom) { LanceStep x = o.tick(false, 1, empty); boom = x.exploded; k++;
            if (!boom) ok(x.beamOn && x.stage == LanceStage.BLUE, "overload keeps firing after release/without power at " + k); }
        ok(boom && k == LanceTuning.OVERLOAD_TICKS - 1, "self-destruct after OVERLOAD_TICKS even released + no power, k=" + k);
        ok(o.tick(true, 1, ob).phase == LancePhase.DESTROYED, "destroyed is final");

        // ---------- 2 radiator stretch
        for (int r : new int[]{1, 2, 4, 8}) {
            double kx = LanceTuning.stretch(r);
            ok(Math.abs(kx - (1 + 0.5 * (r - 1))) < 1e-9, "stretch(" + r + ")");
            ok(LanceTuning.stageStart(4, r) == Math.round(240 * kx), "overload start scales r=" + r);
            ok(LanceTuning.stageStart(2, r) == Math.round(80 * kx) && LanceTuning.stageStart(3, r) == Math.round(160 * kx), "stages scale r=" + r);
            double ratio = LanceTuning.stageStart(4, r) / (double) LanceTuning.stageStart(4, 1);
            double ratio2 = LanceTuning.stageStart(3, r) / (double) LanceTuning.stageStart(3, 1);
            ok(Math.abs(ratio - ratio2) < 0.02, "max-damage stage and overload stretch by the same ratio r=" + r);
        }
        ok(LanceTuning.stageStart(4, 4) > LanceTuning.stageStart(4, 2), "more radiators = later overload");
        ok(LanceTuning.stretch(16) == LanceTuning.stretch(40), "stretch capped at 16 radiators");
        LanceCore c4 = new LanceCore(); Bank b4 = new Bank(INF); chargeUp(c4, 4, b4);
        int f4 = 0; while (c4.phase() == LancePhase.FIRING) { c4.tick(true, 4, b4); f4++; }
        ok(f4 == LanceTuning.stageStart(4, 4) + 1, "4 radiators reach overload at 30 s: " + f4);

        // ---------- 3 cooling
        ok(LanceTuning.coolTicks(10, 1) == LanceTuning.MIN_COOL_TICKS, "short burst cools the 2 s minimum");
        ok(LanceTuning.coolTicks(79, 1) == 40 && LanceTuning.coolTicks(150, 2) == 113 && LanceTuning.coolTicks(200, 3) == 200, "cool = fire ticks x stage factor");
        ok(LanceTuning.coolTicks(150, 2) > LanceTuning.coolTicks(150, 1) && LanceTuning.coolTicks(200, 3) > LanceTuning.coolTicks(200, 2), "later stage cools longer");
        LanceCore cc = new LanceCore(); Bank cb = new Bank(INF); chargeUp(cc, 1, cb);
        for (int i = 0; i < 170; i++) cc.tick(true, 1, cb);              // into white
        LanceStep stop = cc.tick(false, 1, cb);
        ok(stop.stopped && stop.stopStage == 3 && cc.phase() == LancePhase.COOLING, "release in white -> cooling");
        int need = cc.coolTotal();
        ok(need == LanceTuning.coolTicks(170, 3), "cooling uses fired ticks and stage: " + need);
        double h0 = cc.heat(); int waited = 0; boolean refired = false;
        while (cc.phase() == LancePhase.COOLING) { LanceStep x = cc.tick(true, 1, cb); waited++; refired |= x.chargeStarted; }
        ok(!refired && waited == need, "trigger ignored while cooling, waited " + waited);
        ok(h0 > 0.6 && cc.heat() == 0.0, "heat fades to 0 over the cooldown");
        ok(cc.tick(true, 1, cb).chargeStarted, "can charge again once cool");

        // ---------- 6 FE gate
        LanceCore fe = new LanceCore(); Bank none = new Bank(0); int n = 0; LanceStep fs = null;
        do { fs = fe.tick(true, 1, none); n++; } while (!fs.aborted && n < 100);
        ok(fs.aborted && fs.noPower && n == LanceTuning.NO_POWER_ABORT_TICKS && fe.phase() == LancePhase.IDLE, "no FE: charge aborts after 1 s, n=" + n);
        ok(fe.chargeTicks() == 0, "no FE: no charge progress");
        Bank exact = new Bank(LanceTuning.chargeFePerTick() * LanceTuning.CHARGE_TICKS);
        LanceCore fe2 = new LanceCore(); int cn = chargeUp(fe2, 1, exact);
        ok(cn == 70 && exact.taken == 35_000L && LanceTuning.CHARGE_FE == 35_000L, "charge draws 35 kFE (500 FE/t, user 11-06): " + exact.taken);
        LanceStep cut = fe2.tick(true, 1, exact);
        ok(cut.stopped && cut.noPower && fe2.phase() == LancePhase.COOLING, "power cut while firing (not overload) stops the beam");
        Bank partial = new Bank(LanceTuning.chargeFePerTick() * 30);
        LanceCore fe3 = new LanceCore(); int m3 = 0; LanceStep z;
        do { z = fe3.tick(true, 1, partial); m3++; } while (!z.aborted && m3 < 200);
        ok(z.aborted && m3 == 30 + LanceTuning.NO_POWER_ABORT_TICKS, "battery runs out mid-charge -> abort after 1 s");
        LanceCore rel = new LanceCore(); Bank rb = new Bank(INF); rel.tick(true, 1, rb); LanceStep r2 = rel.tick(false, 1, rb);
        ok(r2.aborted && rel.phase() == LancePhase.IDLE, "releasing during charge aborts (no beam, no cooldown)");
        for (int st = 1; st <= 4; st++) ok(LanceTuning.fireFePerTick(st) == 500L, "fire 500 FE/t = 10 000 FE/s (user 11-06) stage " + st);
        ok(LanceTuning.MAX_RECEIVE_FE >= 500 && LanceTuning.BUFFER_FE >= LanceTuning.CHARGE_FE + 500L * 20 * 10, "buffer: a full charge + 10 s of beam; input >= 500 FE/t");
        LanceCore fb = new LanceCore(); Bank fbb = new Bank(INF); chargeUp(fb, 1, fbb); long before = fbb.taken;
        for (int i = 0; i < 20; i++) fb.tick(true, 1, fbb);
        ok(fbb.taken - before == 10_000L, "one second of beam costs 10 000 FE: " + (fbb.taken - before));

        // ---------- 5 weather
        ok(BeamWeatherMath.factor(false, false) == 1.0, "clear 100%");
        ok(BeamWeatherMath.factor(true, false) == 0.75, "rain 75%");
        ok(BeamWeatherMath.factor(true, true) == 0.5, "thunder 50%");
        ok(BeamWeatherMath.factor(false, true) == 1.0, "thunderstorm but no rain here (desert/snow) = clear");
        ok(Math.abs(LanceTuning.entityDamagePerHit(3, 0.5) - LanceTuning.entityDamagePerHit(3, 1.0) * 0.5) < 1e-9, "weather scales entity damage");
        ok(Math.abs(LanceTuning.blockDosePerHit(4, 0.75) - LanceTuning.blockDosePerHit(4, 1.0) * 0.75) < 1e-9, "weather scales block dose");

        // ---------- 7 layout
        LanceModuleKind R = LanceModuleKind.RECEIVER, C = LanceModuleKind.RADIATOR, G = LanceModuleKind.GUIDE, M = LanceModuleKind.MUZZLE;
        LanceLayout l11 = LanceLayout.of(Arrays.asList(R, C, G, M));
        ok(l11.valid && l11.radiators == 1 && l11.guides == 1 && l11.muzzleIndex == 3, "default 1+1");
        ok(LanceLayout.modelLength(1, 1) == 5.25 && LanceLayout.modelLength(4, 1) == 8.25 && LanceLayout.modelLength(8, 1) == 12.25
                && LanceLayout.modelLength(2, 0) == 5.25 && LanceLayout.modelLength(2, 3) == 8.25, "lengths match modular_layout.json examples");
        ok(Math.abs(l11.muzzleExitDistance() - 3.55) < 1e-9, "muzzle exit 3.55 blocks ahead of the receiver centre");
        LanceLayout l40 = LanceLayout.of(Arrays.asList(R, C, C, C, C, M));
        ok(l40.valid && l40.radiators == 4 && l40.guides == 0 && l40.muzzleIndex == 5, "4 radiators, no guide");
        ok(LanceLayout.of(Arrays.asList(R, C, G, C, M)).valid, "radiators and guides may mix");
        ok(!LanceLayout.of(Arrays.asList(R, G, M)).valid, "needs at least one radiator");
        ok(!LanceLayout.of(Arrays.asList(R, C, null, M)).valid, "foreign block (CBC barrel) in the chain is invalid");
        ok(!LanceLayout.of(Arrays.asList(R, C, G)).valid, "needs a muzzle");
        ok(!LanceLayout.of(Arrays.asList(R, C, M, G)).valid, "muzzle must be last");
        ok(!LanceLayout.of(Arrays.asList(C, C, M)).valid, "starts at the receiver");
        ok(LanceLayout.radiatorIndex(Arrays.asList(R, C, G, C, M), 1) == 3, "radiator index walk");

        // ---------- 8 ray: loaded chunks only
        LanceRayMath.ChunkTest all = (cx, cz) -> true;
        ok(LanceRayMath.loadedLength(8, 8, 1, 0, 384, all) == 384, "all loaded: full range");
        LanceRayMath.ChunkTest upTo5 = (cx, cz) -> cx <= 5;
        ok(Math.abs(LanceRayMath.loadedLength(8, 8, 1, 0, 384, upTo5) - (96 - 8)) < 1e-9, "stops at the edge of chunk 6 (x=96)");
        ok(LanceRayMath.loadedLength(8, 8, -1, 0, 384, (cx, cz) -> cx >= 0) == 8, "negative direction edge");
        ok(LanceRayMath.loadedLength(8, 8, 1, 0, 384, (cx, cz) -> false) == 0, "unloaded start: nothing");
        double s2 = Math.sqrt(0.5);
        double dl = LanceRayMath.loadedLength(1, 1, s2, s2, 384, (cx, cz) -> cx < 3 && cz < 3);
        ok(Math.abs(dl - (48 - 1) / s2) < 1e-6, "diagonal stops at chunk 3 boundary: " + dl);
        ok(LanceRayMath.loadedLength(8, 8, 0, 0, 50, all) == 50, "vertical beam: one column");
        ok(LanceRayMath.loadedLength(8, 8, 0.6, 0.0, 300, upTo5) > 0 && LanceRayMath.loadedLength(8, 8, 0.6, 0.0, 300, upTo5) < 300, "steep beam truncated in 3D length");

        // ---------- 9 broadcast
        ok(LanceRayMath.inBroadcast(0, 600, 0, 0, 0, 380), "player 220 from the beam end hears/sees it");
        ok(!LanceRayMath.inBroadcast(0, 900, 0, 0, 0, 380), "player 520 past the end: no");
        ok(LanceRayMath.inBroadcast(500, 200, 0, 0, 0, 380), "500 to the side of the middle: yes");
        ok(!LanceRayMath.inBroadcast(-600, -10, 0, 0, 0, 380), "600 behind: no");
        double[] up = LanceRayMath.upOf(0, 0, -1);
        ok(Math.abs(up[1] - 1) < 1e-9, "up vector for a level beam is world up");
        double[] up2 = LanceRayMath.upOf(0, 1, 0);
        ok(Math.abs(up2[0] * 0 + up2[1] * 1 + up2[2] * 0) < 1e-9, "vertical beam gets a perpendicular up");

        System.out.println(fails == 0 ? "HARNESS OK" : ("HARNESS FAILS " + fails));
        System.exit(fails == 0 ? 0 : 1);
    }
}
"""


def run_harness(sources, label):
    javac, java = java_tools()
    with tempfile.TemporaryDirectory(prefix="lance-") as d:
        work = Path(d)
        srcs = []
        for rel, text in sources.items():
            p = work / "src" / "com/yourname/radaraddon" / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text, encoding="utf-8")
            srcs.append(str(p))
        h = work / "src/com/yourname/radaraddon/cannon/lance/LanceHarness.java"
        h.write_text(HARNESS, encoding="utf-8")
        srcs.append(str(h))
        out = work / "out"
        cp = subprocess.run([javac, "-nowarn", "-d", str(out)] + srcs, capture_output=True, text=True)
        if cp.returncode != 0:
            return False, "javac: " + cp.stderr[-1500:]
        rp = subprocess.run([java, "-cp", str(out), "com.yourname.radaraddon.cannon.lance.LanceHarness"],
                            capture_output=True, text=True, timeout=120)
        return rp.returncode == 0, rp.stdout[-3000:] + rp.stderr[-1000:]


def main():
    src = {k: (J / k).read_text(encoding="utf-8") for k in PURE}
    ok, out = run_harness(src, "production")
    print(out.strip().splitlines()[-1] if out.strip() else out)
    check(ok, "harness on production classes\n" + out)

    # ---------- 10 mutations (each must make the harness fail)
    MUT = [
        (L + "LanceTuning.java", "1.0 + STRETCH_PER_RADIATOR * (r - 1)", "1.0", "radiators no longer stretch"),
        (L + "LanceTuning.java", "Math.round(STAGE_TICKS * s * stretch(radiators))", "Math.round(STAGE_TICKS * s * (s == 3 ? stretch(radiators) : 1.0))", "overload not stretched like max stage"),
        (L + "LanceCore.java", "if (overloadTicks >= LanceTuning.OVERLOAD_TICKS) {", "if (overloadTicks >= LanceTuning.OVERLOAD_TICKS * 2) {", "late self-destruct"),
        (L + "LanceCore.java", "            case OVERLOAD:\n                // 不能停火", "            case OVERLOAD:\n                if (!trigger) { stop(out); break; }\n                // 不能停火", "overload stoppable"),
        (L + "LanceCore.java", "energy.take(LanceTuning.fireFePerTick(4));\n                overloadTicks++;", "if (!energy.take(LanceTuning.fireFePerTick(4))) { stop(out); break; }\n                overloadTicks++;", "overload stops without power"),
        (L + "LanceCore.java", "        if (energy.take(LanceTuning.chargeFePerTick())) {", "        if (true) { energy.take(LanceTuning.chargeFePerTick());", "charge without power"),
        (L + "LanceCore.java", "            case COOLING:\n                if (--coolLeft <= 0) {", "            case COOLING:\n                if (trigger || --coolLeft <= 0) {", "trigger skips cooling"),
        (L + "LanceTuning.java", "Math.ceil(Math.max(0, fireTicks) * COOL_PER_FIRE_TICK[s])", "Math.ceil(Math.max(0, fireTicks) * 0.5)", "cooling ignores stage"),
        ("beam/BeamWeatherMath.java", "return thundering ? THUNDER : RAIN;", "return thundering ? RAIN : THUNDER;", "weather swapped"),
        ("beam/BeamWeatherMath.java", "if (!rainingHere) return CLEAR;", "if (!rainingHere && !thundering) return CLEAR;", "thunder without local rain"),
        (L + "LanceLayout.java", "if (r < 1) return invalid(\"no_radiator\");", "", "no radiator accepted"),
        (L + "LanceLayout.java", "return 3.25 + radiators + guides;", "return 3.25 + radiators;", "guides not counted"),
        (L + "LanceRayMath.java", "if (!test.loaded(cx, cz)) return Math.max(0.0, t);", "", "unloaded chunks treated as air"),
        (L + "LanceRayMath.java", "return horizontalDistanceToSegment(px, pz, ax, az, bx, bz) <= LanceTuning.BROADCAST_RADIUS;",
         "return Math.hypot(px - ax, pz - az) <= LanceTuning.BROADCAST_RADIUS;", "broadcast only around the gun"),
        (L + "LanceTuning.java", "public static final int CHARGE_TICKS = 70;", "public static final int CHARGE_TICKS = 40;", "charge not 3.5 s"),
        (L + "LanceBurn.java", "double carry = Math.min(onCell, CARRY_HITS * hitDose);", "double carry = 0;", "burn does not follow a moving target"),
        (L + "LanceCore.java", "        if (left <= 0 || phase != LancePhase.IDLE) return;\n        phase = LancePhase.COOLING;", "        if (true) return;\n        phase = LancePhase.COOLING;", "reassembly skips cooling"),
        (L + "LanceBurn.java", "&& !deeper(ox, oy, oz, dx, dy, dz)", "", "burn chains through the hull"),
        (L + "LanceBurn.java", "double carry = Math.min(onCell, CARRY_HITS * hitDose);", "double carry = onCell;", "burn carry uncapped"),
    ]
    for rel, old, new, why in MUT:
        text = src[rel]
        if text.count(old) != 1:
            check(False, f"mutation anchor missing ({why}): {old[:60]}")
            continue
        m = dict(src)
        m[rel] = text.replace(old, new)
        ok, _ = run_harness(m, why)
        check(not ok, f"mutation survived: {why}")

    # ---------- 11 source / resource checks
    def read(rel):
        return (J / rel).read_text(encoding="utf-8")

    mixin = read("mixin/cbc/MixinMountedBigCannonLance.java")
    code = re.sub(r"/\*.*?\*/|//[^\n]*", "", mixin, flags=re.S)
    check("import com.yourname" not in code and re.search(r"\bLance(CbcBridge|Server)\b(?!\")", code.replace('"com.yourname.radaraddon.cannon.lance.LanceCbcBridge"', "")) is None,
          "mixin does not hard-reference radaraddon classes (CNF)")
    check("cancellable" not in code and ".cancel()" not in code, "mixin never cancels CBC methods (push/pop pairing of MixinMountedBigCannonFire)")
    check('"com.yourname.radaraddon.cannon.lance.LanceCbcBridge"' in mixin, "mixin reflects the bridge")
    mj = json.loads((RES / "mixins.radaraddon.json").read_text(encoding="utf-8"))
    allm = sum((mj.get(k) or [] for k in ("mixins", "client", "server")), [])
    check("cbc.MixinMountedBigCannonLance" in allm, "mixin registered")

    srv = read(L + "LanceServer.java")
    scode = re.sub(r"/\*.*?\*/|//[^\n]*", "", srv, flags=re.S)
    check("WeaponDestructionService.damageCell(" in scode and "destroyBlock" not in scode and "removeBlock" not in scode
          and "setBlockAndUpdate" not in scode, "blocks go through the destruction queue only")
    check("WeaponDestruction.withEntityDamage(" in scode, "self-destruct uses the project blast path")
    check(re.search(r"\b(proj|projectile|shell|torpedo)\w*\.(discard|kill|setPos|moveTo)", scode, re.I) is None
          and "AbstractBigCannonProjectile" not in scode and "AbstractAutocannonProjectile" not in scode,
          "no CBC/TAOV projectile pin/discard")
    check(".discard()" in scode and scode.count(".discard()") == scode.count("poce.discard()"), "only the lance's own contraption is discarded")
    check("isLiveMinecraftLevel(sl)" in scode, "FakeLevel guard first (server)")
    check("VsPhysics.pointToWorld" in scode and "VsPhysics.shipAt" in scode and "VSGameUtils" not in scode, "ship pose via VsPhysics")
    check("getChunkNow(" in scode and "getChunk(" not in scode.replace("getChunkNow(", "") and "getChunkAt(" not in scode,
          "ray reads loaded chunks only")
    check("WorldShipRayClip.clipWorld(" in scode and "WorldShipRayClip.clipShips(" in scode, "terrain + ships via WorldShipRayClip (TK-015 rule 2)")
    check("LanceRayMath.inBroadcast(" in scode and "PacketDistributor.PLAYER" in scode and "TRACKING_ENTITY" not in scode
          and "TRACKING_CHUNK" not in scode, "broadcast by distance to the beam, not by tracking")
    check("BeamWeather.factor(" in scode, "weather applied")
    check("LanceEnergyAttach.energyOf(" in scode, "power drawn next to the mount")
    att = re.sub(r"/\*.*?\*/|//[^\n]*", "", read(L + "LanceEnergyAttach.java"), flags=re.S)
    reg = re.sub(r"/\*.*?\*/|//[^\n]*", "", read(L + "LanceRegistry.java"), flags=re.S)
    check("AttachCapabilitiesEvent" not in att and "addCapability" not in att and "LanceEnergyAttach.class" not in reg
          and not (J / L / "LanceEnergyProvider.java").exists(),
          "user 11-06: the CBC mount is not turned into an FE container (no capability attached to it)")
    check("extractEnergy(" in att and "WeakHashMap" in att, "lance pulls from blocks next to the mount into its own unsaved buffer")
    cli = read(L + "client/LanceClientBeams.java")
    check("isLiveMinecraftLevel(mc.level)" in cli and "BeamColumnRenderer.begin()" in cli and "Tesselator" not in re.sub(r"/\*.*?\*/|//[^\n]*", "", cli, flags=re.S),
          "client: FakeLevel guard + own buffer")
    smk = (J / L / "LanceSmokeMath.java").read_text(encoding="utf-8")
    check("WHITETRAILSMOKE_1" in cli and "SMOKE_GLOBAL" in cli and ("SMOKE_PER_LANCE = 40" in cli or
          ("SMOKE_PER_LANCE = LanceSmokeMath.PER_LANCE" in cli and "PER_LANCE = 40;" in smk)), "bread white smoke with a budget (40/lance)")
    check("l.to" in cli and "SND_IMPACT" in cli, "impact sound at the hit point")
    bcr = re.sub(r"/\*.*?\*/|//[^\n]*", "", read("client/beam/BeamColumnRenderer.java"), flags=re.S)
    check("ImmediateMeshGuard" in bcr and "Tesselator" not in bcr, "beam renderer owns its buffer")

    for f in sorted((J / "cannon/lance").rglob("*.java")) + [J / "beam/BeamWeather.java", J / "beam/BeamWeatherMath.java",
                                                             J / "client/beam/BeamColumnRenderer.java"]:
        t = f.read_text(encoding="utf-8")
        nested = re.findall(r"\n\s+(?:public |private |protected )?(?:static )?(?:final )?(?:class|enum|record)\s+(\w+)", t)
        allowed = {"Pose"}  # server-local value holder, never in events/packets/render state
        bad = [n for n in nested if n not in allowed]
        check(not bad, f"top-level data types only: {f.name} nests {bad}")
        check("LanceServer.Pose" not in t or f.name == "LanceServer.java", "Pose stays inside the server class")

    net = (J / "network/RadarAddonNetwork.java")
    diff = subprocess.run(["git", "-C", str(ROOT), "diff", "--stat", BASE, "--", str(net)], capture_output=True, text=True).stdout
    check(diff.strip() == "", "main channel RadarAddonNetwork untouched")
    nw = read(L + "LanceNetwork.java")
    check('"light_lance"' in nw and 'VERSION = "3"' in nw, "own channel radaraddon:light_lance (v3 since the ship-anchor fix)")

    # registry: only new ids
    reg = read(L + "LanceRegistry.java")
    ids = set(re.findall(r'register\("([a-z0-9_]+)"', reg)) | set(re.findall(r'sound\("([a-z0-9_]+)"\)', reg))
    expect = {"light_lance_receiver", "light_lance_radiator", "light_lance_guide", "light_lance_muzzle", "light_lance",
              "light_lance_charge", "light_lance_fire_start", "light_lance_fire_loop", "light_lance_stop",
              "light_lance_impact", "light_lance_overload", "light_lance_ready", "light_lance_vent"}
    check(ids == expect, f"registry ids {sorted(ids)}")
    base_src = subprocess.run(["git", "-C", str(ROOT), "grep", "-h", "-o", "-E", r'"light_lance[a-z_]*"', BASE, "--", "src"],
                              capture_output=True, text=True).stdout
    check(base_src.strip() == "", "ids are new (not in the base tree)")
    rmod = subprocess.run(["git", "-C", str(ROOT), "diff", BASE, "--", str(J / "RadarAddonMod.java")], capture_output=True, text=True).stdout
    added = [l for l in rmod.splitlines() if l.startswith("+") and not l.startswith("+++")]
    removed = [l for l in rmod.splitlines() if l.startswith("-") and not l.startswith("---")]
    # LZ-1: later features append their own one-line registry calls; LANCE-1's own footprint stays one line, nothing removed.
    lance = [l for l in added if "LanceRegistry" in l]
    others_ok = all(re.fullmatch(r"\+\s*com\.yourname\.radaraddon\.[a-z0-9_.]+\.[A-Za-z]+Registry\.register\(bus\);", l) for l in added if l not in lance)
    # Other features' edits to RadarAddonMod (crane bogie, ...) are theirs; LANCE-1 owns exactly its one registry line.
    check(len(lance) == 1 and "LanceRegistry.register(bus)" in lance[0] and not any("LanceRegistry" in l for l in removed), "RadarAddonMod: LANCE-1 is one appended registry line")

    # sounds: events exist, files exist, no Forts audio shipped
    sj = json.loads((RES / "assets/radaraddon/sounds.json").read_text(encoding="utf-8"))
    for ev in ("charge", "fire_start", "fire_loop", "stop", "impact", "overload", "ready", "vent"):
        e = sj.get("light_lance_" + ev)
        check(e is not None, "sounds.json event light_lance_" + ev)
        if e:
            name = e["sounds"][0]["name"].split(":")[1]
            check((RES / f"assets/radaraddon/sounds/{name}.ogg").is_file(), f"sound file for {ev}")
    shipped = [p.name for p in (RES / "assets").rglob("*.wav") if "light_lance" in str(p) or p.name.startswith("laser_")]
    check(not shipped, f"no raw wav shipped (converted to ogg): {shipped}")
    inst = (ROOT / "tools/ai/install_light_lance_sounds.py").read_text(encoding="utf-8")
    check('"-ac", "1"' in inst and "laser_charge_ready" in inst and "laser_fire_loop" in inst and "laser_impact_ready" in inst,
          "sounds converted from the art hand-off to mono (user 11-06: use Forts-derived sources, internal only)")
    ffprobe = shutil.which("ffprobe")
    if ffprobe:
        def dur(n):
            o = subprocess.run([ffprobe, "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0",
                                str(RES / f"assets/radaraddon/sounds/light_lance/{n}.ogg")], capture_output=True, text=True).stdout
            return float(o.strip() or 0)
        check(abs(dur("charge") - 3.5) < 0.02, "charge 3.5 s (== CHARGE_TICKS)")
        check(abs(dur("fire_loop") - 3.573) < 0.01, "fire loop 3.573 s")
        check(abs(dur("fire_start") * 20 - 86) < 1, "fire_start length matches FIRE_START_TICKS 86")
        for n in ("charge", "fire_start", "fire_loop", "stop", "impact", "overload", "ready", "vent"):
            o = subprocess.run([ffprobe, "-v", "error", "-show_entries", "stream=channels", "-of", "csv=p=0",
                                str(RES / f"assets/radaraddon/sounds/light_lance/{n}.ogg")], capture_output=True, text=True).stdout
            check(o.strip() == "1", f"{n}.ogg is mono (3D attenuation)")
    else:
        print("SKIP ffprobe durations")

    # art copied as-is
    inst = subprocess.run([sys.executable, str(ROOT / "tools/ai/install_light_lance_assets.py"), "--check"],
                          capture_output=True, text=True)
    if "fatal" in inst.stderr or "unknown revision" in inst.stderr or "invalid object" in inst.stderr:
        print("SKIP art check (art branch not fetched)")
    else:
        check(inst.returncode == 0, "installed art matches the art branch byte-for-byte: " + inst.stdout + inst.stderr[-300:])
    bs = json.loads((RES / "assets/radaraddon/blockstates/light_lance_radiator.json").read_text(encoding="utf-8"))
    check(len(bs["variants"]) == 18 and all("heat=" in k for k in bs["variants"]), "radiator 6 facings x 3 heat states")
    rad = (J / L / "LanceRadiatorBlock.java").read_text(encoding="utf-8")
    check('IntegerProperty.create("heat", 0, 2)' in rad, "heat property 0..2 matches blockstates")

    # tuning table in the task card matches the code
    card = ROOT / "docs/ai/tasks/2026-11-06-lance1-light-lance.md"
    if card.is_file():
        ct = card.read_text(encoding="utf-8")
        tun = read(L + "LanceTuning.java")
        for key in ("CHARGE_TICKS = 70", "STAGE_TICKS = 80", "OVERLOAD_TICKS = 100", "MAX_RANGE = 384.0", "BROADCAST_RADIUS = 512.0"):
            check(key in tun, "tuning " + key)
        for key in ("3.5 s", "0–4 s", "12 s", "5 s", "384", "512", "35 000", "10 000 FE/s", "用户拍板", "1 + 0.5", "max(2 s", "Forts"):
            check(key in ct, "card table mentions " + key)
    else:
        check(False, "task card missing")

    print(f"PASS {PASS} FAIL {FAIL}")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
