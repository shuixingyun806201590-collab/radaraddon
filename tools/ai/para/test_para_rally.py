#!/usr/bin/env python3
"""PA-3 offline tests (card 4-1, 4-2, 4-10, 4-11, 4-14): the real ParaRallyRules / ParaJumpAct / ParaJumpPoses / ParaJumpRules
compiled with javac.

  python tools/ai/para/test_para_rally.py                 # tests
  python tools/ai/para/test_para_rally.py --mutate        # + mutations (each must make a test fail)
  python tools/ai/para/test_para_rally.py --old-landing   # regression: PA-2's "landed -> FOLLOW, teleport past 32" -> must fail
"""
import os
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__)))))
J = os.path.join(ROOT, "src/main/java/com/yourname/radaraddon")
SRC = ["para/ParaRallyRules.java", "para/ParaJumpAct.java", "para/ParaJumpPoses.java", "para/ParaJumpRules.java"]

HARNESS = r'''
import com.yourname.radaraddon.para.*;
import java.util.*;

public class RallyTest {
    static int pass, fail;
    static void ok(boolean c, String name) { if (c) pass++; else fail++; System.out.println((c ? "PASS " : "FAIL ") + name); }
    static final long M = Long.MIN_VALUE;

    public static void main(String[] a) {
        // ---------------- flat ground (H2 / user 8.2-1)
        int[] level = {64, 64, 64, 64, 64, 64, 64, 64};
        ok(ParaRallyRules.flat(true, false, false, 64, 64, level), "flat: solid full top, heightmap at the feet, level round");
        ok(!ParaRallyRules.flat(true, true, false, 64, 64, level), "not flat: in a liquid");
        ok(!ParaRallyRules.flat(true, false, true, 64, 64, level), "not flat: on leaves");
        ok(!ParaRallyRules.flat(true, false, false, 70, 64, new int[]{70, 70, 70, 70, 70, 70, 70, 70}), "not flat: up a tree (canopy level round, heightmap without leaves 6 below)");
        ok(!ParaRallyRules.flat(false, false, false, 66, 60, level), "not flat: on a VS deck (world block under him is air, ground far below)");
        ok(!ParaRallyRules.flat(true, false, false, 64, 64, new int[]{64, 64, 66, 64, 64, 64, 64, 64}), "not flat: a neighbour 2 up (slope / pit)");
        ok(ParaRallyRules.flat(true, false, false, 64, 65, new int[]{65, 64, 63, 64, 64, 64, 64, 64}), "flat: steps of 1 round are fine");
        // ---------------- user 11-18: the owner jumped -> rally at his point
        ok(ParaRallyRules.rallyFrom(true) == ParaRallyRules.RALLY_OWNER && ParaRallyRules.rallyFrom(false) == ParaRallyRules.RALLY_FIRST, "rally from: owner jumped -> his point; stayed aboard -> first flat lander");
        ok(ParaRallyRules.ownerRallyNow(true, 0), "owner: landed on flat ground -> his landing point at once");
        ok(!ParaRallyRules.ownerRallyNow(false, ParaRallyRules.STEADY_TICKS - 1) && ParaRallyRules.ownerRallyNow(false, ParaRallyRules.STEADY_TICKS), "owner in water / tree / ship: his point once steady " + ParaRallyRules.STEADY_TICKS + " t");
        {   // in water 30 t, ashore on flat ground 25 t: steady counts only ashore, the point is fixed on the 20th tick ashore
            int st = 0, fixedAt = -1;
            for (int k = 0; k < 55; k++) {
                boolean ashore = k >= 30;
                st = ParaRallyRules.steady(st, ashore || k % 3 == 0, !ashore, ashore);
                if (fixedAt < 0 && ParaRallyRules.ownerRallyNow(false, st)) fixedAt = k;
            }
            ok(fixedAt == 30 + ParaRallyRules.STEADY_TICKS - 1, "owner: 30 t in the water, then ashore -> point fixed 20 t after he stands ashore (tick " + fixedAt + ")");
        }
        ok(ParaRallyRules.steady(15, true, false, false) == 0 && ParaRallyRules.steady(15, false, false, true) == 0 && ParaRallyRules.steady(15, true, true, true) == 0, "steady: off flat ground / in the air / in liquid -> starts again");
        ok(ParaRallyRules.steady(4, true, false, true) == 5, "steady: on flat ground, out of liquid -> +1");
        // code review 8.5 N2: an owner who never stands steady (deck / slope / water / mount) still closes the gather
        { int u = 0, k = 0;
          for (; k < 5000 && !ParaRallyRules.ownerGiveUp(u); k++) u = ParaRallyRules.unsteady(u, k < 100, k % 2 == 0 || k > 300);
          ok(k < 5000 && u == ParaRallyRules.OWNER_UNSTEADY_MAX, "N2: never steady -> his point taken after " + ParaRallyRules.OWNER_UNSTEADY_MAX + " counted ticks (took " + k + ")"); }
        ok(ParaRallyRules.unsteady(7, true, true) == 7 && ParaRallyRules.unsteady(7, false, false) == 7 && ParaRallyRules.unsteady(7, false, true) == 8,
                "N2: not counted under his canopy or while his position does not tick");
        ok(!ParaRallyRules.ownerGiveUp(ParaRallyRules.OWNER_UNSTEADY_MAX - 1) && ParaRallyRules.ownerGiveUp(ParaRallyRules.OWNER_UNSTEADY_MAX), "N2: gives up at the cap, not before");
        ok(ParaRallyRules.OWNER_UNSTEADY_MAX > ParaRallyRules.STEADY_TICKS * 10, "N2: the cap leaves him time to walk ashore and stand steady");
        // ---------------- landing event (code review 8.4 M2)
        ok(ParaRallyRules.onLanding(false, false, false) == ParaRallyRules.LAND_WAIT, "landing: CUT with the jumper not in the event -> wait (step() looks him up), not DEAD");
        ok(ParaRallyRules.onLanding(false, false, true) == ParaRallyRules.LAND_WAIT, "landing: no jumper in the event at all -> wait");
        ok(ParaRallyRules.onLanding(true, false, true) == ParaRallyRules.LAND_DEAD, "landing: jumper there and dead -> DEAD");
        ok(ParaRallyRules.onLanding(true, true, true) == ParaRallyRules.LAND_ROLL, "landing: LANDED alive -> roll");
        ok(ParaRallyRules.onLanding(true, true, false) == ParaRallyRules.LAND_WAIT, "landing: CUT alive -> no roll, wait for the ground");
        // ---------------- rally point
        ok(ParaRallyRules.pickRally(new boolean[]{true, true, true}, new boolean[]{true, true, true}, new long[]{30, 10, 20}) == 1, "rally: the earliest lander");
        ok(ParaRallyRules.pickRally(new boolean[]{true, false, true}, new boolean[]{true, true, true}, new long[]{30, 10, 20}) == 2, "rally: a dead first lander is skipped");
        ok(ParaRallyRules.pickRally(new boolean[]{true, true, true}, new boolean[]{true, false, true}, new long[]{30, 10, 20}) == 2, "rally: first lander in water / tree / deck skipped -> next on flat ground");
        ok(ParaRallyRules.pickRally(new boolean[]{true, true}, new boolean[]{true, true}, new long[]{M, M}) == -1, "rally: nobody down yet -> none");
        ok(ParaRallyRules.pickRally(new boolean[]{true, true}, new boolean[]{false, false}, new long[]{5, 6}) == -1, "rally: nobody on flat ground -> none");
        ok(ParaRallyRules.pickRally(new boolean[]{true, true, true}, new boolean[]{true, true, true}, new long[]{30, 20, 4}) == 2, "rally: the owner (last entry) down first -> his point");
        // ---------------- slots
        boolean spread = true, ring = true;
        for (int n = 1; n <= 24; n++) {
            double r = ParaRallyRules.slotRadius(n);
            for (int i = 0; i < n; i++) {
                double[] p = ParaRallyRules.slot(i, n, 100, 200, 0.7);
                double d = Math.hypot(p[0] - 100, p[1] - 200);
                if (d < 2 - 1e-9 || d > r + 0.01) ring = false;
                for (int j = i + 1; j < n; j++) {
                    double[] q = ParaRallyRules.slot(j, n, 100, 200, 0.7);
                    if (Math.hypot(p[0] - q[0], p[1] - q[1]) < 1.2) spread = false;
                }
            }
        }
        ok(spread, "slots: n = 1..24 pairwise >= 1.2 apart");
        ok(ring, "slots: >= 2 and <= radius + 0.01 from the rally point");
        double[] s0 = ParaRallyRules.slot(0, 6, 0, 0, 0);
        ok(s0[1] < -1.9 && Math.abs(s0[0]) < 1e-9, "slot 0 behind the rally point along the track (yaw 0 = +z: behind = -z) " + Arrays.toString(s0));
        // ---------------- legs
        double[] l1 = ParaRallyRules.leg(0, 0, 100, 0);
        ok(Math.abs(l1[0] - 24) < 1e-9 && Math.abs(l1[1]) < 1e-9, "leg: 100 away -> 24 along the line");
        double[] l2 = ParaRallyRules.leg(0, 0, 10, 5);
        ok(l2[0] == 10 && l2[1] == 5, "leg: within 24 -> the target itself");
        double[] l3 = ParaRallyRules.leg(5, 5, -55, 85);
        ok(Math.abs(Math.atan2(l3[1] - 5, l3[0] - 5) - Math.atan2(80, -60)) < 1e-9, "leg: same direction");
        double x = 0, z = 0; int steps = 0;
        while (Math.hypot(400 - x, -300 - z) > ParaRallyRules.AT_R && steps < 100) { double[] l = ParaRallyRules.leg(x, z, 400, -300); x = l[0]; z = l[1]; steps++; }
        ok(steps <= 21 && steps > 1, "leg: 500 blocks reached in " + steps + " legs");
        ok(ParaRallyRules.arrived(0.8) && !ParaRallyRules.arrived(0.81), "arrived within AT_R 0.8");
        // container 11-18: a comrade walking past shoved a gathering one 0.46 blocks -> not pushable while rolling / gathering
        ok(ParaJumpAct.holdsGround(ParaJumpAct.LAND_ROLL) && ParaJumpAct.holdsGround(ParaJumpAct.GATHER) && !ParaJumpAct.holdsGround(ParaJumpAct.NONE)
                && !ParaJumpAct.holdsGround(ParaJumpAct.CLIMB) && !ParaJumpAct.holdsGround(ParaJumpAct.IN_DOOR), "holds his ground (not pushed) only rolling / gathering");
        // container 11-18: a path ends anywhere in the slot's block (0.9-1.2 off seen) -> the last 2 blocks straight at the slot
        ok(ParaRallyRules.finalApproach(1.2) && ParaRallyRules.finalApproach(2.0) && !ParaRallyRules.finalApproach(2.01) && !ParaRallyRules.finalApproach(0.8),
                "final approach: AT_R < d <= 2 walks straight at the slot (path legs farther, arrived within AT_R)");
        // container 11-18: the 6th was out of the door after the 1st came down and got no slot -> slots for the whole stick
        ok(ParaRallyRules.ringSize(6, 1) == 6 && ParaRallyRules.ringSize(1, 3) == 3 && ParaRallyRules.ringSize(0, 0) == 1, "ring: the stick's size, at least its members, at least 1");
        boolean late = true;
        double[][] ring6 = new double[6][];
        for (int k = 0; k < 6; k++) ring6[k] = ParaRallyRules.slot(k, ParaRallyRules.ringSize(6, 1), 0, 0, 0.3);
        for (int i = 0; i < 6; i++) for (int j = i + 1; j < 6; j++) if (Math.hypot(ring6[i][0] - ring6[j][0], ring6[i][1] - ring6[j][1]) < 1.2) late = false;
        ok(late, "ring laid out when 1 is down and 5 still in the air: the 5 late slots apart from the first and each other");
        // ---------------- stuck / progress
        ok(ParaRallyRules.improved(10, 9) && !ParaRallyRules.improved(10, 9.1), "progress = 1 block closer than the best");
        ok(!ParaRallyRules.stuck(199) && ParaRallyRules.stuck(200), "stuck after 200 ticked ticks without progress");
        // ---------------- climb (user 8.2-2)
        ok(!ParaRallyRules.climbable(1, true) && ParaRallyRules.climbable(2, true) && ParaRallyRules.climbable(3, true) && ParaRallyRules.climbable(4, true), "climb walls 2..4 high");
        ok(!ParaRallyRules.climbable(5, true) && !ParaRallyRules.climbable(6, true), "no climb over 4 (6-block wall: stuck -> LOST)");
        ok(!ParaRallyRules.climbable(3, false), "no climb onto a top he cannot stand on");
        ok(ParaRallyRules.climbTimeout(3) == 40 && ParaRallyRules.climbTimeout(4) == 47, "climb timeout = h / 0.15 + 20 ticks");
        // ---------------- done
        ok(ParaRallyRules.done(new int[]{ParaRallyRules.AT, ParaRallyRules.LOST, ParaRallyRules.DEAD, ParaRallyRules.GONE}), "done: all terminal (AT / LOST / DEAD / GONE)");
        ok(!ParaRallyRules.done(new int[]{ParaRallyRules.AT, ParaRallyRules.MOVE}), "not done while one moves");
        ok(!ParaRallyRules.done(new int[]{ParaRallyRules.AT, ParaRallyRules.ROLL}) && !ParaRallyRules.done(new int[]{ParaRallyRules.GATHER}) && !ParaRallyRules.done(new int[]{ParaRallyRules.AIR}), "not done while one rolls / gathers / is in the air");
        ok(ParaRallyRules.done(new int[]{ParaRallyRules.DEAD, ParaRallyRules.DEAD}), "all dead: done");
        // ---------------- owner / wake
        ok(ParaRallyRules.ownerCounts(500, 400, -1) && ParaRallyRules.ownerCounts(7000, 400, 1500), "owner counts: down after the first exit, within RALLY_KEEP of the close");
        ok(!ParaRallyRules.ownerCounts(300, 400, -1) && !ParaRallyRules.ownerCounts(9000, 400, 1500) && !ParaRallyRules.ownerCounts(M, 400, -1), "owner does not count: before the first exit / long after / never down");
        ok(ParaRallyRules.wake(true, false, true, 8) && !ParaRallyRules.wake(true, false, true, 9) && !ParaRallyRules.wake(true, false, false, 3) && !ParaRallyRules.wake(true, true, true, 3) && !ParaRallyRules.wake(false, false, true, 3), "wake: IDLE, not gathering, owner on foot within 8");
        // ---------------- head count groups (M1)
        ok(ParaRallyRules.group(true, true, true, true, true, true) == ParaRallyRules.G_DEAD, "group: dead first");
        ok(ParaRallyRules.group(false, true, false, true, true, false) == ParaRallyRules.G_CARRIER, "group: a carrier before the rest");
        ok(ParaRallyRules.group(false, false, true, true, false, true) == ParaRallyRules.G_SEAT, "group: seated before rally member");
        ok(ParaRallyRules.group(false, false, false, true, true, false) == ParaRallyRules.G_RALLY, "group: a member counted once (not again as JUMPED)");
        ok(ParaRallyRules.group(false, false, false, false, true, false) == ParaRallyRules.G_JUMPED, "group: JUMPED, not a member");
        ok(ParaRallyRules.group(false, false, false, false, false, false) == ParaRallyRules.G_AIR && ParaRallyRules.group(false, false, false, false, false, true) == ParaRallyRules.G_GROUND, "group: in no table - air / ground");
        ok(ParaRallyRules.conserved(6, new int[]{1, 0, 2, 3, 0, 0, 0}) && !ParaRallyRules.conserved(6, new int[]{1, 0, 2, 2, 0, 0, 0}), "conserved: the groups add up to n");
        // ---------------- door (H1): the heads all at the door early - exits T+6, T+26, ...
        long T = 1000, last = M, inDoorSince = M; int k = 0; List<Long> exits = new ArrayList<>();
        for (long now = T; now < T + 200 && exits.size() < 6; now++) {
            if (inDoorSince == M && ParaRallyRules.doorStand(now, last, ParaJumpRules.JUMP_GAP)) inDoorSince = now;
            boolean gate = last == M || now - last >= ParaJumpRules.JUMP_GAP;
            if (gate && ParaRallyRules.doorGo(now, inDoorSince)) { exits.add(now - T); last = now; inDoorSince = M; }
        }
        ok(exits.equals(List.of(6L, 26L, 46L, 66L, 86L, 106L)), "door: exits T+6, T+26, T+46, T+66, T+86, T+106 " + exits);
        // ---------------- HOOK_UP after STAND_UP (M3), sweep (M2)
        ok(ParaRallyRules.mayHookUp(ParaJumpAct.NONE, 5, M), "hook up from NONE");
        ok(!ParaRallyRules.mayHookUp(ParaJumpAct.STAND_UP, 109, 100) && ParaRallyRules.mayHookUp(ParaJumpAct.STAND_UP, 110, 100), "hook up only once STAND_UP played out (" + ParaJumpPoses.STAND_UP_TICKS + " t)");
        ok(!ParaRallyRules.mayHookUp(ParaJumpAct.IN_DOOR, 500, 100) && !ParaRallyRules.mayHookUp(ParaJumpAct.HOOK_UP, 500, 100), "no hook up over IN_DOOR / again");
        ok(ParaRallyRules.sweep(ParaJumpAct.HOOK_UP, false, false, false, false) == ParaJumpAct.NONE && ParaRallyRules.sweep(ParaJumpAct.IN_DOOR, true, false, false, false) == ParaJumpAct.NONE, "sweep: door acts off a carrier / without a jump order -> NONE");
        ok(ParaRallyRules.sweep(ParaJumpAct.IN_DOOR, true, true, false, false) == ParaJumpAct.IN_DOOR, "sweep: keeps IN_DOOR on his carrier with a jump order");
        ok(ParaRallyRules.sweep(ParaJumpAct.GATHER, false, false, false, false) == ParaJumpAct.NONE && ParaRallyRules.sweep(ParaJumpAct.LAND_ROLL, false, false, true, false) == ParaJumpAct.LAND_ROLL, "sweep: roll / gather only while he rolls / gathers");
        ok(ParaRallyRules.sweep(ParaJumpAct.CLIMB, false, false, false, false) == ParaJumpAct.NONE && ParaRallyRules.sweep(ParaJumpAct.CLIMB, false, false, false, true) == ParaJumpAct.CLIMB, "sweep: CLIMB only while climbing");
        ok(ParaRallyRules.stale(100, 100 + ParaRallyRules.RALLY_KEEP + 1) && !ParaRallyRules.stale(100, 100 + ParaRallyRules.RALLY_KEEP) && !ParaRallyRules.stale(M, 99999), "stale: nobody ticked for RALLY_KEEP -> close");
        // ---------------- the gather, walked (6 landers 40 apart along x, owner down last at x = 260): hold, walk, never teleport
        boolean old = Boolean.getBoolean("old");
        int n = 6; double[] px = new double[n], pz = new double[n]; long[] down = new long[n]; boolean[] alive = new boolean[n], fl = new boolean[n];
        for (int i = 0; i < n; i++) { px[i] = 40 * i; pz[i] = 0; down[i] = 20 * i; alive[i] = true; fl[i] = true; }
        int r = ParaRallyRules.pickRally(alive, fl, down);
        double ownerX = 260, ownerZ = 0; long hold = ParaJumpPoses.LAND_ROLL_TICKS + ParaJumpPoses.GATHER_TICKS;
        boolean teleport = false, held = true, allAt = true; double speed = 0.26;
        for (int i = 0; i < n; i++) {
            double[] sl = ParaRallyRules.slot(i, n, px[r], pz[r], 0);
            double x0 = px[i], z0 = pz[i], cx = x0, cz = z0;
            for (long t = 1; t < 4000; t++) {
                double nx = cx, nz = cz;
                if (old) {                                            // PA-2: FOLLOW at once; > 32 from the owner on the ground -> set down beside him
                    if (Math.hypot(ownerX - cx, ownerZ - cz) > 32) { nx = ownerX + 1.5; nz = ownerZ + 1.5; }
                } else if (t > hold) {
                    double[] l = ParaRallyRules.leg(cx, cz, sl[0], sl[1]);
                    double dx = l[0] - cx, dz = l[1] - cz, d = Math.hypot(dx, dz);
                    if (d > 1e-9) { double st = Math.min(speed, d); nx = cx + dx / d * st; nz = cz + dz / d * st; }
                } else if (Math.hypot(cx - x0, cz - z0) > 0.3) held = false;
                if (Math.hypot(nx - cx, nz - cz) > 4) teleport = true;
                if (t <= hold && Math.hypot(nx - x0, nz - z0) > 0.3) held = false;
                cx = nx; cz = nz;
            }
            if (!ParaRallyRules.arrived(Math.hypot(sl[0] - cx, sl[1] - cz))) allAt = false;
        }
        ok(held && allAt && !teleport, "gather: still for " + hold + " t after landing, then all walk to their slots, no teleport (regression: PA-2's landing fails this)");
        System.out.println("RESULT pass=" + pass + " fail=" + fail);
    }
}
'''

MUT = [
    ("u1118 owner never decides", "ParaRallyRules.java", "return ownerJumped ? RALLY_OWNER : RALLY_FIRST;", "return RALLY_FIRST;"),
    ("u1118 owner's water landing counts", "ParaRallyRules.java", "return landedFlat || steadyTicks >= STEADY_TICKS;", "return true;"),
    ("u1118 steady ignores liquid", "ParaRallyRules.java", "return onGround && !inLiquid && flat ? ticks + 1 : 0;", "return onGround && flat ? ticks + 1 : 0;"),
    ("N2 never gives up", "ParaRallyRules.java", "return unsteadyTicks >= OWNER_UNSTEADY_MAX;", "return false;"),
    ("N2 counts under the canopy", "ParaRallyRules.java", "return !underCanopy && ticking ? ticks + 1 : ticks;", "return ticking ? ticks + 1 : ticks;"),
    ("N2 counts unticked", "ParaRallyRules.java", "return !underCanopy && ticking ? ticks + 1 : ticks;", "return !underCanopy ? ticks + 1 : ticks;"),
    ("m2 unknown jumper is dead (old)", "ParaRallyRules.java", "if (!jumperKnown) return LAND_WAIT;", "if (!jumperKnown) return LAND_DEAD;"),
    ("m2 dead jumper waits", "ParaRallyRules.java", "if (!alive) return LAND_DEAD;", "if (!alive) return LAND_WAIT;"),
    ("rally-latest-lander", "ParaRallyRules.java", "landedAt[i] < landedAt[best]", "landedAt[i] > landedAt[best]"),
    ("rally-dead-not-skipped", "ParaRallyRules.java", "if (!alive[i] || !flat[i] ||", "if (!flat[i] ||"),
    ("rally-not-flat-taken", "ParaRallyRules.java", "if (!alive[i] || !flat[i] ||", "if (!alive[i] ||"),
    ("flat-leaves-ok", "ParaRallyRules.java", "if (!solidTop || liquid || leaves) return false;", "if (!solidTop || liquid) return false;"),
    ("flat-tree-ok", "ParaRallyRules.java", "if (Math.abs(noLeavesY - feetY) > 1) return false;", ""),
    ("flat-slope-ok", "ParaRallyRules.java", "for (int y : neighbourY) if (Math.abs(y - feetY) > 1) return false;", ""),
    ("slot-radius-zero", "ParaRallyRules.java", "return Math.max(SLOT_R_MIN, n * SLOT_GAP / (2 * Math.PI));", "return 0;"),
    ("leg-not-cut", "ParaRallyRules.java", "if (d <= LEG || d == 0) return new double[]{tx, tz};", "if (true) return new double[]{tx, tz};"),
    ("stuck-reversed", "ParaRallyRules.java", "return tickedSinceProgress >= STUCK_TICKS;", "return tickedSinceProgress < STUCK_TICKS;"),
    ("done-ignores-move", "ParaRallyRules.java", "return phase == AT || phase == LOST || phase == DEAD || phase == GONE;", "return phase == AT || phase == LOST || phase == DEAD || phase == GONE || phase == MOVE;"),
    ("owner-window-open", "ParaRallyRules.java", "return doneAt < 0 || ownerLandedAt - doneAt <= RALLY_KEEP;", "return true;"),
    ("wake-ignores-foot", "ParaRallyRules.java", "return idle && !busy && ownerOnFoot && d <= WAKE;", "return idle && !busy && d <= WAKE;"),
    ("climb-any-height", "ParaRallyRules.java", "&& wallHeight <= MAX_CLIMB;", ";"),
    ("group-member-before-seat", "ParaRallyRules.java", "        if (seated) return G_SEAT;\n        if (member) return G_RALLY;", "        if (member) return G_RALLY;\n        if (seated) return G_SEAT;"),
    ("door-waits-whole-gap", "ParaRallyRules.java", "now - lastJumpAt >= jumpGap - ParaJumpAct.DOOR_MIN_TICKS", "now - lastJumpAt >= jumpGap"),
    ("hookup-cuts-standup", "ParaRallyRules.java", "&& now - since >= ParaJumpPoses.STAND_UP_TICKS", ""),
    ("sweep-keeps-door", "ParaRallyRules.java", "&& !(jumpOrder && onCarrier)) return ParaJumpAct.NONE;", "&& false) return ParaJumpAct.NONE;"),
    ("pushed-while-gathering", "ParaJumpAct.java", "return a == LAND_ROLL || a == GATHER;", "return a == LAND_ROLL;"),
    ("approach-never", "ParaRallyRules.java", "return d > AT_R && d <= APPROACH;", "return false;"),
    ("approach-whole-way", "ParaRallyRules.java", "return d > AT_R && d <= APPROACH;", "return d > AT_R;"),
    ("ring-members-only", "ParaRallyRules.java", "return Math.max(1, Math.max(expected, members));", "return Math.max(1, members);"),
    ("stale-never", "ParaRallyRules.java", "return lastTickedAt != Long.MIN_VALUE && now - lastTickedAt > RALLY_KEEP;", "return false;"),
]


def run(srcs, extra=()):
    d = tempfile.mkdtemp(prefix="rallytest")
    try:
        files = []
        for rel, text in srcs.items():
            p = os.path.join(d, "src/com/yourname/radaraddon", rel)
            os.makedirs(os.path.dirname(p), exist_ok=True)
            open(p, "w", encoding="utf-8").write(text)
            files.append(p)
        h = os.path.join(d, "src/RallyTest.java")
        open(h, "w").write(HARNESS)
        out = os.path.join(d, "out")
        c = subprocess.run(["javac", "-nowarn", "-encoding", "UTF-8", "-d", out, *files, h], capture_output=True, text=True)
        if c.returncode != 0:
            return None, c.stdout + c.stderr
        r = subprocess.run(["java", *extra, "-cp", out, "RallyTest"], capture_output=True, text=True, timeout=300)
        return r.stdout, r.stderr
    finally:
        shutil.rmtree(d, ignore_errors=True)


def failed(out):
    m = re.search(r"RESULT pass=(\d+) fail=(\d+)", out or "")
    return m is None or int(m.group(2)) > 0


def main():
    base = {rel: open(os.path.join(J, rel), encoding="utf-8").read() for rel in SRC}
    imports = re.findall(r"^import ([\w.]+);", base["para/ParaRallyRules.java"], re.M)
    if "--old-landing" in sys.argv:
        o, e = run(base, ("-Dold=true",))
        print(o or e)
        print("REGRESSION old landing (PA-2: FOLLOW at once, teleport past 32):", "fails as expected" if failed(o) else "PASSES (bad)")
        return
    o, e = run(base)
    if o is None:
        print(e)
        sys.exit(2)
    print(o, end="")
    print("SOURCE ParaRallyRules imports: " + (", ".join(imports) if imports else "none (pure)"))
    if "--mutate" in sys.argv:
        killed = 0
        for name, f, a, b in MUT:
            t = dict(base)
            key = "para/" + f
            if a not in t[key]:
                print("MUTATION anchor missing:", name)
                continue
            t[key] = t[key].replace(a, b, 1)
            mo, me = run(t)
            k = failed(mo)
            killed += k
            print(("KILLED  " if k else "SURVIVED ") + name)
        print("MUTATIONS killed=%d/%d" % (killed, len(MUT)))
    if failed(o) or imports:
        sys.exit(1)


if __name__ == "__main__":
    main()
