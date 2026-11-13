#!/usr/bin/env python3
"""CVBG-RAIL-1 (PL-017 P1, slide rail) step 1: offline checks of the real pure classes through javac - card section 4
items 1-9a. The transaction order is the production TransitionSteps driven through fake ports (a toy world with
failures injected at every step); mutations of the production sources must each be caught (item 8).

Usage: python tools/ai/test_cvbg_rail1.py            (all checks + mutations)
       python tools/ai/test_cvbg_rail1.py --no-mutate
"""
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
SOURCES = [
    "transition/TransitionLedger.java",
    "transition/MultiblockNbt.java",
    "transition/ShipFacts.java",
    "transition/ShipEligibility.java",
    "transition/TransitionOutcome.java",
    "transition/InstallPort.java",
    "transition/ReleasePort.java",
    "transition/TransitionSteps.java",
    "transition/rail/RailPath.java",
    "transition/rail/CarriageDynamics.java",
    "transition/rail/CarriageSweep.java",
    "transition/rail/RailPose.java",
    "transition/rail/RailCarriageFollow.java",
    "transition/rail/RailCarriageState.java",
    "crane/rig/CraneRigMath.java",
    "combat/ShipDamageLedger.java",
    "combat/ShipDamageKind.java",
    "combat/ShipLostReason.java",
    "combat/ShipDamageNote.java",
    "combat/ShipLostNote.java",
    "combat/ShipDamageAttacker.java",
]

HARNESS = r"""
package com.yourname.radaraddon.transition;

import com.yourname.radaraddon.transition.rail.*;
import com.yourname.radaraddon.crane.rig.CraneRigMath;
import com.yourname.radaraddon.combat.*;
import java.util.*;

public class Rail1Harness {
    static int pass = 0, fail = 0;
    static void ok(boolean c, String m) { if (c) pass++; else { fail++; System.out.println("FAIL " + m); } }
    static boolean near(double a, double b, double tol) { return Math.abs(a - b) <= tol; }

    public static void main(String[] args) {
        path();
        dynamics();
        sweep();
        eligibility();
        ledger();
        multiblock();
        pose();
        follow();
        state();
        install();
        release();
        badFlow();
        damageLedger();
        System.out.println("RESULT pass=" + pass + " fail=" + fail);
        System.exit(fail == 0 ? 0 : 1);
    }

    // ---- 1 RailPath ---------------------------------------------------------------------------------------------------
    static RailPath line(int... h) { return new RailPath(0, 5, 100, h, new boolean[h.length], false, false); }

    static void path() {
        RailPath flat = line(0,0,0,0,0,0,0,0,0,0);
        boolean allFlat = true;
        for (double u = 100; u <= 110; u += 0.1) allFlat &= flat.slope(u) == 0.0 && flat.top(u) == 1.0;
        ok(allFlat, "1. flat 10 nodes: slope 0, top 1");
        RailPath st = line(0,0,0,0,1,1,1,1,2,2,2,2);
        ok(near(st.rawSlope(104.0), 0.25, 1e-9) && near(st.slope(104.0), 0.25, 1e-9) && near(st.slope(107.9), 0.25, 1e-9),
           "1. 1:4 staircase: middle slope 0.25 (" + st.slope(104.0) + ")");
        ok(near(st.top(106.0), 2.0, 1e-9) && near(st.top(104.0), 1.5, 1e-9), "1. staircase top through run midpoints");
        boolean threw = false;
        try { line(0, 2); } catch (IllegalArgumentException e) { threw = true; }
        ok(threw && RailPath.validPrefix(new int[] {0,0,1,3,3}) == 3, "1. a 2-block step breaks the line");
        int[] big = new int[300];
        ok(RailPath.validPrefix(big) == RailPath.MAX_NODES, "1. more than 256 nodes: cut to 256");
        ok(st.uMin() == 100.0 && st.uMax() == 112.0, "1. outer edges");
        ok(st.endAt(99.4) == RailPath.End.RELEASE && st.endAt(99.6) == RailPath.End.NONE && st.endAt(112.6) == RailPath.End.RELEASE,
           "1. end margin 0.5");
        RailPath stops = new RailPath(2, -3, -7, new int[] {4,4,5}, new boolean[] {false,true,false}, true, false);
        ok(RailPath.decode(stops.encode()).equals(stops) && stops.endAt(-7.6) == RailPath.End.STOP && stops.driveCount() == 1
           && RailPath.decode(stops.encode()).isDrive(1), "1. encode round trip (axis Z, stops, drives)");
        double[] p = stops.point(-6.5);
        ok(near(p[0], -2.5, 1e-12) && near(p[2], -6.5, 1e-12), "1. Z line point");
    }

    // ---- 2 CarriageDynamics -----------------------------------------------------------------------------------------
    static double[] run(double s, double v, double m, double slope, int drives, double vt, double push, int ticks) {
        double[] sc = CarriageDynamics.sinCos(slope);
        for (int i = 0; i < ticks; i++) {
            double[] r = CarriageDynamics.step(s, v, m, sc[0], sc[1], drives, vt, push);
            s = r[0]; v = r[1];
        }
        return new double[] {s, v};
    }

    static void dynamics() {
        double g = CarriageDynamics.G;
        double[] a = run(0, 0, 20000, 0, 0, 0, 0, 600);
        ok(a[0] == 0.0 && a[1] == 0.0, "2a. flat, no force, 600 ticks: s unchanged");
        double[] sc = CarriageDynamics.sinCos(0.25);
        double v0 = -0.011;
        double[] b = CarriageDynamics.step(0, v0, 20000, sc[0], sc[1], 0, 0, 0);
        double acc = (b[1] - v0) / CarriageDynamics.DT;
        double want = -g * (sc[0] - CarriageDynamics.MU_R * sc[1]);
        ok(near(acc, want, 1e-6), "2b. 1:4 free at v=0+: a = g(sin - mu_r cos) (" + acc + " vs " + want + ")");
        double[] term = run(0, 0, 20000, 0.25, 0, 0, 0, 20 * 600);
        double vterm = Math.sqrt(g * (sc[0] - CarriageDynamics.MU_R * sc[1]) / CarriageDynamics.DRAG);
        ok(near(Math.abs(term[1]), vterm, 0.02 * vterm), "2b. long slope terminal speed " + term[1] + " ~ " + vterm);
        double gentle = CarriageDynamics.MU_S * 0.9;
        double[] c = run(0, 0, 20000, gentle, 0, 0, 0, 600);
        ok(c[0] == 0.0 && c[1] == 0.0, "2c. tan < mu_s: stays");
        double vt = CarriageDynamics.driveSpeed(64);
        double[] d = run(0, 0, 50000, 0, 1, vt, 0, 100);
        ok(near(vt, 2.5, 1e-12) && near(d[1], 2.5, 0.025), "2d. 64 RPM flat: 2.5 m/s within 5 s (" + d[1] + ")");
        double[] d2 = run(0, 0, 50000, 0.25, 1, vt, 0, 100);
        ok(near(d2[1], 2.5, 0.025), "2d. 64 RPM up 1:4, 50 t, one drive: 2.5 m/s (" + d2[1] + ")");
        double[] e = run(3, 0, 80000, 0.25, 1, 0, 0, 600);
        ok(e[0] == 3.0 && e[1] == 0.0, "2e. 0 RPM brake on 1:4, 80 t: locked (" + e[0] + ")");
        double[] e2 = run(3, 0, 90000, 0.25, 1, 0, 0, 200);
        ok(e2[0] < 3.0 - 0.1 && e2[1] < 0, "2e. 0 RPM brake on 1:4, 90 t: slides back (" + e2[0] + ")");
        double push = CarriageDynamics.pushForce(0.6);
        double[] f = run(0, 0, 1000, 0, 0, 0, push, 20);
        double[] f2 = run(0, 0, 100000, 0, 0, 0, push, 20);
        ok(push == 1000.0 && f[0] > 0 && f2[0] == 0.0, "2f. 1000 N pushes 1 t, not 100 t");
        ok(CarriageDynamics.impact(5) == -1.0 && CarriageDynamics.impact(0.5) == 0.0, "2g. wall impact");
        double[] col = CarriageDynamics.collide(10000, 5, 10000, 0);
        ok(near(col[0] * 10000 + col[1] * 10000, 50000, 1e-6) && near(col[0] - col[1], -0.2 * 5, 1e-9),
           "2g. two carriages: momentum kept, relative speed -0.2x (" + col[0] + "," + col[1] + ")");
        RailPath end = new RailPath(0, 0, 0, new int[] {0,0,0}, new boolean[3], false, true);
        ok(end.endAt(3.6) == RailPath.End.STOP && end.endAt(-0.6) == RailPath.End.RELEASE && end.clampToStops(4.0) == 3.5,
           "2h. end: release past the open end, stop at the buffer end");
    }

    // ---- 3 CarriageSweep --------------------------------------------------------------------------------------------
    static void sweep() {
        int[][] L = {{0,0,0},{1,0,0},{2,0,0},{2,1,0}};
        int[][] lead = CarriageSweep.leading(L, new int[] {1,0,0});
        Set<String> got = new HashSet<>();
        for (int[] c : lead) got.add(Arrays.toString(c));
        ok(got.equals(Set.of("[2, 0, 0]", "[2, 1, 0]")), "3. L shape leading +X: " + got);
        int[][] back = CarriageSweep.leading(L, new int[] {-1,0,0});
        Set<String> gb = new HashSet<>();
        for (int[] c : back) gb.add(Arrays.toString(c));
        ok(gb.equals(Set.of("[0, 0, 0]", "[2, 1, 0]")), "3. L shape leading -X: " + gb);
        // flat pose: world = (u + lx + 0.5, 10 + ly + 0.5, lz + 0.5)
        CarriageSweep.Pose flat = (u, lx, ly, lz) -> new double[] {u + lx + 0.5, 10 + ly + 0.5, lz + 0.5};
        CarriageSweep.Solid wall = (x, y, z) -> x >= 20;
        double c = CarriageSweep.contact(16.5, 19.0, lead, new int[] {1,0,0}, flat, wall);
        // face of local x=2 at u: u + 3.0 ; touches the wall at x = 20 -> u = 17.0
        ok(near(c, 17.0, 1e-6), "3. obstacle: stops at contact (" + c + ")");
        double c2 = CarriageSweep.contact(16.0, 16.7, lead, new int[] {1,0,0}, flat, wall);
        ok(c2 == 16.7, "3. obstacle 0.3 beyond the move: no contact");
        // a step: pose rises 1 block per 4 along u
        CarriageSweep.Pose ramp = (u, lx, ly, lz) -> new double[] {u + lx + 0.5, 10 + 0.25 * (u + lx) + ly + 0.5, lz + 0.5};
        Set<List<Integer>> t = CarriageSweep.touched(2.0, new int[][] {{0,0,0}}, new int[] {1,0,0}, ramp);
        boolean upper = false;
        for (List<Integer> b : t) upper |= b.get(1) == 11;
        ok(upper, "3. on a ramp the checked blocks include the layer above: " + t);
        ok(CarriageSweep.carriageContact(0, 10, -1, 3, 8, 12) == 5.0 && CarriageSweep.carriageContact(0, 3, -1, 3, 8, 12) == 3.0
           && CarriageSweep.carriageContact(20, 10, -1, 3, 8, 12) == 13.0, "3. carriage intervals");
    }

    // ---- 4 ShipEligibility ------------------------------------------------------------------------------------------
    static ShipFacts good() {
        ShipFacts f = new ShipFacts();
        f.shipId = 7; f.name = "boat"; f.blockCount = 40; f.mass = 40000; f.installDistance = 3; f.speed = 0.5;
        f.spinDegPerSec = 2; f.tiltDeg = 4;
        return f;
    }

    static boolean only(ShipFacts f, ShipEligibility.Reason r) {
        List<ShipEligibility.Refusal> l = ShipEligibility.check(f);
        return l.size() == 1 && l.get(0).reason() == r && l.get(0).text().startsWith(r.text);
    }

    static void eligibility() {
        ok(ShipEligibility.check(good()).isEmpty(), "4. a plain ship passes");
        ShipFacts f;
        f = good(); f.selectionValid = false; ok(only(f, ShipEligibility.Reason.SELECTION_STALE), "4. stale selection");
        f = good(); f.targetOnShip = true; ok(only(f, ShipEligibility.Reason.TARGET_ON_SHIP), "4. target on a ship");
        f = good(); f.aiOrSystemName = true; ok(only(f, ShipEligibility.Reason.AI_NAME), "4. ai name");
        f = good(); f.taovAi = true; ok(only(f, ShipEligibility.Reason.TAOV_AI), "4. taov ai");
        f = good(); f.claimed = true; ok(only(f, ShipEligibility.Reason.CLAIMED), "4. claimed");
        f = good(); f.insured = true; ok(only(f, ShipEligibility.Reason.INSURED), "4. insured");
        f = good(); f.staticHeld = true; ok(only(f, ShipEligibility.Reason.STATIC_HOLD), "4. static hold");
        f = good(); f.campaignShell = true; ok(only(f, ShipEligibility.Reason.CAMPAIGN), "4. campaign shell");
        f = good(); f.campaignTank = true; ok(only(f, ShipEligibility.Reason.CAMPAIGN), "4. campaign tank");
        f = good(); f.companions = 1; ok(only(f, ShipEligibility.Reason.COMPANIONS), "4. companions");
        f = good(); f.foreignEntities = 1; ok(only(f, ShipEligibility.Reason.FOREIGN_ENTITIES), "4. foreign entity (seats excluded by the counter)");
        f = good(); for (int i = 0; i < 7; i++) f.offWhitelist.add("mod:b" + i);
        List<ShipEligibility.Refusal> w = ShipEligibility.check(f);
        ok(w.size() == 1 && w.get(0).text().contains("mod:b0") && w.get(0).text().contains("mod:b4") && !w.get(0).text().contains("mod:b5")
           && w.get(0).text().contains("7"), "4. off whitelist lists the first 5: " + w);
        f = good(); f.coordinateRefs.add("create:belt"); ok(only(f, ShipEligibility.Reason.COORDINATE_REFS), "4. coordinate refs");
        f = good(); f.blockCount = 4097; ok(only(f, ShipEligibility.Reason.TOO_MANY_BLOCKS), "4. too many blocks");
        f = good(); f.blockCount = 4096; ok(ShipEligibility.check(f).isEmpty(), "4. 4096 blocks ok");
        f = good(); f.unloadedChunks = 1; ok(only(f, ShipEligibility.Reason.UNLOADED), "4. unloaded chunk");
        f = good(); f.speed = 3.1; ok(only(f, ShipEligibility.Reason.TOO_FAST), "4. too fast");
        f = good(); f.spinDegPerSec = 31; ok(only(f, ShipEligibility.Reason.SPINNING), "4. spinning");
        f = good(); f.tiltDeg = 30.5; ok(only(f, ShipEligibility.Reason.TILTED), "4. tilted");
        f = good(); f.installDistance = 9; ok(only(f, ShipEligibility.Reason.TOO_FAR), "4. 9 blocks away");
        f = good(); f.installDistance = 8; ok(ShipEligibility.check(f).isEmpty(), "4. 8 blocks ok");
        f = good(); f.forbiddenPlace = true; ok(only(f, ShipEligibility.Reason.FORBIDDEN_PLACE), "4. base / industry");
        f = good(); f.mass = Double.NaN; ok(only(f, ShipEligibility.Reason.MASS_UNKNOWN), "4. mass NaN");
        f = good(); f.speed = Double.NaN; ok(only(f, ShipEligibility.Reason.TOO_FAST), "4. NaN speed refused");
        ok(ShipEligibility.whitelisted("minecraft:oak_planks") && ShipEligibility.whitelisted("create:shaft")
           && ShipEligibility.whitelisted("radaraddon:slide_rail") && !ShipEligibility.whitelisted("radaraddon:ship_ai_core")
           && !ShipEligibility.whitelisted("create:belt") && !ShipEligibility.whitelisted("valkyrienskies:ship_helm"),
           "4. whitelist");
    }

    // ---- 5 TransitionLedger -----------------------------------------------------------------------------------------
    static Map<String, Object> be(String id, int x, Object... kv) {
        Map<String, Object> m = new TreeMap<>();
        m.put("id", id); m.put("x", x); m.put("y", 64); m.put("z", -x);
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    static TransitionLedger sample(int shift, int chestItems, String furnaceCook, boolean waterlogged, int glue, Object speed) {
        TransitionLedger l = new TransitionLedger();
        l.block("minecraft:chest[facing=north,type=single,waterlogged=false]");
        l.block("minecraft:oak_slab[type=bottom,waterlogged=" + waterlogged + "]");
        l.block("create:shaft[axis=x]");
        l.blockEntity(be("minecraft:furnace", 3 + shift, "CookTime", furnaceCook));
        l.blockEntity(be("create:shaft", 9 + shift, "Speed", speed, "Network", 123L));
        l.item("minecraft:iron_ingot", chestItems);
        l.glue(glue);
        return l;
    }

    static void ledger() {
        TransitionLedger a = sample(0, 30, "5", false, 2, 32.0f), b = sample(1000, 30, "5", false, 2, 32.0f);
        ok(a.equals(b) && a.diff(b).isEmpty(), "5. shifted coordinates: equal");
        ok(!a.equals(sample(0, 29, "5", false, 2, 32.0f)) && a.diff(sample(0, 29, "5", false, 2, 32.0f)).toString().contains("iron"),
           "5. one item less: differs");
        TransitionLedger c = sample(0, 30, "5", false, 2, 32.0f); c.block("minecraft:stone");
        ok(!a.equals(c), "5. one block more: differs");
        ok(!a.equals(sample(0, 30, "6", false, 2, 32.0f)), "5. furnace NBT one value changed: differs");
        ok(!a.equals(sample(0, 30, "5", false, 1, 32.0f)), "5. one glue box less: differs");
        ok(a.equals(sample(0, 30, "5", false, 2, 0.0f)), "5. kinetic Speed/Network differ: equal");
        ok(!a.equals(sample(0, 30, "5", true, 2, 32.0f)), "5. WATERLOGGED differs: differs");
        // ③ truth source: a storage BE contributes items only; the caller reads them from the live handler
        TransitionLedger shipSide = new TransitionLedger().block("minecraft:chest[facing=north,type=left,waterlogged=false]")
            .block("minecraft:chest[facing=north,type=right,waterlogged=false]");
        // double chest: each half read as its own 27 slots (10 + 4), never the combined 54 twice
        shipSide.item("minecraft:dirt", 10).item("minecraft:dirt", 4);
        TransitionLedger carriageSide = new TransitionLedger().block("minecraft:chest[facing=north,type=left,waterlogged=false]")
            .block("minecraft:chest[facing=north,type=right,waterlogged=false]");
        carriageSide.item("minecraft:dirt", 14);
        ok(shipSide.equals(carriageSide), "5. double chest halves counted once each");
        TransitionLedger doubled = new TransitionLedger().block("minecraft:chest[facing=north,type=left,waterlogged=false]")
            .block("minecraft:chest[facing=north,type=right,waterlogged=false]").item("minecraft:dirt", 28);
        ok(!doubled.equals(carriageSide), "5. counting the combined handler twice is caught");
    }

    // ---- 5a MultiblockNbt -------------------------------------------------------------------------------------------
    static void multiblock() {
        Map<String, Object> vault = new TreeMap<>();
        vault.put("Controller", MultiblockNbt.pos(-1, 0, 2));
        vault.put("Size", 2);
        Map<String, Object> t = MultiblockNbt.toTarget(vault, 1000, 64, -500);
        ok(Arrays.equals(MultiblockNbt.readPos(t.get("Controller")), new int[] {999, 64, -498}) && t.get("Size").equals(2)
           && Arrays.equals(MultiblockNbt.readPos(vault.get("Controller")), new int[] {-1, 0, 2}),
           "5a. 2x2 vault controller local -> S0 + local (input untouched)");
        Map<String, Object> tank = new TreeMap<>();
        tank.put("Controller", MultiblockNbt.pos(0, -2, 0));
        Map<String, Object> t2 = MultiblockNbt.toTarget(tank, 10, 20, 30);
        ok(Arrays.equals(MultiblockNbt.readPos(t2.get("Controller")), new int[] {10, 18, 30}), "5a. 3-high tank controller");
        Map<String, Object> single = new TreeMap<>();
        single.put("Controller", MultiblockNbt.pos(0, 0, 0));
        single.put("LastKnownPos", MultiblockNbt.pos(5, 5, 5));
        Map<String, Object> t3 = MultiblockNbt.toTarget(single, 10, 20, 30);
        ok(!t3.containsKey("Controller") && MultiblockNbt.readPos(t3.get("LastKnownPos"))[1] == MultiblockNbt.SENTINEL_Y,
           "5a. 1x1 controller: sentinel written, Controller dropped");
        int[] min = {100, 50, 100}, max = {120, 70, 120};
        Map<String, Object> belt = new TreeMap<>();
        belt.put("Controller", MultiblockNbt.pos(105, 60, 110));
        ok(MultiblockNbt.coordinateRefs(belt, false, min, max).equals(List.of("/Controller")), "5a. belt controller inside the box: a reference");
        Map<String, Object> mb = new TreeMap<>();
        mb.put("Controller", MultiblockNbt.pos(105, 60, 110));
        Map<String, Object> deep = new TreeMap<>();
        deep.put("Link", MultiblockNbt.pos(101, 51, 101));
        mb.put("Data", List.of(deep));
        ok(MultiblockNbt.coordinateRefs(mb, true, min, max).equals(List.of("/Data[0]/Link")), "5a. multiblock Controller skipped, nested ref found");
        Map<String, Object> far = new TreeMap<>();
        far.put("Home", MultiblockNbt.pos(0, 64, 0));
        ok(MultiblockNbt.coordinateRefs(far, false, min, max).isEmpty(), "5a. a position outside the box is not a reference");
    }

    // ---- 6 / 6a RailPose --------------------------------------------------------------------------------------------
    static void pose() {
        Random r = new Random(11);
        boolean kOk = true;
        for (int i = 0; i < 400; i++) {
            double yawDeg = r.nextDouble() * 360 - 180;
            double[] q0 = CraneRigMath.mul(CraneRigMath.axisAngle(1, 0, 0, r.nextDouble() * 20 - 10), CraneRigMath.axisAngle(0, 1, 0, yawDeg));
            int la = r.nextBoolean() ? 0 : 2, ra = r.nextBoolean() ? 0 : 2;
            int k = RailPose.chooseK(q0, la, ra);
            double best = 999;
            for (int j = 0; j < 4; j++) {
                double[] v = CraneRigMath.rotate(RailPose.yaw(j), la == 0 ? 1 : 0, 0, la == 2 ? 1 : 0);
                if (Math.abs(Math.abs(ra == 0 ? v[0] : v[2]) - 1) > 1e-9) continue;
                best = Math.min(best, RailPose.angle(q0, RailPose.yaw(j)));
            }
            kOk &= k >= 0 && near(RailPose.angle(q0, RailPose.yaw(k)), best, 1e-9);
        }
        ok(kOk, "6. chosen k turns least of the aligning quarters");
        int tie = RailPose.chooseK(CraneRigMath.axisAngle(0, 1, 0, 45), 0, 0);
        ok(tie == 0, "6. +-45 tie takes the smaller k (" + tie + ")");
        RailPath flat = new RailPath(0, 5, 100, new int[] {64,64,64}, new boolean[3], false, false);
        double u = 101.5;
        double[] q1 = RailPose.onRail(1, 0, flat.slope(u));
        double[] e = RailPose.entityOnRail(flat.point(u), q1);
        double[] shipRailCentre = RailPose.carriageWorld(e, q1, 0, 0, 0);
        ok(near(shipRailCentre[0], 101.5, 1e-9) && near(shipRailCentre[1], 64.5 + 1.0, 1e-9) && near(shipRailCentre[2], 5.5, 1e-9),
           "6. flat: ship rail centre = ground rail centre + (0,1,0) " + Arrays.toString(shipRailCentre));
        double[] up = RailPose.onRail(0, 0, 0.25);
        double[] fwd = CraneRigMath.rotate(up, 1, 0, 0);
        double[] upZ = CraneRigMath.rotate(RailPose.onRail(0, 2, 0.25), 0, 0, 1);
        ok(near(fwd[1] / fwd[0], 0.25, 1e-9) && near(upZ[1] / upZ[2], 0.25, 1e-9), "6. pitch raises +u on X and Z lines");
        // 6a: release formula and its inverse
        boolean rel = true, inv = true;
        for (int i = 0; i < 200; i++) {
            double[] q = CraneRigMath.normalize(new double[] {r.nextGaussian(), r.nextGaussian(), r.nextGaussian(), r.nextGaussian()});
            double[] E = {r.nextDouble() * 2000 - 1000, r.nextDouble() * 200, r.nextDouble() * 2000 - 1000};
            double[] com = {28000000 + r.nextDouble() * 20, 60 + r.nextDouble() * 10, 2000 + r.nextDouble() * 20};
            int[] s0 = {28000005, 64, 2005};
            double[] pw = RailPose.releasePositionInWorld(E, q, com, s0);
            for (int j = 0; j < 10; j++) {
                int lx = r.nextInt(21) - 10, ly = r.nextInt(9) - 4, lz = r.nextInt(21) - 10;
                double[] a = RailPose.shipWorld(pw, q, com, new double[] {s0[0] + lx + 0.5, s0[1] + ly + 0.5, s0[2] + lz + 0.5});
                double[] b = RailPose.carriageWorld(E, q, lx, ly, lz);
                rel &= near(a[0], b[0], 1e-6) && near(a[1], b[1], 1e-6) && near(a[2], b[2], 1e-6);
            }
            // install: E from the ship's rail block centre, then every cell matches the ship again
            double[] railCentre = RailPose.shipWorld(pw, q, com, new double[] {s0[0] + 0.5, s0[1] + 0.5, s0[2] + 0.5});
            double[] E2 = RailPose.entityFromRailCentre(railCentre);
            inv &= near(E2[0], E[0], 1e-6) && near(E2[1], E[1], 1e-6) && near(E2[2], E[2], 1e-6);
        }
        ok(rel, "6a. release formula: every cell lands where the carriage drew it (1e-6 at shipyard 2.8e7)");
        ok(inv, "6a. install formula is its inverse");
        double[] s = RailPose.settle(new double[] {0,0,0}, CraneRigMath.IDENTITY, new double[] {10,0,0}, RailPose.yaw(1), 0.5);
        ok(near(s[0], 5.0, 1e-12) && near(RailPose.tilt(CraneRigMath.axisAngle(1, 0, 0, 25)), 25.0, 1e-9), "6. settle midpoint, tilt");
    }

    // ---- 7 RailCarriageFollow ---------------------------------------------------------------------------------------
    static void follow() {
        Random r = new Random(5);
        for (double tps : new double[] {20.0, 12.0}) {
            RailCarriageFollow f = new RailCarriageFollow();
            double u = 0, v = 4.0, serverAcc = 0;
            long serverTick = 0;
            f.sample(u, v, serverTick);
            double last = f.shown(), maxStep = 0;
            boolean mono = true;
            for (int c = 0; c < 400; c++) {
                serverAcc += tps / 20.0;
                while (serverAcc >= 1.0) {
                    serverAcc -= 1.0;
                    serverTick++;
                    u += v * 0.05;
                    if (r.nextDouble() < 0.8) f.sample(u, v, serverTick); // some packets late / merged
                }
                double s = f.tick();
                mono &= s >= last - 1e-12;
                maxStep = Math.max(maxStep, s - last);
                last = s;
            }
            ok(mono, "7. TPS " + tps + ": shown position never goes back");
            ok(maxStep <= 2.0 * v * 0.05 + 1e-9, "7. TPS " + tps + ": catch-up at most 2x (" + maxStep + ")");
            ok(last <= u + v * 0.05 * RailCarriageFollow.AHEAD_TICKS + 1e-9, "7. TPS " + tps + ": never far ahead of the server");
        }
        RailCarriageFollow w = new RailCarriageFollow();
        w.sample(10, 2, 100);
        for (int i = 0; i < 10; i++) w.tick();
        double ahead = w.shown();
        w.sample(10.05, 2, 101); // server slower than our guess
        double after = w.tick();
        ok(after >= ahead - 1e-12, "7. ahead of the server: waits, does not go back");
        ok(new RailCarriageFollow().tick() != new RailCarriageFollow().tick(), "7. no sample: NaN");
    }

    // ---- 7a RailCarriageState ---------------------------------------------------------------------------------------
    static void state() {
        RailCarriageState s = new RailCarriageState();
        s.mode = RailCarriageState.SETTLING; s.u = 101.25; s.v = -1.5; s.settleStart = 123456789L;
        s.e0 = new double[] {1.5, 2.5, 3.5}; s.q0 = CraneRigMath.axisAngle(0, 1, 0, 33);
        s.e1 = new double[] {4, 5, 6}; s.q1 = RailPose.onRail(2, 2, 0.25); s.k = 2; s.mass = 81234.5; s.localAxis = 2;
        s.path = new RailPath(2, -3, -7, new int[] {4,4,5,5,5,6}, new boolean[] {false,true,false,false,false,true}, true, false);
        RailCarriageState back = RailCarriageState.decode(s.encode(), s.encodePath());
        ok(back != null && back.equals(s) && back.mode == s.mode && back.u == s.u && back.v == s.v && back.settleStart == s.settleStart
           && Arrays.equals(back.q1, s.q1) && back.path.equals(s.path) && back.mass == s.mass && back.localAxis == 2,
           "7a. settling state round trip");
        s.mode = RailCarriageState.ON_RAIL;
        ok(RailCarriageState.decode(s.encode(), s.encodePath()).equals(s), "7a. on-rail state round trip");
        double[] bad = s.encode(); bad[0] = 99;
        ok(RailCarriageState.decode(bad, s.encodePath()) == null, "7a. unknown layout version refused");
    }

    // ---- 9 failure injection through the real TransitionSteps -------------------------------------------------------
    /** A toy world: blocks are strings, each block may hold items. */
    static final class Cell {
        final String state; long items;
        /** Carriage side: this cell's storage was taken over (Create MountedStorage.valid). */
        boolean taken;
        Cell(String s, long i) { state = s; items = i; }
        Cell copy() { Cell c = new Cell(state, items); c.taken = taken; return c; }
    }

    static final class World {
        Map<Integer, Cell> oldShip = new TreeMap<>();
        boolean oldShipExists = true;
        Map<Integer, Cell> capture = null;          // in-memory carriage contents (blocks + storage)
        boolean carriageSpawned = false, carriageDiscarded = false, discardedWhileFull = false;
        Map<Integer, Cell> newShip = null;
        boolean newShipQueuedForDelete = false;
        int guards = 0;
        List<String> log = new ArrayList<>();

        static World of(int n) {
            World w = new World();
            for (int i = 0; i < n; i++) w.oldShip.put(i, new Cell("b" + (i % 5), i % 3 == 0 ? 10 + i : 0));
            return w;
        }

        /** Total blocks and items in every persistent holder (an unspawned capture is not one: it would be lost). */
        long[] totals() {
            long blocks = 0, items = 0;
            for (Cell c : oldShip.values()) { blocks++; items += c.items; }
            if (capture != null && carriageSpawned && !carriageDiscarded) for (Cell c : capture.values()) { blocks++; items += c.items; }
            if (newShip != null && !newShipQueuedForDelete) for (Cell c : newShip.values()) { blocks++; items += c.items; }
            return new long[] {blocks, items};
        }

        static TransitionLedger ledger(Map<Integer, Cell> m) {
            TransitionLedger l = new TransitionLedger();
            if (m != null) for (Cell c : m.values()) { l.block(c.state); l.item("minecraft:dirt", c.items); }
            return l;
        }
    }

    enum F { NONE, CAPTURE, REMOVE, REMOVE_STORAGE, LOSE_ONE, SPAWN_FALSE, SPAWN_THROW, PASSENGERS, DELETE_FALSE, DELETE_THROW, WRITEBACK_THROW, WB_UNSPAWNED }

    static final class FakeInstall implements InstallPort {
        final World w; final F fail; final ShipFacts facts = good();
        FakeInstall(World w, F f) { this.w = w; this.fail = f; }
        public ShipFacts facts() { return facts; }
        public boolean targetVolumeClear() { return true; }
        public void guardBegin() { w.guards++; }
        public void guardEnd() { w.guards--; }
        public TransitionLedger ledgerSource() { return World.ledger(w.oldShip); }
        public boolean captureIntoCarriage() {
            if (fail == F.CAPTURE) throw new RuntimeException("capture");
            w.capture = new TreeMap<>();
            for (Map.Entry<Integer, Cell> e : w.oldShip.entrySet()) w.capture.put(e.getKey(), new Cell(e.getValue().state, 0));
            return true;
        }
        public long packetBytes() { return 1000; }
        public void dropCapture() { if (!w.carriageSpawned) w.capture = null; }
        /** As Create's removeBlocksFromWorld: every storage taken over first (items move), then the cells removed. */
        public void removeSource() {
            int n = 0, lost = 0;
            for (Map.Entry<Integer, Cell> e : w.oldShip.entrySet()) {
                if (fail == F.REMOVE_STORAGE && n++ == w.oldShip.size() / 2) throw new RuntimeException("storage half");
                Cell world = e.getValue(), car = w.capture.get(e.getKey());
                if (world.items > 0) {
                    car.items = world.items;
                    if (fail == F.LOSE_ONE && lost++ == 1) car.items--;   // a storage that drops one item
                    world.items = 0;
                    car.taken = true;
                }
            }
            int m = 0;
            for (Iterator<Map.Entry<Integer, Cell>> it = w.oldShip.entrySet().iterator(); it.hasNext(); ) {
                it.next();
                if (fail == F.REMOVE && m++ == w.capture.size() / 2) throw new RuntimeException("remove half");
                it.remove();
            }
        }
        public TransitionLedger ledgerCarriage() { return World.ledger(w.capture); }
        int spawnCalls;
        public boolean spawnCarriage() {
            spawnCalls++;
            if (fail == F.SPAWN_THROW && spawnCalls == 1) throw new RuntimeException("spawn");
            if (fail == F.SPAWN_FALSE) return false;
            if (fail == F.WB_UNSPAWNED && spawnCalls == 1) return false;   // refused; the keeper spawn later succeeds
            w.carriageSpawned = true; return true;
        }
        public void movePassengersToWorld() { if (fail == F.PASSENGERS) throw new RuntimeException("passengers"); }
        public boolean deleteShip() {
            if (fail == F.DELETE_THROW) throw new RuntimeException("delete");
            if (fail == F.DELETE_FALSE || fail == F.WRITEBACK_THROW) return false;
            if (!w.oldShip.isEmpty()) throw new IllegalStateException("deleting a ship that still has blocks");
            w.oldShipExists = false; return true;
        }
        public void migrateShipKeyedState() {}
        /** InstallPort.writeBack contract: an absent cell is written in full; a present one only gets taken-over storage. */
        final Set<Integer> written = new HashSet<>();
        public void writeBack() {
            int n = 0;
            for (Map.Entry<Integer, Cell> e : w.capture.entrySet()) {
                if ((fail == F.WRITEBACK_THROW || fail == F.WB_UNSPAWNED) && n++ == 2) throw new RuntimeException("write-back");
                Cell present = w.oldShip.get(e.getKey());
                if (present == null) {
                    Cell c = e.getValue().copy(); c.taken = false;
                    w.oldShip.put(e.getKey(), c);
                    written.add(e.getKey());
                } else if (e.getValue().taken) {
                    present.items = e.getValue().items;
                }
            }
        }
        public void clearWrittenBack() {
            for (Integer k : written) w.oldShip.remove(k);
        }
        public void clearCarriage() { if (w.capture != null) w.capture.clear(); }
        public void discardCarriage() {
            if (w.capture != null && !w.capture.isEmpty()) w.discardedWhileFull = true;
            w.carriageDiscarded = true;
        }
        public void log(String m, Throwable c) { w.log.add(m); }
    }

    static void install() {
        for (F f : F.values()) {
            World w = World.of(12);
            long[] before = w.totals();
            TransitionOutcome o = TransitionSteps.install(new FakeInstall(w, f));
            long[] after = w.totals();
            boolean balanced = Arrays.equals(before, after);
            boolean single = !(w.carriageSpawned && !w.carriageDiscarded && !w.oldShip.isEmpty() && w.capture != null && !w.capture.isEmpty());
            ok(w.guards == 0, "9. install " + f + ": guards balanced");
            ok(!w.discardedWhileFull, "9. install " + f + ": carriage emptied before discard");
            if (f == F.NONE) {
                ok(o.isOk() && balanced && !w.oldShipExists && w.carriageSpawned && !w.carriageDiscarded && w.oldShip.isEmpty(),
                   "9. install ok: ship gone, carriage holds all " + o);
            } else if (f == F.LOSE_ONE) {
                ok(o.status == TransitionOutcome.Status.ROLLBACK_MISMATCH && w.oldShipExists && !w.carriageSpawned,
                   "9. install ledger mismatch: not committed, ship kept, flagged " + o);
            } else if (f == F.CAPTURE) {
                ok(o.status == TransitionOutcome.Status.REFUSED && balanced && w.oldShipExists, "9. install capture fails: refused, untouched " + o);
            } else if (f == F.WRITEBACK_THROW || f == F.WB_UNSPAWNED) {
                ok(o.status == TransitionOutcome.Status.ROLLBACK_FAILED && balanced && single, "9. install write-back fails: kept once " + o + " " + Arrays.toString(before) + "->" + Arrays.toString(after));
            } else {
                ok((o.status == TransitionOutcome.Status.ROLLED_BACK) && balanced && w.oldShipExists && single
                   && (w.carriageDiscarded || !w.carriageSpawned),
                   "9. install " + f + ": rolled back, nothing lost or doubled " + o + " " + Arrays.toString(before) + "->" + Arrays.toString(after));
            }
        }
        World busy = World.of(4);
        FakeInstall refuse = new FakeInstall(busy, F.NONE);
        refuse.facts.installDistance = 9;
        TransitionOutcome ro = TransitionSteps.install(refuse);
        ok(ro.status == TransitionOutcome.Status.REFUSED && busy.capture == null && busy.guards == 0, "9. refused facts: nothing touched");
    }

    enum R { NONE, CREATE_FALSE, CREATE_THROW, WRITE_THROW, LEDGER, POSE_FALSE, POSE_THROW, CLEAR_THROW }

    static final class FakeRelease implements ReleasePort {
        final World w; final R fail;
        FakeRelease(World w, R f) { this.w = w; this.fail = f; }
        public boolean settling() { return false; }
        public boolean fromShipStillExists() { return false; }
        public void guardBegin() { w.guards++; }
        public void guardEnd() { w.guards--; }
        public TransitionLedger ledgerCarriage() { return World.ledger(w.capture); }
        public boolean createShip() {
            if (fail == R.CREATE_THROW) throw new RuntimeException("create");
            if (fail == R.CREATE_FALSE) return false;
            w.newShip = new TreeMap<>(); return true;
        }
        public void writeShip() {
            int n = 0;
            for (Map.Entry<Integer, Cell> e : w.capture.entrySet()) {
                if (fail == R.WRITE_THROW && n++ == 3) throw new RuntimeException("write");
                Cell c = e.getValue().copy();
                if (fail == R.LEDGER && n++ == 1) c.items++;      // a writer that invents an item
                w.newShip.put(e.getKey(), c);
            }
        }
        public TransitionLedger ledgerTarget() { return World.ledger(w.newShip); }
        public boolean setShipPose() {
            if (fail == R.POSE_THROW) throw new RuntimeException("pose");
            return fail != R.POSE_FALSE;
        }
        public void clearShipCells() { w.newShip.clear(); }
        public void queueDeleteShip() { w.newShipQueuedForDelete = true; }
        public void migrateToNewShip() {}
        public void dismountPassengers() {}
        public void clearCarriage() {
            if (fail == R.CLEAR_THROW) throw new RuntimeException("clear");
            w.capture.clear();
        }
        public void discardCarriage() {
            if (!w.capture.isEmpty() && fail != R.CLEAR_THROW) w.discardedWhileFull = true;
            w.carriageDiscarded = true;
        }
        public void log(String m, Throwable c) { w.log.add(m); }
    }

    static World onRail(int n) {
        World w = World.of(n);
        w.capture = new TreeMap<>();
        for (Map.Entry<Integer, Cell> e : w.oldShip.entrySet()) w.capture.put(e.getKey(), e.getValue().copy());
        w.oldShip.clear();
        w.oldShipExists = false;
        w.carriageSpawned = true;
        return w;
    }

    static void release() {
        for (R f : R.values()) {
            World w = onRail(12);
            long[] before = w.totals();
            TransitionOutcome o = TransitionSteps.release(new FakeRelease(w, f));
            long[] after = w.totals();
            boolean balanced = Arrays.equals(before, after);
            ok(w.guards == 0, "9. release " + f + ": guards balanced");
            ok(!w.discardedWhileFull, "9. release " + f + ": carriage emptied before discard");
            if (f == R.NONE || f == R.CLEAR_THROW) {
                ok(o.isOk() && balanced && w.carriageDiscarded, "9. release " + f + ": new ship holds all, carriage gone " + o);
            } else if (f == R.CREATE_FALSE || f == R.CREATE_THROW) {
                ok(o.status == TransitionOutcome.Status.REFUSED && balanced && !w.carriageDiscarded, "9. release " + f + ": refused, carriage intact");
            } else {
                ok(o.status == TransitionOutcome.Status.ROLLED_BACK && balanced && !w.carriageDiscarded && w.newShipQueuedForDelete
                   && w.newShip.isEmpty(), "9. release " + f + ": rolled back, carriage intact, empty ship queued " + o);
            }
        }
    }

    /** The wingman-style flow (catch the write failure, discard anyway) must fail the same conservation check. */
    static void badFlow() {
        World w = onRail(12);
        long[] before = w.totals();
        FakeRelease p = new FakeRelease(w, R.WRITE_THROW);
        p.createShip();
        try { p.writeShip(); } catch (RuntimeException ignored) { }
        p.discardCarriage();
        ok(!Arrays.equals(before, w.totals()), "9. 'swallow and discard' flow is caught by the conservation check");
    }

    // ---- 9a ShipDamageLedger (real class) ---------------------------------------------------------------------------
    static void damageLedger() {
        boolean noted = ShipDamageLedger.lost("w", 100L, 4242L, ShipLostReason.DELETED_BY_SHIPYARD);
        ShipLostReason r = ShipDamageLedger.lostReason("w", 4242L);
        ok(noted && r == ShipLostReason.DELETED_BY_SHIPYARD && r != ShipLostReason.SUNK
           && ShipLostReason.DELETED_BY_SHIPYARD.rank() < ShipLostReason.SUNK.rank(),
           "9a. DELETED_BY_SHIPYARD is not a sinking (" + r + ")");
    }
}
"""

MUTATIONS = [
    ("transition/rail/CarriageDynamics.java",
     "if (Math.abs(v) < V_EPS && hold <= MU_S * m * G * cos) {\n\t\t\t\treturn new double[] {s, 0.0};",
     "if (false) {\n\t\t\t\treturn new double[] {s, 0.0};", "no static friction"),
    ("transition/rail/CarriageDynamics.java",
     "double servo = m * (vTarget - v) / TAU - (gravity + rolling + drag + push);",
     "double servo = m * (vTarget - v) / TAU;", "no drive feed-forward"),
    ("transition/rail/CarriageDynamics.java",
     "double gravity = -m * G * sin;", "double gravity = m * G * sin;", "gravity sign flipped"),
    ("transition/rail/CarriageSweep.java",
     "if (solid.blocked((int) Math.floor(w[0]), (int) Math.floor(w[1]), (int) Math.floor(w[2]))) {\n\t\t\t\t\treturn true;",
     "if (false) {\n\t\t\t\t\treturn true;", "no leading-face scan"),
    ("transition/ShipEligibility.java",
     "if (!(f.installDistance <= MAX_DISTANCE)) add(out, Reason.TOO_FAR);", "", "no 8-block distance check"),
    ("transition/ShipEligibility.java",
     "if (!(f.tiltDeg <= MAX_TILT)) add(out, Reason.TILTED);", "", "no tilt check"),
    ("transition/ShipEligibility.java",
     "if (f.unloadedChunks > 0) add(out, Reason.UNLOADED);", "", "no unloaded-chunk refusal"),
    ("transition/TransitionSteps.java",
     "if (!before.equals(carriage)) {\n\t\t\t\treturn rollbackInstall(p, before, false, \"ledger before/carriage \" + before.diff(carriage), null);\n\t\t\t}",
     "", "install step 7 ledger check removed"),
    ("transition/TransitionSteps.java",
     "static void discardCarriage(InstallPort p) {\n\t\ttry {\n\t\t\tp.clearCarriage();",
     "static void discardCarriage(InstallPort p) {\n\t\ttry {\n\t\t\tif (false) p.clearCarriage();", "carriage not emptied before discard (install)"),
    ("transition/TransitionSteps.java",
     "\t\ttry {\n\t\t\tp.writeBack();\n\t\t} catch (RuntimeException e) {\n\t\t\tp.log(\"install: write-back failed",
     "\t\ttry {\n\t\t\tp.clearWrittenBack();\n\t\t} catch (RuntimeException e) {\n\t\t\tp.log(\"install: write-back failed",
     "delete-failure rollback sets AIR instead of writing back"),
]


def run(src_root: Path, label: str) -> tuple[int, str]:
    tmp = Path(tempfile.mkdtemp(prefix="cvbg_rail1_"))
    try:
        files = []
        for rel in SOURCES:
            dst = tmp / "src/com/yourname/radaraddon" / rel
            dst.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy(src_root / rel, dst)
            files.append(str(dst))
        h = tmp / "src/com/yourname/radaraddon/transition/Rail1Harness.java"
        h.write_text(HARNESS, encoding="utf-8")
        files.append(str(h))
        out = tmp / "out"
        c = subprocess.run(["javac", "-nowarn", "-encoding", "UTF-8", "-d", str(out)] + files, capture_output=True, text=True)
        if c.returncode != 0:
            return 2, "COMPILE " + label + "\n" + c.stdout + c.stderr
        r = subprocess.run(["java", "-cp", str(out), "com.yourname.radaraddon.transition.Rail1Harness"], capture_output=True, text=True, timeout=300)
        return r.returncode, r.stdout + r.stderr
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


def main() -> int:
    code, text = run(J, "production")
    print(text.strip())
    if code != 0:
        print("PRODUCTION FAILED")
        return 1
    if "--no-mutate" in sys.argv:
        return 0
    caught = 0
    for rel, old, new, name in MUTATIONS:
        src = (J / rel).read_text(encoding="utf-8")
        if old not in src:
            print(f"MUTATION-ANCHOR-MISSING {name} ({rel})")
            return 1
        tmp = Path(tempfile.mkdtemp(prefix="cvbg_mut_"))
        try:
            for r in SOURCES:
                d = tmp / r
                d.parent.mkdir(parents=True, exist_ok=True)
                shutil.copy(J / r, d)
            (tmp / rel).write_text(src.replace(old, new, 1), encoding="utf-8")
            mcode, mtext = run(tmp, name)
        finally:
            shutil.rmtree(tmp, ignore_errors=True)
        fails = [l for l in mtext.splitlines() if l.startswith("FAIL") or l.startswith("COMPILE")]
        if mcode != 0 and fails:
            caught += 1
            print(f"MUTATION caught: {name} -> {fails[0][:150]}")
        else:
            print(f"MUTATION NOT CAUGHT: {name}")
    print(f"MUTATIONS {caught}/{len(MUTATIONS)} caught")
    return 0 if caught == len(MUTATIONS) else 1


if __name__ == "__main__":
    sys.exit(main())
