"""CREW-P1 (docs/ai/tasks/2026-11-17-crew-p1-npc.md, acceptance 1-3, 8f, 8g, 8h, 9c, 9d): offline tests of the crew rules.

Compiles the REAL pure classes from src/main/java/com/yourname/radaraddon/crew/ (CrewRules, CrewApproach, CrewSeatAssign,
CrewBoardState, CrewSeatCheck; no Minecraft types) with a Java test main and runs it.
  (default)  : run the checks on the working tree -> all must pass
  --mutate   : apply each source mutation to a copy, recompile, run -> every mutation must be KILLED (some check fails)
  --only=NAME: run just the mutation(s) whose name contains NAME (shows the failing checks = regression demo, acceptance 3)
Source contract (9c): inside crew/, only CrewTaovBridge may import com.verr1 (TAOV).
CREW-P3S (docs/ai/tasks/2026-11-18-crew-p3s-scope.md 4.1): manual traverse in mount-local angles, the manual lay point
(sight + dir x RangeZero), the optics clamp, the four sight-state exits; layer contract: crew/client may use only
cannon.CannonScopeAttachments / cannon.CannonScopeBallistics / client.CannonScopeOptics of the scope classes, and nothing
under crew/ ever occupies the scope (CannonScopeOccupancy.tryOccupy / CannonScopeClientController never referenced).
Offline harness only: "harness passes", never "game verified".
"""
import os
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
PKG = os.path.join(ROOT, "src", "main", "java", "com", "yourname", "radaraddon", "crew")
REAL = ["CrewRules.java", "CrewApproach.java", "CrewSeatAssign.java", "CrewBoardState.java", "CrewSeatCheck.java",
        "CrewSeatCandidate.java", "CrewSeatVerdict.java", "CrewAssignSeat.java", "CrewAssignCrew.java", "CrewAssignPick.java",
        "CrewBoardIn.java", "CrewBoardOut.java", "CrewMoves.java", "CrewDriveIntent.java", "CrewDriveRules.java",
        "CrewCommandRules.java", "CrewWheelModel.java", "CrewGunIntent.java", "CrewGunRules.java", "CrewAmmoRules.java",
        "CrewGunOptics.java", "CrewGunOpticsCache.java", "CrewGunSightBook.java",
        # CREW-P3T part B: the turret gunner's pure rules / hold (crew/backend) and TURRET's lease they run over (pure)
        "backend/TurretCrewRules.java", "backend/TurretCrewHold.java", "../turret/TurretLease.java", "../turret/TurretLeaseRules.java",
        # user 11-18: the crew's eye on a turret - where the barrel leaves it
        "backend/TurretEyeRules.java",
        # user 11-19: the crew sight's look (what it hides, the bore mark, the round field's edge) and third-person control
        "CrewSightRules.java",
        # user 11-19: the predicted impact - the round's flight stepped as the fire control's solver
        "CrewTrajectory.java",
        # CREW-L1 (PL-027): the carousel autoloader's load cycle
        "backend/CrewAutoloaderRules.java",
        # CREW-L1 v3 (user 11-18, T-72 / T-90 reference): where every part is, and the clipping self-check's sample points
        "backend/CrewAutoloaderGeom.java", "backend/CrewAutoloaderCheck.java",
        # CREW-DES-1 (user 11-24): the commander's designation
        "CrewDesignateRules.java"]

HARNESS = r'''
import com.yourname.radaraddon.crew.*;
import com.yourname.radaraddon.crew.backend.TurretCrewHold;
import com.yourname.radaraddon.crew.backend.TurretCrewRules;
import com.yourname.radaraddon.crew.backend.TurretEyeRules;
import com.yourname.radaraddon.crew.backend.CrewAutoloaderRules;
import com.yourname.radaraddon.crew.backend.CrewAutoloaderGeom;
import com.yourname.radaraddon.crew.backend.CrewAutoloaderCheck;
import com.yourname.radaraddon.turret.TurretLease;
import com.yourname.radaraddon.turret.TurretLeaseRules;
import java.util.*;

public class CrewChecks {
  static int pass, fail;
  static void ok(boolean c, String m){ if(c) pass++; else { fail++; System.out.println("FAIL " + m); } }
  static boolean near(double a, double b){ return Math.abs(a-b) < 1e-6; }
  static UUID u(int i){ return new UUID(0, i); }
  static double[] p(double x, double y, double z){ return new double[]{x, y, z}; }

  static CrewBoardIn in(long now, long since, double horiz, double h, double toSeat, double speed, boolean mine,
                              boolean ownerOk, boolean onShip, boolean loaded, boolean alive, boolean found, boolean free){
    return new CrewBoardIn(now, since, horiz, h, toSeat, speed, mine, ownerOk, onShip, loaded, alive, found, free);
  }
  /** P1b: now, speed, lastProgress, queued, replans, routeReady, onHull, atGoal, mine, seatFree; seat 5 m away, approach found */
  static CrewBoardIn rt(long now, double speed, long lastProgress, boolean queued, int replans, boolean ready, boolean onHull, boolean atGoal, boolean mine, boolean free){
    return new CrewBoardIn(now, 900, 9, 0, 5, speed, mine, true, false, true, true, true, free, lastProgress, queued, replans, ready, onHull, atGoal, ready, false, false);
  }
  /** drill: now, lastProgress, atSlot, groupReady, mine */
  static CrewBoardIn fm(long now, long lastProgress, boolean atSlot, boolean groupReady, boolean mine){
    return new CrewBoardIn(now, 900, 9, 0, 5, 0, mine, true, false, true, true, true, true, lastProgress, false, 0, false, false, false, false, atSlot, groupReady);
  }
  static CrewBoardIn rtFar(long now, double speed, long lastProgress, boolean queued, int replans){
    return new CrewBoardIn(now, 900, 9, 0, 30, speed, true, true, false, true, true, true, true, lastProgress, queued, replans, false, false, false, false, false, false);
  }
  static CrewBoardIn walk(long now, double horiz, double toSeat){ return in(now, 0, horiz, 0, toSeat, 0, true, true, false, true, true, true, true); }

  /** CREW-P3T: a stand-in turret (its own real TurretLease) and the calls the hold makes on it, in order. */
  static final class T {
    final String name; final TurretLease lease = new TurretLease(); boolean removed, gun = true, active = true, stowing;
    T(String n){ name = n; }
  }
  static final List<String> CALLS = new ArrayList<>();
  static final TurretCrewHold.Ops<T> OPS = new TurretCrewHold.Ops<T>() {
    public boolean gone(T r){ return r.removed; }
    public boolean hasGun(T r){ return r.gun; }
    public void hold(T r, long now){ CALLS.add("hold " + r.name); TurretLeaseRules.hold(r.lease, TurretLease.CREW, now, r.active, r.stowing); }
    public void haltRing(T r){ CALLS.add("haltRing " + r.name); r.lease.release(TurretLease.CREW); }
    public void haltGun(T r){ CALLS.add("haltGun " + r.name); r.lease.release(TurretLease.CREW); }
  };
  static int count(String c){ int n = 0; for (String x : CALLS) if (x.equals(c)) n++; return n; }

  public static void main(String[] a){
    // ---------------- CrewRules
    ok(CrewRules.recruitCode(1000, 0, 0) == CrewRules.RECRUIT_OK, "first recruit ok");
    ok(CrewRules.recruitCode(1000, 900, 0) == CrewRules.RECRUIT_COOLDOWN, "cooldown 30 s");
    ok(CrewRules.recruitCode(1500, 900, 0) == CrewRules.RECRUIT_OK, "cooldown over after 600 t");
    ok(CrewRules.recruitCode(1500, 900, 6) == CrewRules.RECRUIT_FULL, "6 alive = full");
    ok(CrewRules.recruitCode(1500, 900, 5) == CrewRules.RECRUIT_OK, "5 alive ok");
    ok(CrewRules.inWorld(p(100, 64, -40)) && !CrewRules.inWorld(p(28_700_000, 64, 28_700_000)), "inWorld rejects shipyard");
    ok(!CrewRules.inWorld(p(Double.NaN, 0, 0)) && !CrewRules.inWorld((double[]) null), "inWorld rejects NaN / null");
    ok(CrewRules.immuneWhileSeated("minecraft:in_wall") && CrewRules.immuneWhileSeated("cramming") && CrewRules.immuneWhileSeated("minecraft:fall"),
       "seated: in_wall / cramming / fall ignored");
    ok(!CrewRules.immuneWhileSeated("minecraft:generic_kill") && !CrewRules.immuneWhileSeated("minecraft:explosion")
       && !CrewRules.immuneWhileSeated(null), "seated: generic_kill / explosion still hurt");
    ok(near(CrewRules.relocateThreshold(0, 20), 3.0), "threshold 3 m when parked");
    ok(near(CrewRules.relocateThreshold(10, 20), 13.0), "threshold grows with speed x time (10 m/s, 1 s)");
    ok(near(CrewRules.relocateThreshold(Double.NaN, 20), 3.0) && near(CrewRules.relocateThreshold(-5, 20), 3.0), "bad speed = parked");

    // code review 2: the entity is the truth on join
    ok(CrewRules.joinVerdict(true, false, 6) == CrewRules.JOIN_KEEP, "on the roster -> stays");
    ok(CrewRules.joinVerdict(false, false, 3) == CrewRules.JOIN_READD, "owned, roster lost it (crash), room -> back on the roster");
    ok(CrewRules.joinVerdict(false, false, 6) == CrewRules.JOIN_REMOVE, "roster lost it but owner already has 6 -> removed (cap holds)");
    ok(CrewRules.joinVerdict(false, true, 0) == CrewRules.JOIN_REMOVE, "dismissed while unloaded -> removed");
    ok(CrewRules.joinVerdict(true, true, 1) == CrewRules.JOIN_REMOVE, "dismissed wins over a stale roster entry");

    // ---------------- CrewApproach (box x 0..4, z 0..6)
    double[] mn = p(0, 64, 0), mx = p(4, 66, 6);
    double[] ap = CrewApproach.approach(mn, mx, p(0.5, 65, 3));
    ok(ap != null && near(ap[0], -2) && near(ap[1], 3), "seat near -x side -> leave via -x, 2 m out");
    ap = CrewApproach.approach(mn, mx, p(3.5, 65, 3));
    ok(ap != null && near(ap[0], 6) && near(ap[1], 3), "seat near +x side -> +x");
    ap = CrewApproach.approach(mn, mx, p(2, 65, 0.5));
    ok(ap != null && near(ap[0], 2) && near(ap[1], -2), "seat near -z side -> -z");
    ap = CrewApproach.approach(mn, mx, p(2, 65, 5.5));
    ok(ap != null && near(ap[0], 2) && near(ap[1], 8), "seat near +z side -> +z");
    ap = CrewApproach.approach(mn, mx, p(0.2, 65, 0.2));
    ok(ap != null && near(ap[0], -2) && near(ap[1], 0.2), "corner seat: deterministic tie -> -x");
    ap = CrewApproach.approach(mn, mx, p(-5, 65, 3));
    ok(ap != null && near(ap[0], -2) && near(ap[1], 3), "seat outside the widened box -> clamp onto it");
    ok(CrewApproach.approach(mn, mx, p(28_700_000, 65, 3)) == null, "shipyard seat -> null");
    ok(CrewApproach.approach(p(28_700_000, 64, 0), mx, p(1, 65, 1)) == null, "shipyard box -> null");
    double[][] cs = CrewApproach.candidates(mn, mx);
    ok(cs != null && cs.length == 4 && near(cs[0][0], -2) && near(cs[1][0], 6) && near(cs[2][1], -2) && near(cs[3][1], 8), "4 fallback candidates");

    // ---------------- CrewSeatAssign
    long now = 1000;
    List<CrewAssignSeat> seats = new ArrayList<>();
    seats.add(new CrewAssignSeat(CrewSeatAssign.ROLE_COMMANDER, 2, 66, 2, p(2, 66, 2), false, null, 0));
    seats.add(new CrewAssignSeat(CrewSeatAssign.ROLE_DRIVER, 1, 65, 5, p(1, 65, 5), false, null, 0));
    seats.add(new CrewAssignSeat(CrewSeatAssign.ROLE_GUNNER, 3, 66, 3, p(3, 66, 3), false, null, 0));
    List<CrewAssignCrew> crew = new ArrayList<>();
    crew.add(new CrewAssignCrew(u(1), p(10, 64, 10)));
    crew.add(new CrewAssignCrew(u(2), p(1, 64, 8)));
    crew.add(new CrewAssignCrew(u(3), p(20, 64, 20)));
    List<CrewAssignPick> picks = CrewSeatAssign.assign(seats, crew, now);
    ok(picks.size() == 3, "3 seats 3 crew -> 3 picks");
    ok(picks.get(0).seat() == 1 && picks.get(0).crew().equals(u(2)), "driver first, nearest crew");
    ok(picks.get(1).seat() == 2 && picks.get(2).seat() == 0, "order driver -> gunner -> commander");
    Set<UUID> once = new HashSet<>(); boolean dup = false; for (CrewAssignPick k : picks) dup |= !once.add(k.crew());
    ok(!dup, "one crew member never gets two seats");
    List<CrewAssignPick> p2 = CrewSeatAssign.assign(seats, crew, now);
    ok(p2.equals(picks), "deterministic");
    // two crew, three seats -> only the first two seats in order
    List<CrewAssignPick> few = CrewSeatAssign.assign(seats, crew.subList(0, 2), now);
    ok(few.size() == 2 && few.get(0).seat() == 1 && few.get(1).seat() == 2, "fewer crew than seats: fill in order, no dup");
    once.clear(); dup = false; for (CrewAssignPick k : few) dup |= !once.add(k.crew());
    ok(!dup, "fewer crew: no dup");
    // occupied and live reservation skipped; expired reservation reusable
    List<CrewAssignSeat> s2 = new ArrayList<>();
    s2.add(new CrewAssignSeat(CrewSeatAssign.ROLE_DRIVER, 1, 65, 5, p(1, 65, 5), true, null, 0));
    s2.add(new CrewAssignSeat(CrewSeatAssign.ROLE_GUNNER, 3, 66, 3, p(3, 66, 3), false, u(99), now + 100));
    s2.add(new CrewAssignSeat(CrewSeatAssign.ROLE_COMMANDER, 2, 66, 2, p(2, 66, 2), false, u(98), now - 1));
    List<CrewAssignPick> p3 = CrewSeatAssign.assign(s2, crew, now);
    ok(p3.size() == 1 && p3.get(0).seat() == 2, "occupied + live reservation skipped, expired reservation reused");
    // our member already holding a live reservation keeps it, is not given another
    List<CrewAssignSeat> s3 = new ArrayList<>();
    s3.add(new CrewAssignSeat(CrewSeatAssign.ROLE_DRIVER, 1, 65, 5, p(1, 65, 5), false, null, 0));
    s3.add(new CrewAssignSeat(CrewSeatAssign.ROLE_GUNNER, 3, 66, 3, p(3, 66, 3), false, u(2), now + 100));
    List<CrewAssignPick> p4 = CrewSeatAssign.assign(s3, crew, now);
    boolean keeps = false, other = false;
    for (CrewAssignPick k : p4) { if (k.seat() == 1 && k.crew().equals(u(2))) keeps = true; if (k.seat() == 0 && k.crew().equals(u(2))) other = true; }
    ok(keeps && !other && p4.size() == 2, "reservation holder in group keeps its seat, not given a second");
    // 9d: our crew + TAOV crew (just more ids) boarding together never share a seat
    List<CrewAssignCrew> mixed = new ArrayList<>(crew);
    mixed.add(new CrewAssignCrew(new UUID(7, 7), p(2, 64, 3)));
    List<CrewAssignPick> p5 = CrewSeatAssign.assign(seats, mixed, now);
    Set<Integer> seatOnce = new HashSet<>(); once.clear(); dup = false;
    for (CrewAssignPick k : p5) dup |= !once.add(k.crew()) | !seatOnce.add(k.seat());
    ok(p5.size() == 3 && !dup, "mixed groups: no seat or crew used twice");
    ok(CrewSeatAssign.assign(seats, List.of(), now).isEmpty() && CrewSeatAssign.assign(List.of(), crew, now).isEmpty(), "empty inputs");

    // ---------------- CrewBoardState
    CrewBoardOut o;
    o = CrewBoardState.step(CrewBoardState.WALK, walk(10, 5, 9));
    ok(o.state() == CrewBoardState.WALK && o.action() == CrewBoardState.A_MOVE, "walking");
    o = CrewBoardState.step(CrewBoardState.WALK, walk(10, 1.2, 9));
    ok(o.state() == CrewBoardState.CLIMB && o.restartClock(), "arrived -> climb");
    o = CrewBoardState.step(CrewBoardState.WALK, in(10, 0, 1.2, 3.5, 9, 0, true, true, false, true, true, true, true));
    ok(o.state() == CrewBoardState.WALK, "horizontally there but 3.5 m off in height -> not arrived");
    o = CrewBoardState.step(CrewBoardState.WALK, walk(400, 5, 7));
    ok(o.state() == CrewBoardState.CLIMB, "timeout, seat within 8 m -> board directly");
    o = CrewBoardState.step(CrewBoardState.WALK, walk(400, 5, 20));
    ok(o.state() == CrewBoardState.FOLLOW && o.action() == CrewBoardState.A_GIVE_UP_FAR, "timeout, far -> give up, follow");
    o = CrewBoardState.step(CrewBoardState.WALK, walk(399, 5, 20));
    ok(o.state() == CrewBoardState.WALK, "not yet timed out");
    o = CrewBoardState.step(CrewBoardState.WALK, in(10, 0, 5, 0, 9, 0, true, true, false, true, true, false, true));
    ok(o.action() == CrewBoardState.A_GIVE_UP_NO_SPOT, "no standable approach, seat 9 m away -> give up");
    // code review 3: afloat / on a bridge: no standable approach but the seat is near -> board directly
    o = CrewBoardState.step(CrewBoardState.WALK, in(10, 0, Double.NaN, Double.NaN, 2, 0, true, true, false, true, true, false, true));
    ok(o.state() == CrewBoardState.CLIMB && o.restartClock() && o.action() == CrewBoardState.A_NONE, "no approach, seat 2 m away -> climb directly");
    o = CrewBoardState.step(CrewBoardState.WALK, in(10, 0, Double.NaN, Double.NaN, 8, 0, true, true, false, true, true, false, true));
    ok(o.state() == CrewBoardState.CLIMB, "no approach, seat exactly 8 m -> climb (same reach as the walk timeout)");
    o = CrewBoardState.step(CrewBoardState.WALK, in(10, 0, Double.NaN, Double.NaN, Double.NaN, 0, true, true, false, true, true, false, true));
    ok(o.action() == CrewBoardState.A_GIVE_UP_NO_SPOT, "no approach, seat distance unknown -> give up (never climb blind)");
    o = CrewBoardState.step(CrewBoardState.CLIMB, in(29, 20, 1, 0, 2, 0, true, true, false, true, true, true, true));
    ok(o.state() == CrewBoardState.CLIMB && o.action() == CrewBoardState.A_NONE, "climbing takes 10 t (9 t in: still climbing)");
    o = CrewBoardState.step(CrewBoardState.CLIMB, in(30, 20, 1, 0, 2, 0.5, true, true, false, true, true, true, true));
    ok(o.state() == CrewBoardState.SEATED && o.action() == CrewBoardState.A_SIT, "climb done, slow vehicle -> sit");
    o = CrewBoardState.step(CrewBoardState.CLIMB, in(30, 20, 1, 0, 2, 3.0, true, true, false, true, true, true, true));
    ok(o.state() == CrewBoardState.CLIMB && o.action() == CrewBoardState.A_WAIT_STOP, "vehicle moving > 1 m/s -> wait");
    o = CrewBoardState.step(CrewBoardState.CLIMB, in(30, 20, 1, 0, 2, Double.NaN, true, true, false, true, true, true, true));
    ok(o.action() == CrewBoardState.A_WAIT_STOP, "unknown speed -> wait (not sit)");
    o = CrewBoardState.step(CrewBoardState.CLIMB, in(30, 20, 1, 0, 2, 0, true, true, false, true, true, true, false));
    ok(o.action() == CrewBoardState.A_GIVE_UP_TAKEN && o.state() == CrewBoardState.FOLLOW, "seat taken meanwhile -> give up");
    o = CrewBoardState.step(CrewBoardState.WALK, in(10, 0, 5, 0, 9, 0, false, true, false, true, true, true, true));
    ok(o.action() == CrewBoardState.A_RELEASE, "reservation lost (expired / taken) -> release");
    o = CrewBoardState.step(CrewBoardState.CLIMB, in(30, 20, 1, 0, 2, 0, true, true, false, true, false, true, true));
    ok(o.action() == CrewBoardState.A_RELEASE, "died on the way -> reservation released");
    // 8g release paths
    o = CrewBoardState.step(CrewBoardState.WALK, in(10, 0, 5, 0, 9, 0, true, false, false, true, true, true, true));
    ok(o.action() == CrewBoardState.A_RELEASE && o.state() == CrewBoardState.IDLE, "owner logged out / other dimension / dead -> release, idle");
    o = CrewBoardState.step(CrewBoardState.WALK, in(10, 0, 5, 0, 9, 0, true, true, false, false, true, true, true));
    ok(o.action() == CrewBoardState.A_RELEASE && o.state() == CrewBoardState.FOLLOW, "seat chunk unloaded (owner fine) -> release, follow");
    ok(CrewBoardState.loadState(CrewBoardState.WALK) == CrewBoardState.FOLLOW && CrewBoardState.loadState(CrewBoardState.CLIMB) == CrewBoardState.FOLLOW
       && CrewBoardState.loadState(CrewBoardState.SEATED) == CrewBoardState.FOLLOW && CrewBoardState.loadState(CrewBoardState.IDLE) == CrewBoardState.IDLE
       && CrewBoardState.loadState(99) == CrewBoardState.FOLLOW, "load: only FOLLOW/IDLE kept, rest -> FOLLOW");
    ok(CrewBoardState.saveState(CrewBoardState.WALK) == CrewBoardState.FOLLOW && CrewBoardState.saveState(CrewBoardState.IDLE) == CrewBoardState.IDLE, "save: transient -> FOLLOW");
    // 8h owner on a ship -> unseated crew wait
    ok(CrewBoardState.restState(true, true) == CrewBoardState.IDLE && CrewBoardState.restState(true, false) == CrewBoardState.FOLLOW
       && CrewBoardState.restState(false, false) == CrewBoardState.IDLE, "owner on ship / gone -> idle, else follow");
    o = CrewBoardState.step(CrewBoardState.FOLLOW, in(10, 0, 0, 0, 0, 0, false, true, true, true, true, true, true));
    ok(o.state() == CrewBoardState.IDLE, "following crew stops when the owner sits on a ship");
    o = CrewBoardState.step(CrewBoardState.SEATED, in(10, 0, 0, 0, 0, 0, false, false, false, true, true, true, true));
    ok(o.state() == CrewBoardState.SEATED, "seated stays seated whatever the owner does");

    // ---------------- CrewSeatCheck (8f)
    double[] ref = p(100, 65, 100);
    List<CrewSeatCandidate> none = List.of();
    CrewSeatVerdict r;
    r = CrewSeatCheck.check(CrewSeatCheck.PRESENT, none, ref, 3, 1);
    ok(r.action() == CrewSeatCheck.KEEP && r.misses() == 0, "present -> keep, misses reset");
    r = CrewSeatCheck.check(CrewSeatCheck.UNLOADED, none, ref, 3, 1);
    ok(r.action() == CrewSeatCheck.KEEP && r.misses() == 1, "unloaded -> keep, not counted");
    r = CrewSeatCheck.check(CrewSeatCheck.ABSENT, none, ref, 3, 0);
    ok(r.action() == CrewSeatCheck.MISS && r.misses() == 1, "one miss does not kill");
    r = CrewSeatCheck.check(CrewSeatCheck.ABSENT, none, ref, 3, 1);
    ok(r.action() == CrewSeatCheck.DIE && r.misses() == 2, "second miss in a row kills");
    List<CrewSeatCandidate> cand = List.of(new CrewSeatCandidate(p(101, 65, 100.5), false));
    r = CrewSeatCheck.check(CrewSeatCheck.ABSENT, cand, ref, 3, 1);
    ok(r.action() == CrewSeatCheck.MOVE && r.target() == 0 && r.misses() == 0, "same id seat 1.1 m away (VS assembly) -> move there");
    List<CrewSeatCandidate> far = List.of(new CrewSeatCandidate(p(110, 65, 100), false));
    r = CrewSeatCheck.check(CrewSeatCheck.ABSENT, far, ref, 3, 0);
    ok(r.action() == CrewSeatCheck.MISS, "same id seat 10 m away (blueprint copy) -> not ours");
    r = CrewSeatCheck.check(CrewSeatCheck.ABSENT, far, ref, CrewRules.relocateThreshold(10, 20), 0);
    ok(r.action() == CrewSeatCheck.MOVE, "ship disassembled while driving 10 m/s, ref 1 s old -> threshold covers it");
    List<CrewSeatCandidate> twins = List.of(new CrewSeatCandidate(p(100.5, 65, 100), true),
                                                  new CrewSeatCandidate(p(101.5, 65, 100), false));
    r = CrewSeatCheck.check(CrewSeatCheck.ABSENT, twins, ref, 3, 0);
    ok(r.action() == CrewSeatCheck.MOVE && r.target() == 1, "same-id twin already holding a seat entity is skipped");
    List<CrewSeatCandidate> two = List.of(new CrewSeatCandidate(p(102.5, 65, 100), false),
                                                new CrewSeatCandidate(p(100.5, 65, 100), false));
    r = CrewSeatCheck.check(CrewSeatCheck.ABSENT, two, ref, 3, 0);
    ok(r.action() == CrewSeatCheck.MOVE && r.target() == 1, "nearest candidate chosen");
    r = CrewSeatCheck.check(CrewSeatCheck.ABSENT, List.of(new CrewSeatCandidate(p(28_700_000, 65, 100), false)), ref, 1e9, 0);
    ok(r.action() == CrewSeatCheck.MISS, "shipyard candidate point never matched");
    r = CrewSeatCheck.check(CrewSeatCheck.ABSENT, cand, p(28_700_000, 65, 100), 1e9, 0);
    ok(r.action() == CrewSeatCheck.MISS, "shipyard reference never matched");

    // ship gone (3.3b): hook-set goneAt or ORPHAN polling; grace, then stand; never die
    r = CrewSeatCheck.check(CrewSeatCheck.ORPHAN, none, ref, 3, 1, 500, -1);
    ok(r.action() == CrewSeatCheck.WAIT && r.goneAt() == 500 && r.misses() == 0, "orphan first seen -> ship-gone clock starts, wait");
    r = CrewSeatCheck.check(CrewSeatCheck.ORPHAN, none, ref, 3, 0, 539, 500);
    ok(r.action() == CrewSeatCheck.WAIT, "within grace: wait, no miss");
    r = CrewSeatCheck.check(CrewSeatCheck.ORPHAN, none, ref, 3, 0, 540, 500);
    ok(r.action() == CrewSeatCheck.STAND && r.misses() == 0, "grace over, no same-id seat -> riders stand alive");
    r = CrewSeatCheck.check(CrewSeatCheck.ABSENT, none, ref, 3, 1, 520, 500);
    ok(r.action() == CrewSeatCheck.WAIT, "hook moved the seat entity into the world (footing ABSENT): within grace no miss, never DIE");
    r = CrewSeatCheck.check(CrewSeatCheck.ABSENT, none, ref, 3, 5, 600, 500);
    ok(r.action() == CrewSeatCheck.STAND, "ship gone never kills, even with misses on record");
    r = CrewSeatCheck.check(CrewSeatCheck.UNLOADED, none, ref, 3, 0, 600, 500);
    ok(r.action() == CrewSeatCheck.STAND, "ship gone + unloaded shipyard footing: still stand after grace (no forever-wait)");
    r = CrewSeatCheck.check(CrewSeatCheck.ORPHAN, cand, ref, 3, 0, 510, 500);
    ok(r.action() == CrewSeatCheck.MOVE && r.target() == 0 && r.goneAt() == -1, "disassembled: same-id seat back in the world -> move, clock cleared");
    r = CrewSeatCheck.check(CrewSeatCheck.ABSENT, cand, ref, 3, 0, 530, 500);
    ok(r.action() == CrewSeatCheck.MOVE, "hooked seat entity finds the relocated seat within grace");
    r = CrewSeatCheck.check(CrewSeatCheck.PRESENT, none, ref, 3, 0, 530, 500);
    ok(r.action() == CrewSeatCheck.KEEP && r.goneAt() == -1, "present clears the clock");

    // code review 1: probes after the seat block left its cell look only for the seat, never count a miss
    r = CrewSeatCheck.probe(CrewSeatCheck.ABSENT, none, ref, 3, 0, 100, -1);
    ok(r.action() == CrewSeatCheck.KEEP && r.misses() == 0, "probe: seat not placed yet -> keep, no miss");
    r = CrewSeatCheck.probe(CrewSeatCheck.ABSENT, none, ref, 3, 1, 100, -1);
    ok(r.action() == CrewSeatCheck.KEEP && r.misses() == 1, "probe with one miss on record -> still no death");
    r = CrewSeatCheck.probe(CrewSeatCheck.ABSENT, cand, ref, 3, 1, 100, -1);
    ok(r.action() == CrewSeatCheck.MOVE && r.target() == 0 && r.misses() == 0, "probe finds the moved seat -> move, misses cleared");
    r = CrewSeatCheck.probe(CrewSeatCheck.ORPHAN, none, ref, 3, 0, 600, 500);
    ok(r.action() == CrewSeatCheck.STAND, "probe keeps the ship-gone verdicts (stand after grace)");
    // mid-air assembly: hull fell ~3.2 m in 16 t at ~9 m/s -> beyond 3 m, inside the speed x time reach
    List<CrewSeatCandidate> fell = List.of(new CrewSeatCandidate(p(100, 61.8, 100), false));
    r = CrewSeatCheck.check(CrewSeatCheck.ABSENT, fell, ref, CrewRules.relocateThreshold(0, 0), 0);
    ok(r.action() == CrewSeatCheck.MISS, "fallen hull 3.2 m away, fixed 3 m reach -> not found (the reviewed failure)");
    r = CrewSeatCheck.check(CrewSeatCheck.ABSENT, fell, ref, CrewRules.relocateThreshold(9, 16), 0);
    ok(r.action() == CrewSeatCheck.MOVE, "fallen hull, reach = speed x time since the block left -> found");

    // ---------------- CREW-P1b: hull routes (card 3.2, R2 / R3 / R6 / R10 / R15)
    // r(state inputs): now 1000, since 900, lastProgress, queued, replans, routeReady, onHull, atGoal
    ok(CrewBoardState.step(CrewBoardState.WALK, rt(1000, 0, 1000, false, 0, true, false, false, true, true)).state() == CrewBoardState.ROUTE
       && CrewBoardState.step(CrewBoardState.WALK, rt(1000, 0, 1000, false, 0, true, false, false, true, true)).action() == CrewBoardState.A_START_ROUTE, "P1b: route ready -> ROUTE");
    ok(CrewBoardState.step(CrewBoardState.WALK, rt(1000, 3, 1000, false, 0, true, false, false, true, true)).action() == CrewBoardState.A_WAIT, "P1b: route ready but vehicle moving -> wait");
    ok(CrewBoardState.step(CrewBoardState.WALK, rt(1000, 0, 960, false, 0, false, false, false, true, true)).action() == CrewBoardState.A_REPLAN, "P1b: WALK stuck 40 t -> re-plan (R10)");
    ok(CrewBoardState.step(CrewBoardState.WALK, rt(1000, 0, 961, false, 0, false, false, false, true, true)).action() == CrewBoardState.A_MOVE, "P1b: WALK 39 t without progress -> keep walking");
    CrewBoardOut o2 = CrewBoardState.step(CrewBoardState.WALK, rt(1000, 0, 900, false, 1, false, false, false, true, true));
    ok(o2.state() == CrewBoardState.CLIMB, "P1b: WALK stuck again, seat near -> board directly");
    ok(CrewBoardState.step(CrewBoardState.WALK, rtFar(1000, 0, 900, false, 1)).action() == CrewBoardState.A_GIVE_UP_FAR, "P1b: WALK stuck again, seat far -> give up");
    ok(CrewBoardState.step(CrewBoardState.WALK, rt(1000, 0, 500, true, 0, false, false, false, true, true)).action() == CrewBoardState.A_MOVE, "P1b: queued is never stuck (R3)");
    ok(CrewBoardState.step(CrewBoardState.ROUTE, rt(1000, 0, 1000, false, 0, true, true, true, true, true)).action() == CrewBoardState.A_SIT, "P1b: ROUTE at the seat -> sit");
    ok(CrewBoardState.step(CrewBoardState.ROUTE, rt(1000, 0, 1000, false, 0, true, true, true, true, false)).action() == CrewBoardState.A_GIVE_UP_TAKEN, "P1b: ROUTE at a taken seat -> give up");
    ok(CrewBoardState.step(CrewBoardState.ROUTE, rt(1000, 3, 1000, false, 0, true, true, false, true, true)).action() == CrewBoardState.A_SIT, "P1b: on the hull and the vehicle drives off -> sit now");
    CrewBoardOut o3 = CrewBoardState.step(CrewBoardState.ROUTE, rt(1000, 3, 1000, false, 0, true, false, false, true, true));
    ok(o3.state() == CrewBoardState.ROUTE && o3.action() == CrewBoardState.A_WAIT, "P1b: still at the station and the vehicle moves -> wait");
    ok(CrewBoardState.step(CrewBoardState.ROUTE, rt(1000, 0, 1000, false, 0, false, false, false, true, true)).state() == CrewBoardState.WALK, "P1b: route lost on the ground -> P1 flow");
    CrewBoardOut lostUp = CrewBoardState.step(CrewBoardState.ROUTE, rt(1000, 0, 1000, false, 0, false, true, false, true, true));
    ok(lostUp.state() == CrewBoardState.CLIMB && lostUp.action() == CrewBoardState.A_FALLBACK, "P1b: route lost up on the vehicle -> board from there (no walking off the roof)");
    ok(CrewBoardState.step(CrewBoardState.ROUTE, rt(1000, 0, 950, false, 0, true, true, false, true, true)).action() == CrewBoardState.A_REPLAN, "P1b: ROUTE stuck -> re-plan");
    ok(CrewBoardState.step(CrewBoardState.ROUTE, rt(1000, 0, 950, false, 1, true, true, false, true, true)).state() == CrewBoardState.CLIMB, "P1b: ROUTE stuck again near -> board directly");
    ok(CrewBoardState.step(CrewBoardState.ROUTE, rt(1000, 0, 100, true, 0, true, true, false, true, true)).action() == CrewBoardState.A_WAIT, "P1b: ROUTE queued long -> wait, not stuck (R3)");
    ok(CrewBoardState.step(CrewBoardState.ROUTE, rt(1000, 0, 1000, false, 0, true, true, false, false, true)).action() == CrewBoardState.A_RELEASE, "P1b: ROUTE reservation lost -> release");
    ok(CrewBoardState.step(CrewBoardState.ROUTE, rt(1000, 0, 1000, false, 0, true, true, false, true, true)).action() == CrewBoardState.A_ROUTE_MOVE, "P1b: ROUTE moving on");
    // EXIT (R2): no reservation needed
    ok(CrewBoardState.step(CrewBoardState.EXIT, rt(1000, 0, 1000, false, 0, true, true, false, false, true)).action() == CrewBoardState.A_ROUTE_MOVE, "P1b: EXIT goes on without a seat reservation");
    ok(CrewBoardState.step(CrewBoardState.EXIT, rt(1000, 0, 1000, false, 0, true, false, true, false, true)).action() == CrewBoardState.A_EXIT_DONE, "P1b: EXIT at the station -> done");
    ok(CrewBoardState.step(CrewBoardState.EXIT, rt(1000, 3, 1000, false, 0, true, true, false, false, true)).action() == CrewBoardState.A_EXIT_FALLBACK, "P1b: EXIT while the vehicle moves -> land the P1 way");
    ok(CrewBoardState.step(CrewBoardState.EXIT, rt(1000, 0, 1000, false, 0, false, true, false, false, true)).action() == CrewBoardState.A_EXIT_FALLBACK, "P1b: EXIT without a route -> land the P1 way");
    ok(CrewBoardState.step(CrewBoardState.EXIT, rt(1000, 0, 950, false, 0, true, true, false, false, true)).action() == CrewBoardState.A_REPLAN, "P1b: EXIT stuck -> re-plan");
    ok(CrewBoardState.step(CrewBoardState.EXIT, rt(1000, 0, 950, false, 1, true, true, false, false, true)).action() == CrewBoardState.A_EXIT_FALLBACK, "P1b: EXIT stuck again -> land the P1 way");
    ok(CrewBoardState.step(CrewBoardState.EXIT, rt(1000, 0, 100, true, 0, true, true, false, false, true)).action() == CrewBoardState.A_WAIT, "P1b: EXIT queued -> wait");
    CrewBoardIn near = new CrewBoardIn(1000, 900, 1.0, 0, 5, 0, true, true, false, true, true, true, true, 1000, false, 0, false, false, false, true, false, false);
    ok(CrewBoardState.step(CrewBoardState.WALK, near).action() == CrewBoardState.A_MOVE, "P1b: a hull route planned -> P1's beside-the-vehicle arrival does not board directly");
    CrewBoardIn nearP1 = new CrewBoardIn(1000, 900, 1.0, 0, 5, 0, true, true, false, true, true, true, true, 1000, false, 0, false, false, false, false, false, false);
    ok(CrewBoardState.step(CrewBoardState.WALK, nearP1).state() == CrewBoardState.CLIMB, "P1b: no route -> P1 arrival as before");
    // ---- CREW-P1b 3.6: the drill and the key frames
    ok(CrewBoardState.step(CrewBoardState.FORM_IN, fm(1000, 1000, false, false, true)).action() == CrewBoardState.A_MOVE, "drill: running to the place in line");
    ok(CrewBoardState.step(CrewBoardState.FORM_IN, fm(1000, 1000, true, false, true)).action() == CrewBoardState.A_ATTENTION, "drill: in line -> attention, waits for the others");
    ok(CrewBoardState.step(CrewBoardState.FORM_IN, fm(1000, 950, false, false, true)).action() == CrewBoardState.A_ATTENTION, "drill: stuck on the way to the line -> counts as there");
    CrewBoardOut go = CrewBoardState.step(CrewBoardState.FORM_IN, fm(1000, 1000, true, true, true));
    ok(go.state() == CrewBoardState.WALK && go.restartClock(), "drill: 'po mestam' -> mount (walk to the station)");
    ok(CrewBoardState.step(CrewBoardState.FORM_IN, fm(1000, 1000, true, false, false)).action() == CrewBoardState.A_RELEASE, "drill: reservation lost in line -> release");
    ok(CrewBoardState.step(CrewBoardState.FORM_OUT, fm(1000, 980, true, false, false)).action() == CrewBoardState.A_ATTENTION, "drill out: in line, attention (20 t)");
    ok(CrewBoardState.step(CrewBoardState.FORM_OUT, fm(1000, 960, true, false, false)).action() == CrewBoardState.A_FORM_DONE, "drill out: 40 t at attention -> done");
    ok(CrewBoardState.step(CrewBoardState.FORM_OUT, fm(1000, 950, false, false, false)).action() == CrewBoardState.A_FORM_DONE, "drill out: stuck on the way -> done");
    ok(CrewBoardState.step(CrewBoardState.FORM_OUT, fm(1000, 1000, false, false, false)).action() == CrewBoardState.A_MOVE, "drill out: running to the line");
    ok(near(CrewRules.formOffset(0, 3), 1.1) && near(CrewRules.formOffset(2, 3), -1.1) && near(CrewRules.formOffset(0, 1), 0), "drill: places 1.1 m apart, commander on the right flank");
    double[] c0 = CrewMoves.frame(CrewMoves.CLIMB, 0, 3), c1 = CrewMoves.frame(CrewMoves.CLIMB, 1, 3), cm = CrewMoves.frame(CrewMoves.CLIMB, 0.5, 3);
    // P1c (card 3, item 5/6): the climb starts with a foot up on the track / fender (was: hands up on the rails)
    ok(near(c0[0], 0) && near(c0[1], 0) && c0[2] == CrewMoves.P_STEP, "climb starts at the foot, a foot going up on the track (P1c)");
    // P1c (user 11-17 "stiff"): the climb ends standing up from the knee (was: still kneeling)
    ok(near(c1[0], 1) && near(c1[1], 3) && c1[2] == CrewMoves.P_RISE, "climb ends on the roof cell, standing up from a knee (P1c)");
    ok(CrewMoves.frame(CrewMoves.CLIMB, 0.8, 3)[2] == CrewMoves.P_KNEEL, "climb: a knee on the roof before standing up");
    ok(cm[1] > 1.5 && cm[1] < 3 && cm[0] < 0.35 && cm[2] == CrewMoves.P_PULL, "climb half way: pulling up, still at the hull side");
    double[] hd = CrewMoves.frame(CrewMoves.HATCH_DOWN, 0.45, 2), he = CrewMoves.frame(CrewMoves.HATCH_DOWN, 1, 2);
    ok(near(hd[1], -0.55) && hd[2] == CrewMoves.P_RIM_SIT && near(he[1], -2), "hatch down: sitting on the rim, then all the way in");
    double[] hu = CrewMoves.frame(CrewMoves.HATCH_UP, 0.35, 2), hs = CrewMoves.frame(CrewMoves.HATCH_UP, 0.65, 2), hz = CrewMoves.frame(CrewMoves.HATCH_UP, 1, 2);
    ok(near(hu[1], 1) && hu[2] == CrewMoves.P_RIM_PUSH && near(hs[1], 1.55) && hs[2] == CrewMoves.P_RIM_SIT && near(hz[1], 2), "hatch up: shoulders out, on the rim, out");
    double[] jp = CrewMoves.frame(CrewMoves.JUMP_DOWN, 0.45, 3), jl = CrewMoves.frame(CrewMoves.JUMP_DOWN, 1, 3);
    ok(jp[1] > 0 && jp[2] == CrewMoves.P_JUMP && near(jl[1], -3) && near(jl[0], 1) && jl[2] == CrewMoves.P_KNEEL, "jump down: up and out, land crouched");
    ok(CrewMoves.ticks(CrewMoves.CLIMB, 3) == 27 && CrewMoves.ticks(CrewMoves.HATCH_DOWN, 2) == 24 && CrewMoves.ticks(CrewMoves.HATCH_UP, 2) == 22, "move lengths (P1c: two-stage climb, hatch closed from inside)");

    // ---------------- CREW-P1c
    double[] pc_s1 = CrewMoves.frame(CrewMoves.CLIMB, 0.25, 3), pc_s2 = CrewMoves.frame(CrewMoves.CLIMB, 0.42, 3), pc_s3 = CrewMoves.frame(CrewMoves.CLIMB, 0.25, 2);
    ok(near(pc_s1[1], 1) && pc_s1[2] == CrewMoves.P_STEP && pc_s1[0] < 0.2, "P1c climb stage 1: a foot up on the track, 1 cell up, still at the hull side");
    ok(near(pc_s2[1], 2.4) && pc_s2[2] == CrewMoves.P_REACH && near(pc_s3[1], 1) && pc_s3[2] == CrewMoves.P_STEP, "P1c climb stage 2: hands on the rails (k - 0.6); a 2-high hull too");
    double[] pc_r1 = CrewMoves.frame(CrewMoves.CLIMB, 0.25, 1);
    ok(pc_r1[2] == CrewMoves.P_REACH && pc_r1[1] < 1, "P1c climb of 1 cell: one stage (no foot step)");
    double pc_od = CrewMoves.hatchOpenAt(CrewMoves.HATCH_DOWN), pc_ou = CrewMoves.hatchOpenAt(CrewMoves.HATCH_UP);
    ok(near(pc_od, 0.08) && near(pc_ou, 0.048), "P1c hatch opens 40% into the hand-on-hatch section");
    double[] pc_fo = CrewMoves.frame(CrewMoves.HATCH_DOWN, pc_od, 2), pc_fu = CrewMoves.frame(CrewMoves.HATCH_UP, pc_ou, 2);
    ok(pc_fo[2] == CrewMoves.P_HATCH && near(pc_fo[1], 0) && pc_fu[2] == CrewMoves.P_HATCH && near(pc_fu[1], 0), "P1c hatch opens with the hand up, before the body moves");
    ok(pc_od > 0.05 && pc_ou > 0.04 && CrewMoves.hatchOpenAt(CrewMoves.CLIMB) < 0 && CrewMoves.hatchOpenAt(CrewMoves.JUMP_DOWN) < 0, "P1c only hatch moves open late (not a cell ahead)");
    double[] pc_hc = CrewMoves.frame(CrewMoves.HATCH_DOWN, 0.95, 2);
    ok(pc_hc[2] == CrewMoves.P_HATCH && near(pc_hc[1], -2), "P1c inside: reach up and pull the hatch shut");
    int[] pc_ranks = {0, 1, 2, 3};   // commander, gunner, driver, other
    ok(CrewRules.mountPos(2) < CrewRules.mountPos(1) && CrewRules.mountPos(1) < CrewRules.mountPos(0) && CrewRules.mountPos(0) < CrewRules.mountPos(3), "P1c mount order: driver, gunner, commander, others");
    ok(CrewRules.mountDelay(0) == 0 && CrewRules.mountDelay(1) == 10 && CrewRules.mountDelay(2) == 20 && CrewRules.mountDelay(4) == 40 && CrewRules.mountDelay(-1) == 0, "P1c mount 10 t apart");
    boolean pc_inRange = true, pc_sameAgain = true; double pc_lo = 9, pc_hi = 0; int pc_dlo = 99, pc_dhi = -1; Set<Integer> pc_ds = new HashSet<>();
    Random pc_rnd = new Random(7);
    for (int i = 0; i < 2000; i++) {
      long b = pc_rnd.nextLong();
      double pc_sp = CrewRules.personalSpeed(b); int pc_dl = CrewRules.personalDelay(b);
      if (pc_sp < 0.9 || pc_sp > 1.1 || pc_dl < 0 || pc_dl > 8) pc_inRange = false;
      if (pc_sp != CrewRules.personalSpeed(b) || pc_dl != CrewRules.personalDelay(b)) pc_sameAgain = false;
      pc_lo = Math.min(pc_lo, pc_sp); pc_hi = Math.max(pc_hi, pc_sp); pc_ds.add(pc_dl);
    }
    ok(pc_inRange, "P1c personal speed 0.9..1.1, reaction 0..8 t");
    ok(pc_sameAgain, "P1c personal values are the same for the same man");
    ok(pc_lo < 0.92 && pc_hi > 1.08 && pc_ds.size() == 9, "P1c personal values differ between men (whole range used)");
    ok(CrewRules.personalSpeed(0L) != CrewRules.personalSpeed(1L) || CrewRules.personalDelay(0L) != CrewRules.personalDelay(1L), "P1c neighbouring ids differ");
    // P1c (user 11-17 "too few key frames, stiff"): more key poses, a smooth path through them
    int[] mv = {CrewMoves.CLIMB, CrewMoves.HATCH_DOWN, CrewMoves.HATCH_UP, CrewMoves.JUMP_DOWN};
    String[] mvn = {"climb", "hatch down", "hatch up", "jump"};
    for (int m = 0; m < 4; m++) {
      Set<Double> poses = new HashSet<>(); double maxJump = 0; double[] prev = CrewMoves.frame(mv[m], 0, 3);
      for (int i = 1; i <= 400; i++) {
        double[] f = CrewMoves.frame(mv[m], i / 400.0, 3); poses.add(f[2]);
        maxJump = Math.max(maxJump, Math.abs(f[1] - prev[1]) + Math.abs(f[0] - prev[0])); prev = f;
      }
      ok(poses.size() >= 4, "P1c " + mvn[m] + ": at least 4 different poses (" + poses.size() + ")");
      ok(maxJump < 0.06, "P1c " + mvn[m] + ": no jump in the path (max step " + maxJump + " per 1/400)");
    }
    // no stop-and-go at a key: the height keeps moving through the climb's 'both hands up' key (linear: slopes 13 vs 2.9)
    double e = 1e-3, hl = (CrewMoves.frame(CrewMoves.CLIMB, 0.42, 3)[1] - CrewMoves.frame(CrewMoves.CLIMB, 0.42 - e, 3)[1]) / e,
           hr = (CrewMoves.frame(CrewMoves.CLIMB, 0.42 + e, 3)[1] - CrewMoves.frame(CrewMoves.CLIMB, 0.42, 3)[1]) / e;
    ok(hl > 0.5 && hr > 0.5 && Math.max(hl, hr) / Math.min(hl, hr) < 2.5, "P1c climb moves on smoothly through a key (slopes " + hl + " / " + hr + ")");
    ok(CrewMoves.frame(CrewMoves.CLIMB, 0.3, 3)[2] == CrewMoves.P_REACH_R && CrewMoves.frame(CrewMoves.HATCH_DOWN, 0.65, 2)[2] == CrewMoves.P_HANG
       && CrewMoves.frame(CrewMoves.JUMP_DOWN, 0.85, 3)[2] == CrewMoves.P_LAND, "P1c in-between poses: one hand up first, hanging by the hands, landing deep");
    double[] hold = CrewMoves.frame(CrewMoves.HATCH_DOWN, 0.1, 2);
    ok(near(hold[1], 0) && near(hold[0], 0), "P1c a hold stays exactly put (hand on the hatch)");
    double lo3 = 1e9, hi3 = -1e9;
    for (int i = 0; i <= 400; i++) { double y = CrewMoves.frame(CrewMoves.CLIMB, i / 400.0, 3)[1]; lo3 = Math.min(lo3, y); hi3 = Math.max(hi3, y); }
    ok(lo3 > -0.05 && hi3 < 3.05, "P1c climb path stays between the ground and the roof (" + lo3 + ".." + hi3 + ")");
    // ---------------- CREW-P2 driving (card 4.1)
    double p2dt = 0.05;
    CrewDriveIntent p2di = CrewDriveIntent.ZERO; int p2upT = 0;
    while (p2di.throttle() < 1 && p2upT < 100) { p2di = CrewDriveRules.next(p2di, 1f, 0f, false, p2dt); p2upT++; }
    ok(p2upT == 16, "P2 throttle 0 -> full in 0.8 s (16 t): " + p2upT);
    int p2dnT = 0; while (p2di.throttle() > 0 && p2dnT < 100) { p2di = CrewDriveRules.next(p2di, 0f, 0f, false, p2dt); p2dnT++; }
    ok(p2dnT == 8, "P2 throttle back to 0 in 0.4 s (8 t): " + p2dnT);
    CrewDriveIntent p2rv = new CrewDriveIntent(1, 0, 0); int p2rvT = 0;
    while (p2rv.throttle() > -1 && p2rvT < 100) { p2rv = CrewDriveRules.next(p2rv, -1f, 0f, false, p2dt); p2rvT++; }
    ok(p2rvT == 8 + 16, "P2 forward -> reverse: down 0.4 s then up 0.8 s: " + p2rvT);
    CrewDriveIntent p2st = CrewDriveIntent.ZERO; int p2stT = 0;
    while (p2st.steerRight() < 1 && p2stT < 100) { p2st = CrewDriveRules.next(p2st, 0f, -1f, false, p2dt); p2stT++; }
    ok(p2stT == 6 && CrewDriveRules.next(CrewDriveIntent.ZERO, 0f, 1f, false, p2dt).steerRight() < 0, "P2 D (xxa -1) steers right in 0.3 s, A steers left: " + p2stT);
    ok(CrewDriveRules.next(CrewDriveIntent.ZERO, 0f, 0f, true, p2dt).brake() == 1 && CrewDriveRules.next(new CrewDriveIntent(0, 0, 1), 0f, 0f, false, p2dt).brake() == 0, "P2 space = brake, released = no brake");
    ok(near(CrewDriveRules.ramp(0.5, Double.NaN, p2dt, 0.8, 0.4), 0.375) && near(CrewDriveRules.ramp(Double.NaN, 1, p2dt, 0.8, 0.4), 0.0625), "P2 ramp: NaN treated as 0");
    // who drives (TK-018 #5 / card 1.5)
    ok(CrewDriveRules.pick(new int[]{CrewDriveRules.controlRank(CrewSeatAssign.ROLE_GUNNER), CrewDriveRules.controlRank(CrewSeatAssign.ROLE_COMMANDER)}, new long[]{5, 9}) == 1, "P2 commander beats gunner");
    ok(CrewDriveRules.pick(new int[]{CrewDriveRules.controlRank(CrewSeatAssign.ROLE_COMMANDER), CrewDriveRules.controlRank(CrewSeatAssign.ROLE_DRIVER)}, new long[]{1, 50}) == 1, "P2 a player in the driver's seat beats everybody");
    ok(CrewDriveRules.pick(new int[]{3, 3, 3}, new long[]{30, 10, 20}) == 1 && CrewDriveRules.pick(new int[0], new long[0]) == -1, "P2 equal rank: first seated; nobody: -1");
    ok(CrewDriveRules.controlRank(CrewSeatAssign.ROLE_OTHER) == 3, "P2 other seats last");
    ok(CrewDriveRules.decide(true, true) == CrewDriveRules.AI_CORE && CrewDriveRules.decide(false, false) == CrewDriveRules.NO_DRIVER && CrewDriveRules.decide(false, true) == CrewDriveRules.DRIVE, "P2 decide: AI core > no driver > drive");
    // tracks: vFwd 14.9, vRev 2.37, side 1.49
    double[] p2tf = CrewDriveRules.tracks(new CrewDriveIntent(1, 0, 0), 14.9, 2.37, 1.49, 0);
    ok(near(p2tf[0], 14.9) && near(p2tf[1], 14.9) && near(p2tf[2], 0), "P2 tracks full ahead: both sides top speed");
    double[] p2tb = CrewDriveRules.tracks(new CrewDriveIntent(-1, 0, 0), 14.9, 2.37, 1.49, 0);
    ok(near(p2tb[0], -2.37) && near(p2tb[1], -2.37), "P2 tracks reverse: low-gear speed");
    double[] p2tp = CrewDriveRules.tracks(new CrewDriveIntent(0, 1, 0), 14.9, 2.37, 1.49, 0);
    ok(near(p2tp[0], 1.49) && near(p2tp[1], -1.49), "P2 tracks D at a standstill: on the spot, left forward / right back");
    double[] p2tc = CrewDriveRules.tracks(new CrewDriveIntent(0.5, -1, 0), 14.9, 2.37, 1.2, 0);
    ok(p2tc[1] > p2tc[0] && near(p2tc[0] + p2tc[1], 2 * 7.45), "P2 tracks A while moving: right side faster, same mean speed");
    double[] p2tl = CrewDriveRules.tracks(new CrewDriveIntent(1, 1, 0), 14.9, 2.37, 3, 0);
    ok(p2tl[0] <= 14.9 + 1e-9 && near(p2tl[1], 11.9), "P2 tracks: no side above top speed");
    double[] p2tz = CrewDriveRules.tracks(new CrewDriveIntent(0.01, 0, 0.5), 14.9, 2.37, 1.49, 0);
    ok(near(p2tz[0], 0) && near(p2tz[1], 0) && near(p2tz[2], 0.5), "P2 tracks: a crawl below 0.4 m/s is a standstill; brake passed");
    // GV bench findings: steering at speed leads the actual speed by 0.25 m/s at most; off the throttle and rolling -> light brake
    double[] p2lead = CrewDriveRules.tracks(new CrewDriveIntent(1, 1, 0), 14.9, 2.37, 1.3, 9.4);
    ok(near((p2lead[0] + p2lead[1]) / 2, 9.65) && p2lead[1] < 9.4 && p2lead[0] > 9.4, "P2 turning at speed: inside slows, outside pulls");
    for (int dir : new int[]{1,-1}) for (double steer : new double[]{-1,-.05,.05,1}) {
        double[] pair = CrewDriveRules.tracks(new CrewDriveIntent(dir, steer, 0), 14.9, 2.37, 1.3, dir*.6);
        double inside = dir*pair[steer*dir>0?1:0];
        ok(inside >= 0 && inside < .6 && (pair[0]-pair[1])*steer > 0, "P2 no reversing inside track");
    }
    double[] p2straight = CrewDriveRules.tracks(new CrewDriveIntent(1, 0, 0), 14.9, 2.37, 1.3, 9.4);
    ok(near(p2straight[0], 14.9), "P2 straight on: full target (no lead cap)");
    double[] p2rev = CrewDriveRules.tracks(new CrewDriveIntent(-1, 1, 0), 14.9, 2.37, 1.0, 9.0);
    ok(near((p2rev[0] + p2rev[1]) / 2, -2.37), "P2 steering while the target reverses the motion: no cap (RB-1 brakes first)");
    ok(near(CrewDriveRules.tracks(new CrewDriveIntent(0, 0, 0), 14.9, 2.37, 1.3, 11)[2], CrewDriveRules.COAST_BRAKE) && near(CrewDriveRules.tracks(new CrewDriveIntent(0, 0, 0), 14.9, 2.37, 1.3, 0.2)[2], 0)
       && near(CrewDriveRules.tracks(new CrewDriveIntent(0.5, 0, 0), 14.9, 2.37, 1.3, 11)[2], 0) && near(CrewDriveRules.tracks(new CrewDriveIntent(0, 0, 1), 14.9, 2.37, 1.3, 11)[2], 1), "P2 coast brake: off the throttle and rolling only; space still full");
    // car: vFwd 16, vRev 4, wheelbase 4.5, track 6.25, steerMax 0.61
    double[] p2cs = CrewDriveRules.car(new CrewDriveIntent(0.5, 0.5, 0), 16, 4, 4.5, 6.25, 0.61);
    ok(p2cs[0] > p2cs[1] && near((p2cs[0] + p2cs[1]) / 2, 8) && near(p2cs[2], 0.5), "P2 car right turn: left (outer) side faster, mean = speed, steer passed");
    double[] p2cr = CrewDriveRules.car(new CrewDriveIntent(-1, 0.5, 0), 16, 4, 4.5, 6.25, 0.61);
    ok(near((p2cr[0] + p2cr[1]) / 2, -4) && p2cr[0] < p2cr[1], "P2 car reversing with right steer: geometry follows the speed sign");
    double[] p2c0 = CrewDriveRules.car(new CrewDriveIntent(0, 1, 0), 16, 4, 4.5, 6.25, 0.61);
    ok(near(p2c0[0], 0) && near(p2c0[1], 0) && near(p2c0[2], 1), "P2 car cannot turn on the spot (only the wheels turn)");
    ok(CrewDriveRules.car(new CrewDriveIntent(1, 1, 0), 16, 4, 0, 6.25, 0.61)[0] == 16, "P2 car with no wheelbase: no differential");
    // ---------------- CREW-P3 gunner (card 4.1)
    ok(CrewGunRules.shift(11, true) == CrewGunRules.SHIFT_TAP && CrewGunRules.shift(1, true) == CrewGunRules.SHIFT_TAP, "P3 Shift released within 11 t = tap (sight on / off)");
    ok(CrewGunRules.shift(12, false) == CrewGunRules.SHIFT_HOLD && CrewGunRules.shift(12, true) == CrewGunRules.SHIFT_NONE && CrewGunRules.shift(13, false) == CrewGunRules.SHIFT_NONE, "P3 Shift held 12 t = hold, once; released after = no tap");
    ok(CrewGunRules.shift(0, true) == CrewGunRules.SHIFT_NONE && CrewGunRules.shift(5, false) == CrewGunRules.SHIFT_NONE, "P3 Shift: nothing while still held short / without a press");
    ok(!CrewGunRules.shiftMayDismount(1) && !CrewGunRules.shiftMayDismount(11) && CrewGunRules.shiftMayDismount(12) && CrewGunRules.shiftMayDismount(40), "P3 vanilla Shift gets off a crew seat only once held 12 t (0.6 s)");
    ok(CrewGunRules.SHIFT_HOLD_TICKS == 12, "P3 hold = 0.6 s");
    ok(CrewGunRules.decide(false, CrewGunRules.OWNER_FREE, true, true, true) == CrewGunRules.NO_GUN, "P3 decide: no gun");
    ok(CrewGunRules.decide(true, CrewGunRules.OWNER_AI, true, true, false) == CrewGunRules.AI_OWNED && CrewGunRules.decide(true, CrewGunRules.OWNER_HAND, true, true, true) == CrewGunRules.HAND_OWNED, "P3 decide: AI (NPC gunner) / a player's own hands on the gun win");
    ok(CrewGunRules.decide(true, CrewGunRules.OWNER_FREE, false, true, false) == CrewGunRules.NO_GUNNER && CrewGunRules.decide(true, CrewGunRules.OWNER_AI, false, true, false) == CrewGunRules.AI_OWNED, "P3 decide: no live gunner -> nothing (after the owners)");
    ok(CrewGunRules.decide(true, CrewGunRules.OWNER_FREE, true, true, false) == CrewGunRules.GUN && CrewGunRules.decide(true, CrewGunRules.OWNER_FREE, true, false, false) == CrewGunRules.IDLE, "P3 decide: gun / idle without anybody at the sight");
    // code review r1 L1 / H1
    ok(CrewGunRules.reason("above elevation limit", true, false, 1, 0, 1) == CrewGunRules.R_REACH && CrewGunRules.reason("below depression limit", true, false, 1, 0, 1) == CrewGunRules.R_REACH, "P3 r1 L1: elevation / depression limit -> out of reach");
    ok(CrewGunRules.ownerCacheTicks(true) <= 2 && CrewGunRules.ownerCacheTicks(false) == 20, "P3 r1 H1: the TAOV owner scan is kept <= 2 t while the crew lays the gun");
    // user 11-18: a campaign unit's gun is never taken over, even with a player in a crew gunner seat on it
    ok(CrewGunRules.decide(true, CrewGunRules.OWNER_CAMPAIGN, true, true, true) == CrewGunRules.CAMPAIGN_OWNED && !CrewGunRules.holdsMount(CrewGunRules.CAMPAIGN_OWNED) && !CrewGunRules.stopOnRelease(CrewGunRules.CAMPAIGN_OWNED), "P3 campaign: a player gunner on a campaign tank does not take its gun");
    // single writer: nothing written on the takeover tick, from the next one on
    ok(!CrewGunRules.mayWrite(100, 100) && CrewGunRules.mayWrite(100, 101) && !CrewGunRules.mayWrite(Long.MIN_VALUE, 5), "P3 Q9: the takeover tick writes nothing (the AI may have written it)");
    // one back end per gun: keep the one laying it while it has it, else the first (highest priority) that has it
    ok(CrewGunRules.pickIndex(1, new boolean[]{true, true}) == 1 && CrewGunRules.pickIndex(1, new boolean[]{true, false}) == 0 && CrewGunRules.pickIndex(-1, new boolean[]{false, true}) == 1 && CrewGunRules.pickIndex(0, new boolean[]{false, false}) == -1, "P3 back ends: kept while present, else first present, else none");
    // user 11-18 Q9: a player in the gunner's seat takes the gun from our AI; never from a player's hands or a TAOV controller
    ok(CrewGunRules.decide(true, CrewGunRules.OWNER_AI, true, true, true) == CrewGunRules.GUN && CrewGunRules.decide(true, CrewGunRules.OWNER_AI, true, false, true) == CrewGunRules.IDLE, "P3 Q9: player gunner takes the AI's gun (sight open -> GUN, closed -> IDLE: held, AI quiet)");
    ok(CrewGunRules.decide(true, CrewGunRules.OWNER_AI, true, true, false) == CrewGunRules.AI_OWNED, "P3 Q9: an NPC gunner with a player at the commander's sight -> the AI keeps the gun");
    ok(CrewGunRules.decide(true, CrewGunRules.OWNER_TAOV, true, true, true) == CrewGunRules.TAOV_OWNED && CrewGunRules.decide(true, CrewGunRules.OWNER_HAND, true, true, true) == CrewGunRules.HAND_OWNED, "P3 Q9: TAOV controller / a player's hands never taken over, even by a player gunner");
    ok(CrewGunRules.holdsMount(CrewGunRules.decide(true, CrewGunRules.OWNER_AI, true, false, true)) && !CrewGunRules.holdsMount(CrewGunRules.decide(true, CrewGunRules.OWNER_AI, true, true, false)) && !CrewGunRules.holdsMount(CrewGunRules.TAOV_OWNED) && !CrewGunRules.stopOnRelease(CrewGunRules.TAOV_OWNED), "P3 Q9: held (take) only with the player gunner; TAOV-owned: not held, no stop written");
    ok(CrewGunRules.pick(new int[]{CrewGunRules.controlRank(CrewSeatAssign.ROLE_COMMANDER), CrewGunRules.controlRank(CrewSeatAssign.ROLE_GUNNER)}, new long[]{1, 50}) == 1, "P3 a player in the gunner's seat aims before the commander");
    ok(CrewGunRules.pick(new int[]{CrewGunRules.controlRank(CrewSeatAssign.ROLE_DRIVER), CrewGunRules.controlRank(CrewSeatAssign.ROLE_COMMANDER)}, new long[]{1, 50}) == 1, "P3 commander before driver");
    ok(CrewGunRules.pick(new int[]{2, 2}, new long[]{30, 10}) == 1 && CrewGunRules.pick(new int[0], new long[0]) == -1 && CrewGunRules.controlRank(CrewSeatAssign.ROLE_OTHER) == 3, "P3 equal rank: first seated; nobody: -1; other seats last");
    double[] gd = CrewGunRules.dir(90, 0), gu = CrewGunRules.dir(0, -90);
    ok(near(gd[0], -1) && near(gd[1], 0) && Math.abs(gd[2]) < 1e-9 && near(gu[1], 1) && CrewGunRules.dir(Double.NaN, 0) == null, "P3 sight direction: MC yaw 90 = -x, pitch -90 = up, NaN = null");
    double[] ah = CrewGunRules.aimPoint(new double[]{10, 64, 10}, new double[]{0, 0, 2}, 25), am = CrewGunRules.aimPoint(new double[]{10, 64, 10}, new double[]{0, 0, 1}, Double.NaN);
    ok(near(ah[2], 35) && near(ah[0], 10) && near(am[2], 10 + CrewGunRules.AIM_FAR), "P3 aim point: the hit (direction normalised), else AIM_FAR along the line");
    ok(CrewGunRules.aimPoint(new double[]{Double.NaN, 0, 0}, new double[]{0, 0, 1}, 5) == null && CrewGunRules.aimPoint(new double[]{0, 0, 0}, new double[]{0, 0, 0}, 5) == null
       && CrewGunRules.aimPoint(new double[]{0, 0, 0}, new double[]{0, 0, 1}, -1)[2] == CrewGunRules.AIM_FAR, "P3 aim point: non-finite / zero direction -> null; negative hit = miss");
    ok(CrewGunRules.AIM_FAR <= 390 && CrewGunRules.AIM_RAY >= CrewGunRules.AIM_FAR, "P3 a miss lays inside the gun's reach (~390 m at +14)");
    ok(CrewGunRules.fireWindow(Long.MIN_VALUE, 100, true) == CrewGunRules.FW_NONE, "P3 no press: nothing fires even when ready");
    ok(CrewGunRules.fireWindow(100, 100, true) == CrewGunRules.FW_FIRE && CrewGunRules.fireWindow(100, 130, false) == CrewGunRules.FW_WAIT && CrewGunRules.fireWindow(100, 140, true) == CrewGunRules.FW_FIRE, "P3 a press fires the first ready tick within 40 t");
    ok(CrewGunRules.fireWindow(100, 141, true) == CrewGunRules.FW_EXPIRED && CrewGunRules.FIRE_WINDOW == 40, "P3 a press expires after 40 t (2 s)");
    ok(CrewGunRules.pressed(3, 4) && !CrewGunRules.pressed(4, 4), "P3 a press = the counter changed (the same counter never fires twice)");
    ok(!CrewGunRules.ammoToggle(false, 5, 0) && CrewGunRules.ammoToggle(false, 5, 2) && !CrewGunRules.ammoToggle(true, 1, 2) && CrewGunRules.ammoToggle(true, 0, 2), "P3 R switches only to a kind aboard");
    ok(CrewAmmoRules.pick(false, false, 2, 0, 1) == CrewAmmoRules.AP && CrewAmmoRules.pick(false, true, 2, 1, 1) == CrewAmmoRules.HE, "P3 ammo: the chosen kind");
    ok(CrewAmmoRules.pick(false, true, 2, 0, 1) == CrewAmmoRules.NONE && CrewAmmoRules.pick(false, true, 0, 0, 1) == CrewAmmoRules.NONE, "P3 ammo (review H6 / Q8a): HE chosen, none aboard -> nothing loads (no AP in its place, nothing made up)");
    ok(CrewAmmoRules.pick(true, false, 0, 0, 1) == CrewAmmoRules.CARTRIDGE && CrewAmmoRules.pick(true, true, 9, 9, 0) == CrewAmmoRules.NONE && CrewAmmoRules.pick(false, false, 0, 3, 3) == CrewAmmoRules.NONE, "P3 ammo: cartridge when asked; none -> NONE; AP chosen with only HE -> NONE");
    ok(CrewAmmoRules.pick(false, false, 5, 5, 0) == CrewAmmoRules.NONE, "P3 ammo (review M1): no shot without a full cartridge aboard (none stuck in the bore)");
    ok(CrewAmmoRules.accepted(CrewAmmoRules.BORE_EMPTY, CrewAmmoRules.BORE_SHOT, false) && CrewAmmoRules.accepted(CrewAmmoRules.BORE_SHOT, CrewAmmoRules.BORE_READY, true), "P3 load (review H5): taken = the bore moved the way the item moves it");
    ok(!CrewAmmoRules.accepted(CrewAmmoRules.BORE_EMPTY, CrewAmmoRules.BORE_EMPTY, false) && !CrewAmmoRules.accepted(CrewAmmoRules.BORE_SHOT, CrewAmmoRules.BORE_SHOT, true)
       && !CrewAmmoRules.accepted(CrewAmmoRules.BORE_EMPTY, CrewAmmoRules.BORE_SHOT, true) && !CrewAmmoRules.accepted(-1, CrewAmmoRules.BORE_SHOT, false), "P3 load: refused / cancelled (bore unchanged) or a wrong move = not taken");
    ok(CrewAmmoRules.needs(false) == CrewAmmoRules.BORE_EMPTY && CrewAmmoRules.needs(true) == CrewAmmoRules.BORE_SHOT, "P3 load: a shot needs an empty bore, a cartridge a seated shot");
    ok(CrewGunRules.reason("reloading", false, false, 2, 0, 0) == CrewGunRules.R_NO_AMMO && CrewGunRules.reason("reloading", false, true, 2, 0, 3) == CrewGunRules.R_NO_HE
       && CrewGunRules.reason("reloading", false, false, 2, 0, 3) == CrewGunRules.R_RELOADING && CrewGunRules.reason("laying", true, false, 0, 0, 0) == CrewGunRules.R_LAYING, "P3 reasons: dry / no HE from the rounds aboard, else the fire control's");
    ok(CrewGunRules.reason("", false, false, 0, 0, 0) == CrewGunRules.R_NONE && CrewGunRules.reason("hull rolling", true, false, 1, 1, 1) == CrewGunRules.R_HULL && CrewGunRules.reason("odd", true, false, 1, 1, 1) == CrewGunRules.R_OTHER, "P3 reasons: ready / hull / other");
    ok(CrewGunRules.holdsMount(CrewGunRules.GUN) && CrewGunRules.holdsMount(CrewGunRules.IDLE) && !CrewGunRules.holdsMount(CrewGunRules.AI_OWNED) && !CrewGunRules.holdsMount(CrewGunRules.HAND_OWNED)
       && !CrewGunRules.holdsMount(CrewGunRules.NO_GUNNER) && !CrewGunRules.holdsMount(CrewGunRules.NO_GUN), "P3 (review B1): the mount is touched only while the gun is the crew's");
    ok(CrewGunRules.stopOnRelease(CrewGunRules.NO_GUNNER) && CrewGunRules.stopOnRelease(CrewGunRules.IDLE) && !CrewGunRules.stopOnRelease(CrewGunRules.AI_OWNED)
       && !CrewGunRules.stopOnRelease(CrewGunRules.HAND_OWNED) && !CrewGunRules.stopOnRelease(CrewGunRules.NO_GUN), "P3 (review B1): released to AI / own hands -> no stop written (the new writer writes)");
    CrewGunIntent gi = new CrewGunIntent(true, 10, 95, 0, 0, 1);
    ok(!gi.valid() && new CrewGunIntent(true, 10, -90, 0, 0, 1).valid() && !new CrewGunIntent(true, Double.POSITIVE_INFINITY, 0, 0, 0, 1).valid(), "P3 intent: finite, pitch within [-90, 90]");
    // ---------------- CREW-UI1 command wheel (card 4.1)
    int[] w1 = CrewWheelModel.items(CrewWheelModel.LAYER_ONE, true, false), w1s = CrewWheelModel.items(CrewWheelModel.LAYER_ONE, true, true);
    ok(java.util.Arrays.equals(w1, new int[]{CrewWheelModel.K_FOLLOW, CrewWheelModel.K_HOLD, CrewWheelModel.K_POINT, CrewWheelModel.K_ALL, CrewWheelModel.K_DISMISS}), "UI1 one man on foot: follow, hold, point, all, dismiss");
    ok(java.util.Arrays.equals(w1s, new int[]{CrewWheelModel.K_OFF, CrewWheelModel.K_ALL, CrewWheelModel.K_DISMISS}), "UI1 one man seated: get off, all, dismiss (no follow / hold / point)");
    boolean noOffOnFoot = true; for (int k : w1) if (k == CrewWheelModel.K_OFF) noOffOnFoot = false;
    ok(noOffOnFoot, "UI1 'get off' only for a seated man");
    int[] wa = CrewWheelModel.items(CrewWheelModel.LAYER_ALL, true, false), wr = CrewWheelModel.items(CrewWheelModel.LAYER_ONE, false, false);
    ok(wa.length == 5 && wa[4] == CrewWheelModel.K_BACK && wr.length == 4 && wr[0] == CrewWheelModel.K_ALL_FOLLOW, "UI1 whole-crew layer: with a target has 'back'; from the roster (no target) it is the first layer");
    ok(!CrewWheelModel.releaseExecutes(CrewWheelModel.K_DISMISS) && !CrewWheelModel.releaseExecutes(CrewWheelModel.K_ALL) && !CrewWheelModel.releaseExecutes(CrewWheelModel.K_BACK), "UI1 dismiss / submenu / back never run on release");
    ok(CrewWheelModel.releaseExecutes(CrewWheelModel.K_HOLD) && CrewWheelModel.releaseExecutes(CrewWheelModel.K_ALL_POINT) && CrewWheelModel.releaseExecutes(CrewWheelModel.K_OFF), "UI1 commands run on release");
    ok(CrewWheelModel.enters(CrewWheelModel.K_ALL) == CrewWheelModel.LAYER_ALL && CrewWheelModel.enters(CrewWheelModel.K_BACK) == CrewWheelModel.LAYER_ONE && CrewWheelModel.enters(CrewWheelModel.K_HOLD) < 0, "UI1 layer changes");
    ok(CrewWheelModel.op(CrewWheelModel.K_ALL_HOLD) == CrewCommandRules.OP_HOLD && CrewWheelModel.forAll(CrewWheelModel.K_ALL_HOLD) && !CrewWheelModel.forAll(CrewWheelModel.K_HOLD)
       && CrewWheelModel.op(CrewWheelModel.K_DISMISS) == CrewCommandRules.OP_DISMISS && CrewWheelModel.op(CrewWheelModel.K_ALL) == 0, "UI1 item -> command and scope");
    ok(CrewWheelModel.arms(CrewWheelModel.K_POINT) && CrewWheelModel.arms(CrewWheelModel.K_ALL_POINT) && !CrewWheelModel.arms(CrewWheelModel.K_HOLD), "UI1 point items wait for a right click");
    boolean labelled = true; for (int k = 1; k <= 11; k++) if (CrewWheelModel.label(k).isEmpty()) labelled = false;
    ok(labelled && CrewWheelModel.status((byte) 1, false, false).equals("原地待命") && CrewWheelModel.status((byte) 0, true, false).equals("在车上") && CrewWheelModel.status((byte) 2, false, true).equals("上下车中"), "UI1 labels and centre status");
    ok(CrewWheelModel.hint(0).contains("取消") && CrewWheelModel.hint(CrewWheelModel.K_DISMISS).contains("左键") && CrewWheelModel.hint(CrewWheelModel.K_ALL).contains("左键"), "UI1 hints");
    // command rules
    ok(CrewCommandRules.validOp(CrewCommandRules.OP_FOLLOW) && CrewCommandRules.validOp(CrewCommandRules.OP_DISMISS) && !CrewCommandRules.validOp((byte) 0) && !CrewCommandRules.validOp((byte) 6), "UI1 only known commands");
    ok(CrewCommandRules.pointOk(0, 64, 0, 90, 64, 30) && !CrewCommandRules.pointOk(0, 64, 0, 90, 64, 40) && !CrewCommandRules.pointOk(0, 64, 0, Double.NaN, 64, 0), "UI1 point within 96 m, finite");
    ok(CrewCommandRules.targetOk(64) && !CrewCommandRules.targetOk(64.1) && !CrewCommandRules.targetOk(Double.POSITIVE_INFINITY), "UI1 target within 64 m");
    java.util.ArrayDeque<Long> rq = new java.util.ArrayDeque<>(); int okN = 0;
    for (int i = 0; i < 8; i++) if (CrewCommandRules.allow(rq, 100)) okN++;
    ok(okN == 5 && !CrewCommandRules.allow(rq, 119) && CrewCommandRules.allow(rq, 120), "UI1 at most 5 commands a second");
    boolean apart = true, close16 = true;
    for (int n = 1; n <= 6; n++) for (int i = 0; i < n; i++) {
      double[] a1 = CrewCommandRules.spread(i, n);
      if (Math.hypot(a1[0], a1[1]) > 1.6) close16 = false;
      for (int j = i + 1; j < n; j++) { double[] b1 = CrewCommandRules.spread(j, n); if (Math.hypot(a1[0] - b1[0], a1[1] - b1[1]) < 0.9) apart = false; }
    }
    ok(apart && close16, "UI1 a group around a point: within 1.6 m, at least 0.9 m apart (up to 6)");
    ok(CrewCommandRules.holdSpeed(1.2, false) == 0 && CrewCommandRules.holdSpeed(1.2, true) == 1.0 && CrewCommandRules.holdSpeed(0.5, true) == 0
       && CrewCommandRules.holdSpeed(6, false) == CrewRules.RUN_SPEED && CrewCommandRules.holdSpeed(Double.NaN, true) == 0, "UI1 held man: leaves 1.5 m slack, walks back to 0.8 m, runs past 4 m");
    ok(CrewRules.MOUNT_GAP > 8, "P1c mount gap larger than the reaction spread (order kept)");

    ok(CrewRules.crewSeatBlock("radaraddon:crew_seat_driver") && CrewRules.crewSeatBlock("radaraddon:crew_seat_gunner") && CrewRules.crewSeatBlock("radaraddon:crew_seat_commander"), "P1b: the three crew seats count (R15)");
    ok(!CrewRules.crewSeatBlock("radaraddon:troop_seat") && !CrewRules.crewSeatBlock("radaraddon:console_seat") && !CrewRules.crewSeatBlock(null), "P1b: troop seats / others do not count (K3 / R15)");
    ok(CrewRules.inBox(0, -58, 5, 0, -60, 0, 9, -58, 9) && !CrewRules.inBox(0, -57, 5, 0, -60, 0, 9, -58, 9) && !CrewRules.inBox(-1, -59, 5, 0, -60, 0, 9, -58, 9), "user 11-19: a live turret cell above the ship box (-57 over -60..-58) is read on its own, one inside is not read twice");
    ok(!CrewRules.renewDue(1199, 1000) && CrewRules.renewDue(1200, 1000), "P1b: reservation renewed every 200 t (R6)");
    // code review C1: a queue counts as progress for 200 t at most, then it is being stuck
    ok(CrewRules.queueHolds(1199, 1000) && !CrewRules.queueHolds(1200, 1000) && !CrewRules.queueHolds(1000, -1) && CrewRules.queueHolds(0, 0), "C1: a wait in a queue holds 200 t (from tick 0 too), not when not queued");
    ok(CrewBoardState.step(CrewBoardState.ROUTE, rt(1300, 0, 1000, CrewRules.queueHolds(1300, 1150), 0, true, true, false, true, true)).action() == CrewBoardState.A_WAIT, "C1: queued 150 t at a hatch -> wait");
    ok(CrewBoardState.step(CrewBoardState.ROUTE, rt(1300, 0, 1000, CrewRules.queueHolds(1300, 1050), 0, true, true, false, true, true)).action() == CrewBoardState.A_REPLAN, "C1: queued 250 t -> stuck, re-plan (no endless mutual wait)");

    // ---------------- CREW-P3S T0 gun scope for the crew (card 4.1)
    double[] st;
    st = CrewGunRules.steer(0, 0, CrewGunRules.K_UP, 0.4, -10, 20);
    ok(near(st[0], 0) && near(st[1], 0.4), "P3S steer W: pitch + sensitivity");
    st = CrewGunRules.steer(0, 0, CrewGunRules.K_DOWN, 0.4, -10, 20);
    ok(near(st[1], -0.4) && near(st[0], 0), "P3S steer S: pitch - sensitivity");
    st = CrewGunRules.steer(0, 0, CrewGunRules.K_LEFT, 0.4, -10, 20);
    ok(near(st[0], -0.4) && near(st[1], 0), "P3S steer A: yaw - sensitivity (left)");
    st = CrewGunRules.steer(0, 0, CrewGunRules.K_RIGHT, 1.5, -10, 20);
    ok(near(st[0], 1.5) && near(st[1], 0), "P3S steer D: yaw + sensitivity (right, step = the sensitivity set)");
    st = CrewGunRules.steer(12, 3, 0, 0.4, -10, 20);
    ok(near(st[0], 12) && near(st[1], 3), "P3S steer: no key, no move");
    st = CrewGunRules.steer(0, 0, CrewGunRules.K_UP | CrewGunRules.K_DOWN | CrewGunRules.K_LEFT | CrewGunRules.K_RIGHT, 0.4, -10, 20);
    ok(near(st[0], 0) && near(st[1], 0), "P3S steer: opposite keys cancel");
    double[] w20 = {0, 0};
    for (int i = 0; i < 20; i++) w20 = CrewGunRules.steer(w20[0], w20[1], CrewGunRules.K_UP, 0.4, -10, 20);
    ok(Math.abs(w20[1] - 8.0) < 1e-9, "P3S W held 20 ticks = 20 x sensitivity (4.2 S2): " + w20[1]);
    st = CrewGunRules.steer(0, 19.9, CrewGunRules.K_UP, 0.4, -10, 20);
    ok(near(st[1], 20), "P3S steer: pitch stops at the mount's pitchMax");
    st = CrewGunRules.steer(0, -9.9, CrewGunRules.K_DOWN, 0.4, -10, 20);
    ok(near(st[1], -10), "P3S steer: pitch stops at the mount's pitchMin");
    st = CrewGunRules.steer(179.8, 0, CrewGunRules.K_RIGHT, 0.4, -10, 20);
    ok(near(st[0], -179.8), "P3S steer: yaw wraps through 180");
    st = CrewGunRules.steer(0, 50, CrewGunRules.K_UP, 0.4, Double.NaN, Double.NaN);
    ok(near(st[1], 50.4) && near(CrewGunRules.steer(0, 89.9, CrewGunRules.K_UP, 0.4, Double.NaN, Double.NaN)[1], 90), "P3S steer: pitch range unknown -> +-90");
    ok(CrewGunRules.steer(Double.NaN, 0, CrewGunRules.K_UP, 0.4, -10, 20) == null, "P3S steer: non-finite -> null");
    ok(near(CrewGunRules.steer(0, 0, CrewGunRules.K_UP, 99, -90, 90)[1], CrewGunRules.SENS_MAX) && near(CrewGunRules.steer(0, 0, CrewGunRules.K_UP, Double.NaN, -90, 90)[1], 0.4), "P3S steer: sensitivity kept in range");
    // review M2': a hull pitched 10 deg nose down, S pressed to the stop -> the LOCAL pitch ends at pitchMin, the world line 10 deg lower
    double t10 = Math.toRadians(10);
    double[] nose = {1, 0, 0,  0, Math.cos(t10), Math.sin(t10),  0, -Math.sin(t10), Math.cos(t10)};   // ship x, y, z axes in the world
    double[] lp = {0, 0};
    for (int i = 0; i < 200; i++) lp = CrewGunRules.steer(lp[0], lp[1], CrewGunRules.K_DOWN, 0.4, -10, 20);
    double[] wl = CrewGunRules.localToWorld(lp[0], lp[1], nose);
    ok(near(lp[1], -10), "P3S M2': hull 10 deg nose down, pressed down to the stop -> local pitch = pitchMin (-10), not stopped early");
    ok(wl != null && Math.abs(wl[1] - 20) < 1e-6 && Math.abs(wl[0]) < 1e-6, "P3S M2': ... and the world line is 20 deg down (local -10 + hull 10): " + (wl == null ? "null" : wl[1]));
    double[] wl0 = CrewGunRules.localToWorld(0, 0, nose);
    ok(wl0 != null && Math.abs(wl0[1] - 10) < 1e-6, "P3S M2': local level on a nose-down hull looks 10 deg down (the camera tilts with the hull)");
    double[] yawed = {0, 0, -1,  0, 1, 0,  1, 0, 0};                    // ship turned: its z axis points +x in the world
    double[] wy = CrewGunRules.localToWorld(0, 0, yawed);
    ok(wy != null && Math.abs(wy[0] + 90) < 1e-6, "P3S M2': local ahead on a hull facing +x = world yaw -90 (follows the hull)");
    double[] back = CrewGunRules.worldToLocal(wl[0], wl[1], nose);
    ok(back != null && Math.abs(back[0] - lp[0]) < 1e-6 && Math.abs(back[1] - lp[1]) < 1e-6, "P3S world <-> local round trip");
    double[] scaled = {2, 0, 0,  0, 2 * Math.cos(t10), 2 * Math.sin(t10),  0, -2 * Math.sin(t10), 2 * Math.cos(t10)};
    double[] ws = CrewGunRules.localToWorld(lp[0], lp[1], scaled);
    ok(ws != null && Math.abs(ws[1] - 20) < 1e-6, "P3S a scaled ship's basis is normalised");
    ok(CrewGunRules.localToWorld(0, 0, new double[]{0, 0, 0, 0, 1, 0, 0, 0, 1}) == null && CrewGunRules.localToWorld(0, 0, null) == null, "P3S bad basis -> null");
    // review M4' / 8.7: by hand the lay point is the sight + dir x RangeZero, whatever is under the cross
    double[] o0 = {10, 64, 10}, d0 = {0, 0, 2};
    double[] m100 = CrewGunRules.layPoint(true, o0, d0, 100, 400), m400 = CrewGunRules.layPoint(true, o0, d0, 400, 400), mMiss = CrewGunRules.layPoint(true, o0, d0, Double.NaN, 400);
    ok(Math.abs(m100[2] - 410) < 0.01 && Math.abs(m100[0] - 10) < 0.01 && Math.abs(m100[1] - 64) < 0.01, "P3S manual lay point = sight + dir x RangeZero (+-0.01)");
    ok(Math.abs(m100[2] - m400[2]) < 1e-9 && Math.abs(m400[2] - mMiss[2]) < 1e-9, "P3S manual lay point does not change with the target's range (100 / 400 / miss)");
    double[] a100 = CrewGunRules.layPoint(false, o0, d0, 100, 400), a400 = CrewGunRules.layPoint(false, o0, d0, 400, 400);
    ok(near(a100[2], 110) && near(a400[2], 410), "P3S mouse aim lays on the range under the cross (P3 unchanged)");
    double[] mz = CrewGunRules.manualAim(o0, new double[]{1, 0, 0}, 250);
    ok(Math.abs(mz[0] - 260) < 0.01 && near(mz[2], 10), "P3S manualAim: another zero (250) along +x");
    ok(Math.abs(CrewGunRules.manualAim(o0, d0, 0)[2] - (10 + CrewGunRules.MANUAL_MIN_RANGE)) < 0.01 && CrewGunRules.manualZero(0) == 50 && CrewGunRules.manualZero(300) == 300, "P3S zero 0 (unset) crosses at 50 (a point at the sight cannot be laid on)");
    ok(CrewGunRules.manualAim(new double[]{Double.NaN, 0, 0}, d0, 100) == null && CrewGunRules.manualAim(o0, new double[]{0, 0, 0}, 100) == null, "P3S manualAim: non-finite / zero direction -> null");
    // sensitivity (Ctrl + wheel) and scope zoom (wheel)
    ok(near(CrewGunRules.SENS_DEFAULT, 0.4) && near(CrewGunRules.sens(0.4, 1), 0.45) && near(CrewGunRules.sens(0.4, -1), 0.35), "P3S sensitivity: default 0.4, step 0.05");
    ok(near(CrewGunRules.sens(4.0, 1), 4.0) && near(CrewGunRules.sens(0.05, -1), 0.05) && near(CrewGunRules.sens(Double.NaN, 1), 0.45), "P3S sensitivity: 0.05..4.0");
    ok(near(CrewGunRules.mag(2.5, 1, 1, 5), 3.0) && near(CrewGunRules.mag(5, 1, 1, 5), 5) && near(CrewGunRules.mag(1, -1, 1, 5), 1) && near(CrewGunRules.mag(1.2, -1, 1, 5), 1), "P3S zoom: 0.5 steps within magMin..magMax");
    // review L1': optics clamped to legal values (also when decoded)
    CrewGunOptics op = new CrewGunOptics(true, "de_88", 4f, 12f, 900, 7, 0, -10f, 20f, 4f, -0.05f, 0.01f, false);
    ok(op.magMax() == 4f && op.magDefault() == 4f && op.rangeZero() == 500 && op.side() == 1, "P3S optics: default <= max, zero <= 500, side +-1");
    CrewGunOptics on = new CrewGunOptics(true, null, Float.NaN, Float.POSITIVE_INFINITY, -5, 7, -3, Float.NaN, 20f, Float.NaN, 0f, -1f, true);
    ok(on.magMax() == CrewGunOptics.MAG_MIN && on.magDefault() == CrewGunOptics.MAG_MIN && on.rangeZero() == 0 && on.side() == -1 && on.reticle().isEmpty(), "P3S optics: non-finite magnification -> magMin, zero >= 0");
    ok(!on.pitchKnown() && on.charge() == CrewGunOptics.CHARGE_DEFAULT && on.gravity() == CrewGunOptics.GRAVITY_DEFAULT && on.drag() == CrewGunOptics.DRAG_DEFAULT, "P3S optics: unknown pitch range / ballistics -> NaN / defaults");
    CrewGunOptics big = new CrewGunOptics(true, "us_tel", 30f, 0.2f, 100, 7, 1, 20f, -10f, 4f, -0.05f, 0.01f, false);
    ok(big.magMax() == CrewGunOptics.MAG_CAP && big.magDefault() == CrewGunOptics.MAG_MIN && !big.pitchKnown(), "P3S optics: max <= 10, default >= magMin, inverted pitch range unknown");
    ok(!CrewGunOptics.NONE.present() && CrewGunOptics.NONE.poceId() < 0, "P3S NONE = no scope");
    ok(new CrewGunOptics(true, "x".repeat(400), 5f, 2f, 0, 1, 1, -10f, 20f, 4f, -0.05f, 0.01f, false).reticle().length() == CrewGunOptics.RETICLE_MAX, "P3S optics: reticle id bounded for the packet");
    // another player's hands on the scope (modern scope) -> HAND, the crew keeps off; nothing of the crew occupies it (review B1)
    ok(CrewGunRules.decide(true, CrewGunRules.OWNER_HAND, true, true, true) == CrewGunRules.HAND_OWNED && !CrewGunRules.holdsMount(CrewGunRules.HAND_OWNED), "P3S somebody holds the scope -> HAND, not held by the crew");
    ok(new CrewGunIntent(true, 10, 5, 0, 0, 1, true).manual() && !new CrewGunIntent(true, 10, 5, 0, 0, 1).manual() && !new CrewGunIntent(true, 10, 95, 0, 0, 1, true).valid(), "P3S intent: manual flag, same checks (no new validation)");
    // review L4': the four exits clear each player's sight state (optics sent / manual) and the back end's optics, once each
    UUID pa = u(31), pb = u(32), pc = u(33);
    CrewGunOptics oa = new CrewGunOptics(true, "de_tzf", 5f, 2.5f, 100, 7, 1, -10f, 20f, 4f, -0.05f, 0.01f, false);
    CrewGunSightBook bk = new CrewGunSightBook();
    ok(bk.needsSend(pa, 1, oa), "P3S optics go to a player who never got them");
    bk.sent(pa, 1, oa);
    ok(!bk.needsSend(pa, 1, oa) && bk.needsSend(pa, 1, CrewGunOptics.NONE) && bk.needsSend(pa, 2, oa), "P3S optics resent only when changed / another ship");
    bk.opened(pa);
    ok(bk.needsSend(pa, 1, oa), "P3S optics resent when the sight opens (card 3.2)");
    ok(bk.manual(pa, 1, true) && !bk.manual(pa, 1, true) && bk.manual(pa) && bk.manual(pa, 1, false) && !bk.manual(pa), "P3S manual flag: change seen once each way");
    // exit 1: off the seat (got off / died / other dimension / logged out / unloaded)
    bk.sent(pa, 1, oa); bk.manual(pa, 1, true); bk.sent(pb, 1, oa); bk.manual(pb, 1, true);
    ok(bk.retain(java.util.List.of(pb)) == 1 && !bk.has(pa) && bk.has(pb) && bk.manual(pb), "P3S exit 1 (off the seat): that player's optics / manual dropped, the other kept");
    ok(bk.retain(java.util.List.of(pb)) == 0, "P3S exit 1 clears exactly once");
    ok(bk.forget(pb) == 1 && bk.forget(pb) == 0 && !bk.has(pb), "P3S exit 1 (logout / dimension): once");
    // exit 2: ship deleted / pooled
    bk.sent(pa, 1, oa); bk.manual(pa, 1, true); bk.sent(pc, 2, oa); bk.manual(pc, 2, true);
    ok(bk.shipGone(1) == 1 && !bk.has(pa) && bk.has(pc) && bk.shipGone(1) == 0, "P3S exit 2 (ship gone): its players' state dropped once, another ship's kept");
    // exit 4: back end changed (mount broken / disassembled)
    bk.sent(pa, 1, oa); bk.manual(pa, 1, true);
    ok(bk.backendChanged(1) == 1 && !bk.manual(pa) && bk.needsSend(pa, 1, oa) && bk.backendChanged(1) == 0 && bk.has(pc), "P3S exit 4 (back end changed): optics resent / manual off, once");
    // exit 3: server stopping
    bk.sent(pa, 1, oa); bk.manual(pa, 1, true);
    ok(bk.clear() == 2 && !bk.has(pa) && !bk.has(pc) && bk.clear() == 0, "P3S exit 3 (server stop): everything once");
    // the back end's optics cache: 20 ticks, dropped by ship gone / pooled / server stop
    CrewGunOpticsCache oc = new CrewGunOpticsCache();
    oc.put(1, oa, 100); oc.put(2, oa, 100);
    ok(oc.fresh(1, 100) == oa && oc.fresh(1, 119) == oa && oc.fresh(1, 120) == null && oc.last(1) == oa, "P3S optics cache: read again after 20 ticks (scope off / flipped within 20 t)");
    ok(oc.forget(1) && !oc.forget(1) && oc.last(1) == null && oc.last(2) == oa, "P3S optics cache: ship gone / pooled drops it once");
    ok(oc.clear() == 1 && oc.clear() == 0 && oc.size() == 0, "P3S optics cache: server stop drops all once");

    // ---------------- CREW-P3T part B (card 4.5): the turret gunner
    // owner: the turret's lease holder -> the crew's owner (CREW is free to the crew, review H1)
    ok(TurretCrewRules.owner(TurretLease.FREE) == CrewGunRules.OWNER_FREE && TurretCrewRules.owner(TurretLease.CREW) == CrewGunRules.OWNER_FREE
        && TurretCrewRules.owner(TurretLease.AI) == CrewGunRules.OWNER_AI && TurretCrewRules.owner(TurretLease.HAND) == CrewGunRules.OWNER_HAND, "P3T owner: FREE / CREW -> free, AI -> AI, HAND -> HAND");
    ok(CrewGunRules.decide(true, TurretCrewRules.owner(TurretLease.CREW), true, true, true) == CrewGunRules.GUN
        && CrewGunRules.decide(true, TurretCrewRules.owner(TurretLease.HAND), true, true, true) == CrewGunRules.HAND_OWNED, "P3T owner: the crew's own lease keeps it laying, /radar_turret makes it yield");
    // renewal (H1): on target (no command) and idle alike, 60 ticks - the lease stays the crew's; its expiry is real
    T tA = new T("A"), tB = new T("B");
    TurretCrewHold<T> th = new TurretCrewHold<>();
    CALLS.clear();
    for (long t = 1000; t < 1060; t++) th.take(tA, t, OPS);
    ok(tA.lease.holder(1060) == TurretLease.CREW && count("hold A") == 60, "P3T renewal: 60 ticks laid / idle, only hold() - the lease is still the crew's");
    ok(!tA.lease.claim(TurretLease.AI, 1060) && tA.lease.claim(TurretLease.HAND, 1060), "P3T renewal: the AI cannot write meanwhile, a hand can");
    TurretLease quiet = new TurretLease();
    quiet.claim(TurretLease.CREW, 1000);
    ok(quiet.holder(1041) == TurretLease.FREE, "P3T renewal: without hold() the lease runs out after 40 ticks (what renewal prevents)");
    // hand-over (M4): the gunner moves to a seat nearer B - A let go first, then B held, in one tick; never both the crew's
    tA = new T("A"); th = new TurretCrewHold<>(); CALLS.clear();
    th.take(tA, 2000, OPS);
    CALLS.clear();
    ok(th.take(tB, 2001, OPS) && th.held() == tB, "P3T hand-over: the held turret changes");
    ok(CALLS.equals(List.of("haltRing A", "haltGun A", "hold B")), "P3T hand-over: old let go first, then the new held (" + CALLS + ")");
    ok(tA.lease.holder(2001) == TurretLease.FREE && tB.lease.holder(2001) == TurretLease.CREW, "P3T hand-over: never two turrets with the crew's lease");
    boolean both = false;
    for (long t = 2002; t < 2100; t++) { th.take(t % 20 < 10 ? tA : tB, t, OPS); both |= tA.lease.holder(t) == TurretLease.CREW && tB.lease.holder(t) == TurretLease.CREW; }
    ok(!both, "P3T hand-over: 100 ticks of switching back and forth, no tick with both");
    // nearest to the gunner's seat (user 11-18, Q-T2); ties: shipyard order (y, z, x)
    int[][] rings = {{10, 64, 10}, {20, 64, 10}, {10, 64, 30}};
    ok(TurretCrewRules.nearest(rings, new int[]{12, 64, 10}) == 0 && TurretCrewRules.nearest(rings, new int[]{19, 64, 11}) == 1 && TurretCrewRules.nearest(rings, new int[]{10, 64, 28}) == 2, "P3T nearest: the turret nearest to the seat");
    ok(TurretCrewRules.nearest(rings, new int[]{15, 64, 10}) == 0 && TurretCrewRules.nearest(new int[][]{{20, 64, 10}, {10, 64, 10}}, new int[]{15, 64, 10}) == 1, "P3T nearest: equally near -> the first in shipyard order, whatever the list order");
    ok(TurretCrewRules.nearest(new int[][]{{0, 65, 0}, {0, 64, 1}}, new int[]{0, 64, 0}) == 1 && TurretCrewRules.nearest(new int[][]{{10, 64, 20}, {10, 64, 0}}, new int[]{10, 64, 10}) == 1, "P3T nearest: ties broken by y, then z");
    ok(TurretCrewRules.nearest(new int[0][], new int[]{0, 0, 0}) == -1 && TurretCrewRules.nearest(rings, null) == -1, "P3T nearest: none");
    // the seat the gun is chosen from: the controller's; none open: the last controller's while seated; else the first seat
    int[][] gseats = {{30, 64, 10}, {12, 64, 10}};
    ok(CrewGunRules.gunSeat(1, 0, gseats) == 1 && CrewGunRules.gunSeat(-1, 0, gseats) == 0 && CrewGunRules.gunSeat(-1, -1, gseats) == 1 && CrewGunRules.gunSeat(-1, -1, new int[0][]) == -1, "P3T gun seat: controller, last controller, first in shipyard order");
    int was = TurretCrewRules.nearest(rings, gseats[CrewGunRules.gunSeat(1, -1, gseats)]), now2 = TurretCrewRules.nearest(rings, gseats[CrewGunRules.gunSeat(0, 1, gseats)]);
    ok(was == 0 && now2 == 1, "P3T the controller changes seat -> the turret nearest to the new seat");
    // back ends (registration order = priority): turret > mount > none
    ok(CrewGunRules.pickIndex(-1, new boolean[]{true, true}) == 0 && CrewGunRules.pickIndex(-1, new boolean[]{false, true}) == 1 && CrewGunRules.pickIndex(-1, new boolean[]{false, false}) == -1, "P3T back end: turret > CBC mount > none");
    // user 11-18: a step up higher than a jump from where the mob stands is climbed (carried), up to 2.5 m, from beside it
    ok(!CrewRules.stepNeedsClimb(1.0, 1.0) && CrewRules.stepNeedsClimb(1.5, 1.0) && CrewRules.stepNeedsClimb(2.5, 1.0)
        && !CrewRules.stepNeedsClimb(2.6, 1.0) && !CrewRules.stepNeedsClimb(1.5, 1.7) && !CrewRules.stepNeedsClimb(-0.5, 0.5),
        "climb assist: 1.5 m step climbed, a jumpable 1.0 / over 2.5 m / from 1.7 m away / a step down is not");
    // user 11-18 "下车会掉进地里": the exit's last move is lifted onto the ground up to 2.5 m (was 1.2); none -> NaN (set down beside)
    ok(near(CrewRules.exitLift(64, 65.8), 1.8) && near(CrewRules.exitLift(64, 63), -1) && Double.isNaN(CrewRules.exitLift(64, 67))
        && Double.isNaN(CrewRules.exitLift(64, Double.NaN)), "exit lift: 1.8 m up onto the ground, 1 m down; 3 m / no ground -> NaN");
    double[] hmn = {0, 64, 0}, hmx = {4, 67, 6};
    ok(CrewRules.outsideHull(hmn, hmx, -0.4, 64, 3, 0.3) && !CrewRules.outsideHull(hmn, hmx, -0.2, 64, 3, 0.3) && !CrewRules.outsideHull(hmn, hmx, 2, 64, 3, 0.3)
        && CrewRules.outsideHull(hmn, hmx, 2, 67, 3, 0.3) && CrewRules.outsideHull(hmn, hmx, 2, 62, 3, 0.3),
        "put down outside the hull: half a body clear of its sides, or above / below it; at its edge or inside: no");
    // releases, each path exactly once (card 3.2 lifecycle table, review M1)
    T r1 = new T("R"); th = new TurretCrewHold<>(); CALLS.clear();
    th.take(r1, 3000, OPS);
    ok(count("hold R") == 1, "P3T lifecycle activation: the next pick takes it (hold)");
    CALLS.clear(); r1.stowing = true; th.stop(OPS); th.letGo(OPS);
    ok(count("haltRing R") == 1 && count("haltGun R") == 1 && th.held() == null, "P3T lifecycle stow begins: release + letGo in one tick halt once");
    CALLS.clear(); th.letGo(OPS);
    ok(CALLS.isEmpty(), "P3T lifecycle stowed: nothing more");
    T r2 = new T("C"); th = new TurretCrewHold<>(); th.take(r2, 3000, OPS); CALLS.clear(); r2.removed = true; th.stop(OPS); th.letGo(OPS);
    ok(CALLS.isEmpty() && th.held() == null, "P3T lifecycle cook-off / wreck: a removed block entity is never called");
    T r3 = new T("D"); th = new TurretCrewHold<>(); th.take(r3, 3000, OPS); CALLS.clear(); r3.gun = false; th.stop(OPS); th.letGo(OPS);
    ok(CALLS.equals(List.of("haltRing D")), "P3T lifecycle gun stripped: the ring's halt only (" + CALLS + ")");
    T r4 = new T("E"); th = new TurretCrewHold<>(); th.take(r4, 3000, OPS); CALLS.clear(); th.forget(); th.letGo(OPS);
    ok(CALLS.isEmpty() && th.held() == null, "P3T lifecycle ship gone / chunk unloaded / server stop: nothing written");
    T r5 = new T("F"); th = new TurretCrewHold<>(); th.take(r5, 3000, OPS); r5.lease.claim(TurretLease.HAND, 3001); CALLS.clear(); th.lost(); th.letGo(OPS);
    ok(CALLS.isEmpty() && r5.lease.holder(3001) == TurretLease.HAND, "P3T lifecycle a hand took it: nothing written, the hand keeps it");
    T r6 = new T("G"); th = new TurretCrewHold<>(); th.take(r6, 3000, OPS); CALLS.clear(); th.stop(OPS); th.take(r6, 3001, OPS); th.letGo(OPS);
    ok(CALLS.equals(List.of("haltRing G", "haltGun G", "hold G", "haltRing G", "haltGun G")), "P3T sight closed then reopened then let go: each path halts once (" + CALLS + ")");
    // the rounds: the turret's stores first, then the vehicle's
    ok(TurretCrewRules.source(2, 5) == TurretCrewRules.SRC_TURRET && TurretCrewRules.source(0, 5) == TurretCrewRules.SRC_SHIP && TurretCrewRules.source(0, 0) == TurretCrewRules.SRC_NONE, "P3T rounds: the turret's stores first, then the vehicle's");
    int[] tot = TurretCrewRules.total(new int[]{1, 2, 3}, new int[]{10, 0, 4});
    ok(tot[0] == 11 && tot[1] == 2 && tot[2] == 7 && TurretCrewRules.total(null, new int[]{1, 1, 1})[2] == 1, "P3T rounds: the sight counts both");
    ok(TurretCrewRules.shotsBetween(5, 9) == 4 && TurretCrewRules.shotsBetween(9, 2) == 0, "P3T autocannon: rounds of a burst from the monotonic counter, a reloaded counter counts none");
    // user 11-18: the crew's eye on a turret gun - where the barrel leaves the turret (TurretEyeRules)
    double[] e0 = {0, 0, 0}, ex = {1, 0, 0}, ey = {0, 1, 0};
    TurretEyeRules.Solid box = (x, y, z) -> x >= -2 && x < 2 && y >= -1 && y < 2 && z >= -2 && z < 2;          // a closed turret
    double[] eb = TurretEyeRules.eye(e0, ex, ey, 5, box);
    ok(eb[0] >= 2.0 + TurretEyeRules.AHEAD - 1e-9 && eb[0] <= 2.0 + TurretEyeRules.AHEAD + TurretEyeRules.STEP + 1e-9 && near(eb[1], TurretEyeRules.LIFT) && near(eb[2], 0) && TurretEyeRules.clear(eb, box), "turret eye: just past the mantlet face, lifted, clear of the turret");
    TurretEyeRules.Solid shell = (x, y, z) -> box.at(x, y, z) && (Math.abs(x) >= 1.5 || y >= 1.5 || y < -0.5 || Math.abs(z) >= 1.5);   // hollow inside
    double[] es = TurretEyeRules.eye(e0, ex, ey, 5, shell);
    ok(es[0] >= 2.0 && TurretEyeRules.clear(es, shell), "turret eye: the air pocket around the breech is still inside the turret");
    double[] eo = TurretEyeRules.eye(e0, ex, ey, 5, (x, y, z) -> false);
    ok(near(eo[0], TurretEyeRules.AHEAD) && near(eo[1], TurretEyeRules.LIFT), "turret eye: an open turret - above the breech");
    // user 11-19 ("送药包的时候就没有播放动画"; "没有和 CBC 的这个炮闩联动"): the QF breech driven - open, both rams in one cycle, close
    ok(CrewAutoloaderRules.breechSpeed(5) == 1 && CrewAutoloaderRules.breechSpeed(4) == 1 && CrewAutoloaderRules.breechSpeed(6) == 2 && CrewAutoloaderRules.breechSpeed(20) == 4,
            "breech: CBC's default opening (5 ticks) untouched; a slower server config run faster, to about 5 ticks");
    ok(CrewAutoloaderRules.breechState(0, 5, 0) == CrewAutoloaderRules.BREECH_CLOSED && CrewAutoloaderRules.breechState(0, 5, 1) == CrewAutoloaderRules.BREECH_MOVING
            && CrewAutoloaderRules.breechState(3, 5, 1) == CrewAutoloaderRules.BREECH_MOVING && CrewAutoloaderRules.breechState(5, 5, 0) == CrewAutoloaderRules.BREECH_OPEN
            && CrewAutoloaderRules.breechState(5, 5, -1) == CrewAutoloaderRules.BREECH_MOVING && CrewAutoloaderRules.breechState(0, 5, -1) == CrewAutoloaderRules.BREECH_CLOSED
            && CrewAutoloaderRules.breechState(1, 0, 0) == CrewAutoloaderRules.BREECH_OPEN, "breech: closed / moving / open as CBC's progress and direction say (closing never reads open)");
    int Q_OPEN = CrewAutoloaderRules.BREECH_OPEN, Q_MOV = CrewAutoloaderRules.BREECH_MOVING;
    int[] qb1 = CrewAutoloaderRules.step(CrewAutoloaderRules.LIFT_CASSETTE, CrewAutoloaderRules.LIFT_TICKS - 1, 30, true, true, CrewAutoloaderRules.BORE_EMPTY, -1, Q_MOV);
    ok(qb1[0] == CrewAutoloaderRules.RAM_PROJECTILE && qb1[1] == CrewAutoloaderRules.A_NONE, "breech: the chain never strokes into a breech still opening");
    int[] qb2 = CrewAutoloaderRules.step(CrewAutoloaderRules.RAM_PROJECTILE, 2, 30, true, true, CrewAutoloaderRules.BORE_EMPTY, -1, Q_OPEN);
    ok(qb2[0] == CrewAutoloaderRules.RAM_PROJECTILE && qb2[1] == CrewAutoloaderRules.A_RAM_SHOT, "breech: open - the projectile at once (no retry cadence)");
    int[] qb3 = CrewAutoloaderRules.step(CrewAutoloaderRules.STEP_TIER, CrewAutoloaderRules.STEP_TICKS - 1, 30, true, true, CrewAutoloaderRules.BORE_SHOT, -1, Q_OPEN);
    ok(qb3[0] == CrewAutoloaderRules.RAM_CHARGE && qb3[1] == CrewAutoloaderRules.A_RAM_CHARGE, "breech: the charge right after the step, the same cycle (no 40-tick loading cooldown)");
    int[] qb4 = CrewAutoloaderRules.step(CrewAutoloaderRules.RAM_CHARGE, 20, 30, true, true, CrewAutoloaderRules.BORE_READY, CrewAutoloaderRules.RAM_TICKS - 1, Q_OPEN);
    ok(qb4[0] == CrewAutoloaderRules.LOWER_CASSETTE && qb4[1] == CrewAutoloaderRules.A_CLOSE_BREECH, "breech: closed once the chain is back from the charge");
    int[] qb5 = CrewAutoloaderRules.step(CrewAutoloaderRules.RAM_CHARGE, CrewAutoloaderRules.BREECH_WAIT - 1, 30, true, true, CrewAutoloaderRules.BORE_SHOT, -1, Q_MOV);
    int[] qb6 = CrewAutoloaderRules.step(CrewAutoloaderRules.RAM_CHARGE, CrewAutoloaderRules.BREECH_WAIT - 2, 30, true, true, CrewAutoloaderRules.BORE_SHOT, -1, Q_MOV);
    ok(qb5[1] == CrewAutoloaderRules.A_ABORT && qb5[0] == CrewAutoloaderRules.LOWER_CASSETTE && qb6[1] == CrewAutoloaderRules.A_NONE && CrewAutoloaderRules.BREECH_WAIT > CrewAutoloaderRules.RAM_WAIT,
            "breech: a stuck breech is waited out up to 200 ticks (not the old 40), then the cassette goes down with its rounds");
    int[] qb7 = CrewAutoloaderRules.step(CrewAutoloaderRules.RAM_CHARGE, 20, 30, true, true, CrewAutoloaderRules.BORE_READY, CrewAutoloaderRules.RAM_TICKS - 1, CrewAutoloaderRules.BREECH_NONE);
    ok(qb7[1] == CrewAutoloaderRules.A_NONE && CrewAutoloaderRules.step(CrewAutoloaderRules.RAM_CHARGE, 3, 30, true, true, CrewAutoloaderRules.BORE_SHOT, -1, CrewAutoloaderRules.BREECH_NONE)[1] == CrewAutoloaderRules.A_RAM_CHARGE,
            "breech: no QF breech - the closed-breech insert as before (retry cadence, no close)");
    // a full adjacent-cassette cycle with the QF breech (opened during SELECT): projectile and charge in the same cycle, ~7 s
    int qph = CrewAutoloaderRules.SELECT, qt = 0, qticks = 0, qram = -1, qbore = CrewAutoloaderRules.BORE_EMPTY, qshot = -1, qchg = -1, qclose = -1, qsel = CrewAutoloaderRules.selectTicks(0, 22.5);
    for (int k = 0; k < 400 && qph != CrewAutoloaderRules.IDLE; k++, qt++) {
        int[] rr = CrewAutoloaderRules.step(qph, qticks, qsel, true, true, qbore, qram, qt >= 5 ? Q_OPEN : Q_MOV);
        if (rr[1] == CrewAutoloaderRules.A_RAM_SHOT) { qbore = CrewAutoloaderRules.BORE_SHOT; qshot = qt; }
        if (rr[1] == CrewAutoloaderRules.A_RAM_CHARGE) { qbore = CrewAutoloaderRules.BORE_READY; qchg = qt; }
        if (rr[1] == CrewAutoloaderRules.A_CLOSE_BREECH) qclose = qt;
        boolean took = rr[1] == CrewAutoloaderRules.A_RAM_SHOT || rr[1] == CrewAutoloaderRules.A_RAM_CHARGE;
        if (rr[0] != qph) { qph = rr[0]; qticks = 0; qram = took ? 0 : -1; } else { qticks++; qram = took ? 0 : qram >= 0 ? qram + 1 : -1; }
    }
    ok(qph == CrewAutoloaderRules.IDLE && qshot > 0 && qchg > qshot && qchg - qshot <= CrewAutoloaderRules.RAM_TICKS + CrewAutoloaderRules.STEP_TICKS + 2 && qclose > qchg && qt >= 115 && qt <= 145,
            "breech: adjacent cassette - projectile, charge (same cycle), close; the whole cycle ~6-7 s (" + qt + " ticks; shot " + qshot + ", charge " + qchg + ", close " + qclose + ")");
    // user 11-19: a scope's eye - from the scope itself, pushed forward along the bore only past the turret's cells
    double[] sc0 = {-1, 1.12, -1}, sx = {1, 0, 0};
    TurretEyeRules.Solid scopeCell = (x, y, z) -> x >= -1.5 && x < -0.5 && y >= 0.5 && y < 1.5 && z >= -1.5 && z < -0.5;
    double[] sa = TurretEyeRules.ahead(sc0, sx, 8, scopeCell);
    ok(sa != null && sa[0] > -0.5 && sa[0] < -0.5 + TurretEyeRules.CLEAR + TurretEyeRules.STEP + 1e-9 && near(sa[1], 1.12) && near(sa[2], -1) && TurretEyeRules.clear(sa, scopeCell),
            "scope eye: just past its own cell, the scope's height and side kept (not over the barrel)");
    double[] sf = TurretEyeRules.ahead(new double[]{3, 1.12, -1}, sx, 8, scopeCell);
    ok(sf != null && near(sf[0], 3) && near(sf[1], 1.12), "scope eye: already clear - stays at the scope");
    TurretEyeRules.Solid plate = (x, y, z) -> scopeCell.at(x, y, z) || (x >= 1 && x < 2 && Math.abs(z) < 2 && y >= 0 && y < 2);   // a front plate ahead
    double[] sp = TurretEyeRules.ahead(sc0, sx, 8, plate);
    ok(sp != null && sp[0] >= 2.0 && TurretEyeRules.clear(sp, plate), "scope eye: past the last turret cell on the line (a front plate), not in the air pocket before it");
    ok(TurretEyeRules.ahead(sc0, sx, 8, (x, y, z) -> true) == null, "scope eye: never clear within reach - null (the caller falls back)");
    // user 11-19: what an open crew sight hides, the bore mark, the round field's edge, third-person control
    ok(CrewSightRules.hides(true, true, false, false) && CrewSightRules.hides(true, false, true, false) && CrewSightRules.hides(true, false, false, true)
            && !CrewSightRules.hides(false, true, true, true) && !CrewSightRules.hides(true, false, false, false), "sight hides only its own gun / turret part / live blocks, and only while open");
    ok(!CrewSightRules.boreMark(0.2, false) && CrewSightRules.boreMark(0.31, false) && CrewSightRules.boreMark(0.0, true) && !CrewSightRules.boreMark(Double.NaN, false),
            "bore mark: off the reticle by > 0.3 deg, or laid (it then sits on the reticle)");
    double[] lof = CrewSightRules.laidOffset(new double[]{179, -6.2}, new double[]{-179, -1});
    ok(lof != null && near(lof[0], -2) && near(lof[1], -5.2), "bore mark: the laid offset (yaw wrapped across 180, superelevation in pitch)");
    double[] lm = CrewSightRules.markAngles(new double[]{179, -6.2}, lof);
    ok(lm != null && near(((lm[0] + 540) % 360) - 180, -179) && near(lm[1], -1), "bore mark: laid, the mark is the line of sight (on the reticle)");
    ok(!CrewSightRules.takeLaidOffset(true, CrewSightRules.LAID_STEADY - 1) && CrewSightRules.takeLaidOffset(true, CrewSightRules.LAID_STEADY) && !CrewSightRules.takeLaidOffset(false, 100),
            "bore mark: a 'laid' status right after a mouse move (stale, 5-tick status) does not reset the offset");
    double[] lt = CrewSightRules.markAngles(new double[]{189, -6.2}, lof);
    ok(near(lt[0] - lm[0], 10) && near(lt[1], -1), "bore mark: the gun 10 deg off while it turns - the mark 10 deg off the reticle");
    // user 11-19: the sight's rounds count the carousel's cassettes (projectiles by kind + charges) with the other stores
    int[] tl = CrewAmmoRules.tally(new int[]{CrewAmmoRules.AP, CrewAmmoRules.HE, CrewAmmoRules.CARTRIDGE, CrewAmmoRules.AP, CrewAmmoRules.NONE, CrewAmmoRules.CARTRIDGE},
            new int[]{4, 4, 8, 3, 9, 2});
    ok(tl[0] == 7 && tl[1] == 4 && tl[2] == 10 && CrewAmmoRules.tally(null, null)[0] == 0, "sight rounds: carousel AP 4 / HE 4 / charges 8 + chest AP 3 / charges 2 = AP 7, HE 4, charges 10 (spent / other items not counted)");
    ok(CrewSightRules.loadLine(true, CrewGunRules.R_AUTOLOAD) == CrewSightRules.LOAD_LOADED && CrewSightRules.loadLine(false, CrewGunRules.R_AUTOLOAD) == CrewSightRules.LOAD_LOADING
            && CrewSightRules.loadLine(false, CrewGunRules.R_RELOADING) == CrewSightRules.LOAD_LOADING && CrewSightRules.loadLine(false, CrewGunRules.R_NO_AMMO) == CrewSightRules.LOAD_EMPTY
            && CrewSightRules.loadLine(false, CrewGunRules.R_NONE) == CrewSightRules.LOAD_EMPTY && CrewSightRules.loadKey(CrewSightRules.LOAD_EMPTY).endsWith("unloaded"),
            "sight: 'loading' only while a load really runs (carousel cycle / crew loader), else 'not loaded'");
    ok(CrewSightRules.markScale(2) == 1 && CrewSightRules.markScale(8) == 2 && CrewSightRules.markScale(40) == 2.5 && CrewSightRules.markScale(Double.NaN) == 1,
            "third person: the marks grow with the camera's distance (1x at 4 blocks, at most 2.5x)");
    ok(near(CrewSightRules.angleDeg(new double[]{1, 0, 0}, new double[]{0, 1, 0}), 90) && Double.isNaN(CrewSightRules.angleDeg(new double[]{0, 0, 0}, sx)), "angle between directions");
    double soft = 1.5 / 510;
    boolean maskUp = true;
    for (double mr = 0; mr < 1.2; mr += 0.001) maskUp &= CrewSightRules.maskAlpha(mr + 0.001, soft) >= CrewSightRules.maskAlpha(mr, soft) - 1e-12;
    ok(maskUp && CrewSightRules.maskAlpha(0, soft) == 0 && CrewSightRules.maskAlpha(0.9, soft) == 0 && CrewSightRules.maskAlpha(1.01, soft) > 1 - 1e-9
            && CrewSightRules.maskAlpha(0.995, soft) > 0.3 && CrewSightRules.maskAlpha(0.995, soft) < 0.6, "round field: clear inside, a smooth dark rim, black outside, rising");
    double e0a = CrewSightRules.maskAlpha(1 - soft / 2, soft), e1a = CrewSightRules.maskAlpha(1 + soft / 2, soft);
    ok(e0a < 0.6 && e1a > 1 - 1e-9 && CrewSightRules.maskAlpha(1, soft) > e0a && CrewSightRules.maskAlpha(1, soft) < 1, "round field: the edge blends over one pixel (no stair steps)");
    ok(CrewSightRules.thirdPerson(true, false, false, true, CrewGunRules.GUN, true) && CrewSightRules.thirdPerson(true, false, false, true, CrewGunRules.IDLE, true)
            && !CrewSightRules.thirdPerson(true, true, false, true, CrewGunRules.GUN, true) && !CrewSightRules.thirdPerson(true, false, true, true, CrewGunRules.GUN, true)
            && !CrewSightRules.thirdPerson(false, false, false, true, CrewGunRules.GUN, true) && !CrewSightRules.thirdPerson(true, false, false, false, CrewGunRules.GUN, true)
            && !CrewSightRules.thirdPerson(true, false, false, true, CrewGunRules.AI_OWNED, true) && !CrewSightRules.thirdPerson(true, false, false, true, CrewGunRules.GUN, false),
            "third person: seated, sight closed, no screen, detached camera, the gun ours (GUN / IDLE with a sight)");
    ok(CrewSightRules.onScreen(5, 10, 10, 100, 100) && !CrewSightRules.onScreen(-1, 10, 10, 100, 100) && !CrewSightRules.onScreen(5, 120, 10, 100, 100), "third person: the bore marker only when in front and on the screen");
    // ---------------- user 11-19: the round's flight (CrewTrajectory), real ballistics, the gunner's camera, the far aim
    ok(near(CrewTrajectory.gravity(0), -0.05) && near(CrewTrajectory.gravity(0.07), -0.07) && near(CrewTrajectory.gravity(-0.03), -0.03)
            && near(CrewTrajectory.gravity(Double.NaN), -0.05), "trajectory: CBC gravity sign (positive pulls down, 0 = -0.05)");
    double[] trl = {0, 0, 0, 8, 0, 0}, trq = {0, 0, 0, 8, 0, 0};
    CrewTrajectory.step(trl, -0.05, 0.01, false);
    CrewTrajectory.step(trq, -0.05, 0.01, true);
    ok(near(trl[0], 7.995) && near(trl[3], 7.99) && near(trl[1], -0.025) && near(trl[4], -0.05), "trajectory: a linear-drag tick (pos += v + F/2, v += F)");
    ok(near(trq[0], 7.96) && near(trq[3], 7.92), "trajectory: a quadratic-drag tick (drag x speed)");
    double[] tc = {0, 0, 0, 0.5, 0, 0};
    CrewTrajectory.step(tc, 0, 2, false);
    ok(near(tc[3], 0) && near(tc[0], 0.25), "trajectory: drag never more than the speed");
    double tv = 2 / Math.sqrt(2);
    double[] par = CrewTrajectory.impact(new double[]{0, 0, 0}, new double[]{1, 1, 0}, 2, 0.05, 0, false, 0, null);
    ok(par != null && Math.abs(par[0] - 80) < 0.1 && par[3] == 57 && near(par[1], 0), "trajectory: no drag = the parabola (range v^2 sin 2a / g = 80, lands in tick 57)");
    double[] lin = CrewTrajectory.impact(new double[]{0, 0, 0}, CrewGunRules.dir(0, -5), 8, -0.05, 0.01, false, -60, null);
    double[] quad = CrewTrajectory.impact(new double[]{0, 0, 0}, CrewGunRules.dir(0, -5), 8, -0.05, 0.01, true, -60, null);
    ok(lin != null && quad != null && Math.hypot(lin[0], lin[2]) > Math.hypot(quad[0], quad[2]) + 50, "trajectory: CBC's linear drag carries much farther than a quadratic one");
    CrewTrajectory.Hit wall = (ax, ay, az, bx, by, bz) -> ax < 100 && bx >= 100 ? (100 - ax) / (bx - ax) : Double.NaN;
    double[] hw = CrewTrajectory.impact(new double[]{0, 10, 0}, new double[]{1, 0, 0}, 8, -0.05, 0.01, false, -64, wall);
    ok(hw != null && near(hw[0], 100) && hw[1] < 10 && hw[1] > 5 && hw[3] == 13, "trajectory: stops where the segment meets the wall, at that fraction");
    double[] hf = CrewTrajectory.impact(new double[]{0, 10, 0}, new double[]{1, 0, 0}, 8, -0.05, 0.01, false, 0, null);
    ok(hf != null && near(hf[1], 0) && hf[0] > 50 && hf[3] > 0, "trajectory: stops at the floor");
    double[] hm = CrewTrajectory.impact(new double[]{0, 0, 0}, new double[]{0, 1, 0}, 20, -0.05, 0, false, Double.NEGATIVE_INFINITY, null);
    ok(hm != null && hm[3] == -1, "trajectory: MAX_TICKS without a hit - the last point, ticks -1");
    ok(CrewTrajectory.impact(null, new double[]{1, 0, 0}, 8, -0.05, 0, false, 0, null) == null
            && CrewTrajectory.impact(new double[]{0, 0, 0}, new double[]{0, 0, 0}, 8, -0.05, 0, false, 0, null) == null
            && CrewTrajectory.impact(new double[]{0, 0, 0}, new double[]{1, 0, 0}, 0, -0.05, 0, false, 0, null) == null, "trajectory: a bad start is null");
    double[] spec = {8, -0.05, 0.01, 0}, prb = {7.5, -0.05, 0.01, 0}, lst = {6, -0.04, 0.02, 1};
    ok(CrewSightRules.ballistics(prb, lst, spec) == prb && CrewSightRules.ballistics(null, lst, spec) == lst
            && CrewSightRules.ballistics(null, null, spec) == spec && CrewSightRules.ballistics(new double[]{0.1, -0.05, 0.01, 0}, lst, spec) == lst
            && CrewSightRules.ballistics(new double[]{8, Double.NaN, 0.01, 0}, null, spec) == spec && CrewSightRules.ballistics(null, null, null) == null,
            "ballistics: the breech round, else the last one read, else the spec");
    ok(CrewSightRules.ballisticsChanged(prb, null) && !CrewSightRules.ballisticsChanged(prb, prb.clone()) && !CrewSightRules.ballisticsChanged(null, null)
            && CrewSightRules.ballisticsChanged(spec, new double[]{8, -0.05, 0.01, 1}) && CrewSightRules.ballisticsChanged(spec, prb), "ballistics: changed");
    ok(near(CrewSightRules.gunnerCamBase(5), 13) && near(CrewSightRules.gunnerCamBase(7), 16.6) && near(CrewSightRules.gunnerCamBase(1), 6)
            && near(CrewSightRules.gunnerCamBase(40), 30) && near(CrewSightRules.gunnerCamBase(Double.NaN), 13), "gunner cam: 1.8 x the hull's longest side + 4, 6..30");
    ok(near(CrewSightRules.gunnerZoom(1, 1), 0.9) && near(CrewSightRules.gunnerZoom(1, -1), 1.1) && near(CrewSightRules.gunnerZoom(1, -20), 1.8)
            && near(CrewSightRules.gunnerZoom(1.8, 20), 0.6) && near(CrewSightRules.gunnerZoom(0.6, -4), 1.0) && near(CrewSightRules.gunnerZoom(Double.NaN, 0), 1),
            "gunner cam: the wheel zooms 0.6 .. 1.8 in 0.1 steps, up = closer, back to 1 exactly");
    ok(near(CrewSightRules.gunnerPitch(-80), -25) && near(CrewSightRules.gunnerPitch(60), 40) && near(CrewSightRules.gunnerPitch(10), 10)
            && near(CrewSightRules.gunnerPitch(Double.NaN), 0), "gunner cam: pitch 25 up .. 40 down");
    double[] gcz = CrewSightRules.gunnerCam(new double[]{0, 0, 0}, new double[]{0, 0, 1}, 13);
    double gs = Math.sin(Math.toRadians(20)), gk = Math.cos(Math.toRadians(20));
    double[] gcd = CrewSightRules.gunnerCam(new double[]{10, 70, 10}, new double[]{0, -gs, gk}, 13);
    ok(near(gcz[0], 0) && near(gcz[1], 13 * CrewSightRules.GUNNER_CAM_RISE) && near(gcz[2], -13) && near(gcd[1], 70 + 13 * gs + 13 * CrewSightRules.GUNNER_CAM_RISE)
            && near(gcd[2], 10 - 13 * gk), "gunner cam: orbits the pivot - behind it along the look, raised a fifth of the distance");
    ok(near(CrewSightRules.gunnerPullIn(13, Double.NaN), 13) && near(CrewSightRules.gunnerPullIn(13, 8), 7.7) && near(CrewSightRules.gunnerPullIn(13, 1), 3)
            && near(CrewSightRules.gunnerPullIn(13, 20), 13) && near(CrewSightRules.gunnerPullIn(2, 1), 2), "gunner cam: pulled in 0.3 short of a hit, never nearer than 3");
    ok(near(CrewSightRules.follow(Double.NaN, 5, 0.1, 0.12), 5) && near(CrewSightRules.follow(0, 10, 0.12, 0.12), 10 * (1 - Math.exp(-1)))
            && near(CrewSightRules.follow(3, 10, 0, 0.12), 3) && CrewSightRules.follow(0, 10, 5, 0.12) <= 10, "gunner cam: the springs (no overshoot)");
    ok(near(CrewSightRules.reloadArc(true, CrewGunRules.R_NONE, 0, 140), 1) && near(CrewSightRules.reloadArc(false, CrewGunRules.R_RELOADING, 70, 140), 0.5)
            && near(CrewSightRules.reloadArc(false, CrewGunRules.R_AUTOLOAD, 500, 140), 0.97) && near(CrewSightRules.reloadArc(false, CrewGunRules.R_NO_AMMO, 70, 140), 0)
            && near(CrewSightRules.reloadArc(false, CrewGunRules.R_NO_HE, 70, 140), 0) && near(CrewSightRules.reloadArc(false, CrewGunRules.R_RELOADING, 70, Double.NaN), 0.5)
            && near(CrewSightRules.reloadArc(false, CrewGunRules.R_RELOADING, -5, 140), 0), "reload arc: full when loaded, empty with nothing to load, else time over the cycle (short of full)");
    ok(near(CrewSightRules.learnReload(140, 100), 100) && near(CrewSightRules.learnReload(140, 5), 140) && near(CrewSightRules.learnReload(140, 5000), 140),
            "reload arc: learns a seen cycle, ignores nonsense");
    ok(CrewSightRules.thirdAimFar(3, 0, -10) && !CrewSightRules.thirdAimFar(50, -5, -10) && CrewSightRules.thirdAimFar(50, -12, -10)
            && !CrewSightRules.thirdAimFar(50, -10.2, -10) && !CrewSightRules.thirdAimFar(50, -20, Double.NaN) && CrewSightRules.thirdAimFar(Double.NaN, 0, -10),
            "third person: next to the gun or below its depression - aim along the camera line instead");
    ok(CrewSightRules.thirdFresh(0, false) && CrewSightRules.thirdFresh(20, false) && !CrewSightRules.thirdFresh(21, false)
            && CrewSightRules.thirdFresh(60, true) && CrewSightRules.thirdFresh(100, true) && !CrewSightRules.thirdFresh(101, true) && CrewSightRules.thirdFresh(-3, true) && CrewSightRules.thirdFresh(-3, false),
            "third person: 20 ticks of status to start, held 100 once on (a lagging server does not drop the camera)");
    ok(!CrewSightRules.thirdReasonShown(CrewGunRules.R_NONE) && !CrewSightRules.thirdReasonShown(CrewGunRules.R_LAYING)
            && !CrewSightRules.thirdReasonShown(CrewGunRules.R_RELOADING) && !CrewSightRules.thirdReasonShown(CrewGunRules.R_AUTOLOAD)
            && CrewSightRules.thirdReasonShown(CrewGunRules.R_REACH) && CrewSightRules.thirdReasonShown(CrewGunRules.R_NO_AMMO),
            "third person: no word for laying / reloading (the marks show them); other reasons on the bottom line");
    // CREW-DES-1: commander designation - who may, when the gunner takes it back, when it is done
    int CMD = CrewSeatAssign.ROLE_COMMANDER;
    ok(CrewDesignateRules.validate(CMD, true, CrewGunRules.OWNER_FREE, CrewGunRules.GUN, 1) == CrewDesignateRules.OK
            && CrewDesignateRules.validate(CMD, true, CrewGunRules.OWNER_AI, CrewGunRules.IDLE, 2) == CrewDesignateRules.OK,
            "designate: a commander, the crew holding the gun (GUN / IDLE), up to 2 a tick");
    ok(CrewDesignateRules.validate(CrewSeatAssign.ROLE_GUNNER, true, 0, CrewGunRules.GUN, 1) == CrewDesignateRules.R_NOT_COMMANDER
            && CrewDesignateRules.validate(CrewSeatAssign.ROLE_DRIVER, true, 0, CrewGunRules.GUN, 1) == CrewDesignateRules.R_NOT_COMMANDER
            && CrewDesignateRules.validate(CMD, true, CrewGunRules.OWNER_TAOV, CrewGunRules.TAOV_OWNED, 1) == CrewDesignateRules.R_TAOV
            && CrewDesignateRules.validate(CMD, true, CrewGunRules.OWNER_HAND, CrewGunRules.HAND_OWNED, 1) == CrewDesignateRules.R_HAND
            && CrewDesignateRules.validate(CMD, false, 0, CrewGunRules.NO_GUN, 1) == CrewDesignateRules.R_NO_GUN
            && CrewDesignateRules.validate(CMD, true, CrewGunRules.OWNER_AI, CrewGunRules.AI_OWNED, 1) == CrewDesignateRules.R_NOT_OURS
            && CrewDesignateRules.validate(CMD, true, 0, CrewGunRules.GUN, 3) == CrewDesignateRules.R_RATE,
            "designate: refused off the commander's seat, under TAOV / hands, without a gun, not the crew's, a third a tick");
    // user 11-24: an empty gunner's seat - the commander takes the gun; a gunner sitting down takes it from him without a release
    int st0 = CrewDesignateRules.state(true, CrewGunRules.OWNER_FREE, false, false, false, true);
    int st1 = CrewDesignateRules.state(true, CrewGunRules.OWNER_FREE, false, false, false, false);
    int stAi = CrewDesignateRules.state(true, CrewGunRules.OWNER_AI, false, false, false, true);
    int stAi0 = CrewDesignateRules.state(true, CrewGunRules.OWNER_AI, false, false, false, false);
    int stG = CrewDesignateRules.state(true, CrewGunRules.OWNER_FREE, true, false, false, true);
    ok(st0 == CrewDesignateRules.CMD_HELD && CrewDesignateRules.holds(st0) && CrewDesignateRules.validate(CMD, true, 0, st0, 1) == CrewDesignateRules.OK
            && CrewDesignateRules.validate(CMD, true, 0, CrewGunRules.NO_GUNNER, 1) == CrewDesignateRules.OK
            && stAi == CrewDesignateRules.CMD_HELD && stAi0 == CrewGunRules.AI_OWNED,
            "takeover: an empty gunner's seat + a designation = the commander holds the gun (an AI's too)");
    ok(st1 == CrewGunRules.NO_GUNNER && !CrewDesignateRules.holds(st1) && CrewGunRules.stopOnRelease(st1) && !CrewDesignateRules.holds(stAi0)
            && CrewDesignateRules.state(true, CrewGunRules.OWNER_TAOV, false, false, false, true) == CrewGunRules.TAOV_OWNED
            && CrewDesignateRules.state(true, CrewGunRules.OWNER_HAND, false, false, false, true) == CrewGunRules.HAND_OWNED
            && CrewDesignateRules.state(true, CrewGunRules.OWNER_CAMPAIGN, false, false, false, true) == CrewGunRules.CAMPAIGN_OWNED,
            "takeover: the designation over = released (back to the AI); TAOV / hands / campaign never taken");
    ok(stG == CrewGunRules.IDLE && CrewDesignateRules.gunnerTookOver(CrewDesignateRules.CMD_HELD, stG) && CrewDesignateRules.holds(stG)
            && !CrewDesignateRules.gunnerTookOver(CrewDesignateRules.CMD_HELD, CrewDesignateRules.CMD_HELD)
            && !CrewDesignateRules.gunnerTookOver(CrewDesignateRules.CMD_HELD, CrewGunRules.NO_GUNNER) && !CrewDesignateRules.gunnerTookOver(CrewGunRules.IDLE, CrewGunRules.GUN),
            "takeover: a gunner sitting down takes the gun straight (still held, no release)");
    double[] dc = CrewDesignateRules.clampRange(new double[]{0, 0, 0}, new double[]{0, 0, 300}, 100);
    double[] dn = CrewDesignateRules.clampRange(new double[]{0, 0, 0}, new double[]{30, 0, 40}, 100);
    ok(dc != null && near(dc[2], 100) && dn != null && near(dn[0], 30) && near(dn[1], 0) && near(dn[2], 40)
            && CrewDesignateRules.clampRange(new double[]{0, 0, 0}, new double[]{Double.NaN, 0, 0}, 100) == null, "designate: the point held within the gun's range");
    double[] g0 = CrewGunRules.dir(10, 0), g1 = CrewGunRules.dir(11.2, 0), g2 = CrewGunRules.dir(11.7, 0), g3 = CrewGunRules.dir(10, 1.8);
    ok(!CrewDesignateRules.gunnerCancels(g0, g1) && CrewDesignateRules.gunnerCancels(g0, g2) && CrewDesignateRules.gunnerCancels(g0, g3)
            && !CrewDesignateRules.gunnerCancels(null, g2), "designate: the gunner's line moving more than 1.5 deg takes the gun back");
    int dh = 0;
    for (int i = 0; i < 9; i++) dh = CrewDesignateRules.onPoint(dh, 0.2, false);
    boolean nine = !CrewDesignateRules.done(dh);
    dh = CrewDesignateRules.onPoint(dh, 0.3, false);
    ok(nine && CrewDesignateRules.done(dh) && CrewDesignateRules.onPoint(7, 0.31, false) == 0 && CrewDesignateRules.onPoint(7, Double.NaN, false) == 0,
            "designate: done after 10 ticks in a row within 0.3 deg, a miss starts again");
    ok(CrewDesignateRules.onPoint(7, 0.1, true) == 0 && !CrewDesignateRules.done(CrewDesignateRules.onPoint(9, 0.0, true)),
            "designate: in a loading window only the traverse follows - never done until the elevation is back");
    ok(!CrewDesignateRules.timedOut(100, 300) && CrewDesignateRules.timedOut(100, 301), "designate: 200 ticks at most");
    ok(CrewDesignateRules.refresh(true, 2) && CrewDesignateRules.refresh(true, 5) && !CrewDesignateRules.refresh(true, 6)
            && !CrewDesignateRules.refresh(false, 2) && !CrewDesignateRules.refresh(true, -1) && CrewDesignateRules.OVERRIDE_EVERY <= CrewDesignateRules.REFRESH_TICKS,
            "override: the same commander's packets while held only move the point");
    // user 11-24: a camera per seat - commander orbits, gunner on the turret, driver / others on the hull with a turning head
    ok(CrewSightRules.seatCam(CrewSeatAssign.ROLE_COMMANDER) == CrewSightRules.CAM_ORBIT && CrewSightRules.seatCam(CrewSeatAssign.ROLE_GUNNER) == CrewSightRules.CAM_TURRET
            && CrewSightRules.seatCam(CrewSeatAssign.ROLE_DRIVER) == CrewSightRules.CAM_HULL && CrewSightRules.seatCam(CrewSeatAssign.ROLE_OTHER) == CrewSightRules.CAM_HULL,
            "seat cams: commander orbit, gunner turret, driver and others hull");
    ok(near(CrewSightRules.wrap180(190), -170) && near(CrewSightRules.wrap180(-190), 170) && near(CrewSightRules.wrap180(540), -180)
            && near(CrewSightRules.headClamp(75, 60), 60) && near(CrewSightRules.headClamp(-75, 60), -60) && near(CrewSightRules.headClamp(370, 60), 10)
            && near(CrewSightRules.headClamp(300, 60), -60), "hull cam: the head's turn wrapped and held to +-60");
    ok(near(CrewSightRules.headReturn(40, 0.3, 0.1), 40) && CrewSightRules.headReturn(40, 0.7, 0.1) < 40 && CrewSightRules.headReturn(40, 0.7, 0.1) > 0
            && near(CrewSightRules.headReturn(-40, 5, 100), 0) && near(CrewSightRules.headReturn(Double.NaN, 1, 0.1), 0),
            "hull cam: the head stays while the mouse moves, comes back to the front after 0.6 s rest");
    double[] orc = CrewSightRules.orbitCam(new double[]{0, 0, 0}, new double[]{0, 0, 1}, 10, CrewSightRules.TURRET_CAM_RISE);
    ok(near(orc[1], 10 * CrewSightRules.TURRET_CAM_RISE) && near(orc[2], -10) && CrewSightRules.TURRET_CAM_RISE < CrewSightRules.GUNNER_CAM_RISE
            && CrewSightRules.TURRET_CAM_SHARE < 1 && CrewSightRules.TURRET_PIVOT_UP < CrewSightRules.GUNNER_PIVOT_UP,
            "turret cam: behind the turret, lower and nearer than the commander's");
    // user 11-24: War Thunder's two marks - the barrel ring on the centre cross, and pinned to the edge when off screen
    ok(CrewSightRules.markOn(320, 180, 320, 180) && CrewSightRules.markOn(322, 181, 320, 180) && !CrewSightRules.markOn(324, 180, 320, 180) && !CrewSightRules.markOn(320, 183, 320, 180)
            && !CrewSightRules.markOn(Double.NaN, 180, 320, 180), "third marks: the barrel ring is on the cross within 2.5 px");
    double[] me0 = CrewSightRules.markEdge(400, 100, 30, 640, 360, 11);
    double[] me1 = CrewSightRules.markEdge(900, 180, 30, 640, 360, 11);
    double[] me2 = CrewSightRules.markEdge(320, 180, -5, 640, 360, 11);
    double[] me3 = CrewSightRules.markEdge(100, 180, -5, 640, 360, 11);
    ok(me0 != null && near(me0[0], 400) && near(me0[1], 100) && near(me0[2], 0)
            && me1 != null && near(me1[0], 629) && near(me1[1], 180) && near(me1[2], 1)
            && me2 != null && near(me2[0], 320) && near(me2[1], 349) && near(me2[2], 1)
            && me3 != null && near(me3[0], 11) && near(me3[1], 180) && near(me3[2], 1)
            && CrewSightRules.markEdge(Double.NaN, 0, 1, 640, 360, 11) == null,
            "third marks: on screen as is; off screen / behind pinned to the edge towards it (behind straight = under the cross)");
    TurretEyeRules.Solid roof = (x, y, z) -> box.at(x, y, z) || (x >= 2 && x < 3.5 && y >= 0.6 && y < 1.2 && Math.abs(z) < 1);   // a roof over the barrel
    double[] er = TurretEyeRules.eye(e0, ex, ey, 5, roof);
    ok(TurretEyeRules.clear(er, roof) && er[0] >= 3.5 + TurretEyeRules.CLEAR - 1e-9, "turret eye: walks on until clear of a roof over the barrel");
    double[] em = TurretEyeRules.eye(e0, ex, ey, 5, (x, y, z) -> true);
    ok(near(em[0], 5 + TurretEyeRules.AHEAD) && near(em[1], TurretEyeRules.LIFT), "turret eye: never out of the turret - at the muzzle");
    double ea = Math.toRadians(10), ec = Math.cos(ea), esn = Math.sin(ea);
    double[] bp = {ec, esn, 0}, eup = {-esn, ec, 0};
    double[] ep = TurretEyeRules.eye(e0, bp, eup, 5, box);
    double along = ep[0] * bp[0] + ep[1] * bp[1], lift = ep[0] * eup[0] + ep[1] * eup[1];
    ok(near(lift, TurretEyeRules.LIFT) && along > 2.0 && TurretEyeRules.clear(ep, box), "turret eye: follows the elevation (lift along the gun's up)");
    // CREW-P3S user 11-18 "两种都要" (card 3.6): the zero range from the crew view (X + wheel) and from the item screen
    oc.put(3, oa, 200);
    ok(oc.stale(3) && oc.fresh(3, 201) == null && oc.last(3) == oa && !oc.stale(3), "P3S zero: the cache read again the same tick, the last read (ballistics) kept");
    ok(CrewGunRules.zeroValue(9999) == 500 && CrewGunRules.zeroValue(-7) == 0 && CrewGunRules.zeroValue(300) == 300 && CrewGunRules.zeroValue(Integer.MIN_VALUE) == 0, "P3S zero: clamped 0..500");
    ok(CrewGunRules.zeroGun(true, true, CrewGunRules.GUN, true) == CrewGunRules.Z_OK, "P3S zero: the gunner at the sight of a GUN session may set it");
    ok(CrewGunRules.zeroGun(false, true, CrewGunRules.GUN, true) == CrewGunRules.Z_NO_SEAT && CrewGunRules.zeroGun(true, false, CrewGunRules.GUN, true) == CrewGunRules.Z_NO_SESSION, "P3S zero: not seated / no session -> refused");
    ok(CrewGunRules.zeroGun(true, true, CrewGunRules.GUN, false) == CrewGunRules.Z_NOT_GUNNER && CrewGunRules.zeroGun(true, true, CrewGunRules.HAND_OWNED, true) == CrewGunRules.Z_NOT_GUNNER
            && CrewGunRules.zeroGun(true, true, CrewGunRules.IDLE, true) == CrewGunRules.Z_NOT_GUNNER, "P3S zero: another seat / gun not laid by the crew -> refused");
    int acc = 0;
    for (int i = 0; i < 50; i++) if (CrewGunRules.zeroRate(i) == CrewGunRules.Z_OK) acc++;
    ok(acc == CrewGunRules.ZERO_PER_TICK && CrewGunRules.ZERO_PER_TICK == 4 && CrewGunRules.zeroRate(4) == CrewGunRules.Z_RATE, "P3S zero: 50 packets in a tick -> 4 accepted");
    ok(CrewGunRules.zeroBase(250, 300, 100, 105) == 300 && CrewGunRules.zeroBase(300, 300, 100, 105) == 300 && CrewGunRules.zeroBase(250, 300, 100, 120) == 250
            && CrewGunRules.zeroBase(250, -1, 100, 101) == 250 && CrewGunRules.zeroBase(250, 300, 100, 99) == 250, "P3S zero: two notches before the optics answer step on from the request; stale after 20 t");
    ok(CrewGunRules.wheel(false, true, false, true) == CrewGunRules.W_ZERO && CrewGunRules.wheel(false, true, true, true) == CrewGunRules.W_ZERO, "P3S wheel: X + wheel with a T0 scope = zero (mouse and by hand)");
    ok(CrewGunRules.wheel(true, true, true, true) == CrewGunRules.W_SENS && CrewGunRules.wheel(true, false, true, false) == CrewGunRules.W_SENS, "P3S wheel: Ctrl + wheel by hand stays the traverse speed");
    ok(CrewGunRules.wheel(false, true, false, false) == CrewGunRules.W_ZOOM && CrewGunRules.wheel(false, false, false, true) == CrewGunRules.W_MAG
            && CrewGunRules.wheel(true, false, false, true) == CrewGunRules.W_MAG, "P3S wheel: no scope -> P3 zoom (X ignored); scope -> magnification; Ctrl in mouse aim -> magnification");


    // ---- CREW-L1 (PL-027): carousel autoloader cycle ----
    {
        int alI = CrewAutoloaderRules.IDLE, alSEL = CrewAutoloaderRules.SELECT, alTA = CrewAutoloaderRules.TO_ANGLE, alLI = CrewAutoloaderRules.LIFT,
            alRS = CrewAutoloaderRules.RAM_SHOT, alRC = CrewAutoloaderRules.RAM_CHARGE, alRE = CrewAutoloaderRules.RETURN;
        int alE = CrewAutoloaderRules.BORE_EMPTY, alSH = CrewAutoloaderRules.BORE_SHOT, alRD = CrewAutoloaderRules.BORE_READY, alUN = CrewAutoloaderRules.BORE_UNKNOWN;
        ok(CrewAutoloaderRules.mayStart(true, alE, true, true) && !CrewAutoloaderRules.mayStart(true, alE, false, true)
                && !CrewAutoloaderRules.mayStart(true, alE, true, false) && !CrewAutoloaderRules.mayStart(false, alE, true, true), "L1 start: empty albore + round + charge + crew's turret");
        ok(CrewAutoloaderRules.mayStart(true, alSH, false, true) && CrewAutoloaderRules.firstPhase(alSH) == alSEL && CrewAutoloaderRules.firstPhase(alE) == alSEL,
                "L1 start: projectile already in -> charge-only cycle, which also turns to its cassette first (T-90)");
        ok(!CrewAutoloaderRules.mayStart(true, alRD, true, true) && !CrewAutoloaderRules.mayStart(true, alUN, true, true), "L1 start: never on a loaded albore or an unknown breech");
        ok(CrewAutoloaderRules.nextCell(new boolean[]{false, false, true, false, true}, 3) == 4 && CrewAutoloaderRules.nextCell(new boolean[]{false, true, false}, 2) == 1
                && CrewAutoloaderRules.nextCell(new boolean[3], 0) == -1, "L1 carousel: next wanted cell turning one way (wraps)");
        {   // v3: the carousel turns the shortest way; time from the angle (T-72: ~6 s a load next door, ~15 s half a turn away)
            int sNext = CrewAutoloaderRules.selectTicks(0, 22.5), sHalf = CrewAutoloaderRules.selectTicks(0, 180), sBack = CrewAutoloaderRules.selectTicks(337.5, 0);
            ok(near(CrewAutoloaderGeom.shortest(350, 10), 20) && near(CrewAutoloaderGeom.shortest(10, 350), -20) && near(CrewAutoloaderGeom.shortest(0, 180), 180)
                    && sNext == sBack && sNext < sHalf && CrewAutoloaderRules.selectTicks(45, 45) == CrewAutoloaderRules.SELECT_BASE,
                    "L1 v3 carousel: shortest way, either direction (" + sNext + " / " + sHalf + " ticks)");
            int rest = CrewAutoloaderRules.LIFT_TICKS + 2 * CrewAutoloaderRules.RAM_TICKS + CrewAutoloaderRules.STEP_TICKS + CrewAutoloaderRules.LOWER_TICKS
                    + CrewAutoloaderRules.RETURN_TICKS + 10;                     // + ~0.5 s to the loading angle
            ok(sNext + rest >= 100 && sNext + rest <= 140 && sHalf + rest >= 240 && sHalf + rest <= 320,
                    "L1 v3 load time ~6 s next door (" + (sNext + rest) + " t), ~13-15 s half a turn away (" + (sHalf + rest) + " t)");
            double ca0 = CrewAutoloaderRules.carouselAt(10, -40, 0, 30), ca1 = CrewAutoloaderRules.carouselAt(10, -40, 30, 30), cam = CrewAutoloaderRules.carouselAt(10, -40, 15, 30);
            double va0 = CrewAutoloaderRules.carouselAt(10, -40, 1, 30) - ca0, vam = CrewAutoloaderRules.carouselAt(10, -40, 16, 30) - cam;
            ok(near(ca0, 10) && near(ca1, -30) && near(cam, -10) && Math.abs(va0) < Math.abs(vam) / 3, "L1 v3 carousel accelerates and brakes (eased)");
        }
        ok(CrewAutoloaderRules.loadAngle(-10, 60) == 0.0 && CrewAutoloaderRules.loadAngle(5, 60) == 5.0 && CrewAutoloaderRules.loadAngle(-20, -3) == -3.0,
                "L1 loading angle clamped into the gun's range");
        ok(CrewAutoloaderRules.atAngle(0.2, 0, false) && !CrewAutoloaderRules.atAngle(0.2, 0, true) && !CrewAutoloaderRules.atAngle(3, 0, false), "L1 alat the loading angle only when still");
        // a full cycle, every tick ok, counting ticks and actions
        int alph = alSEL, alt = 0, alsel = CrewAutoloaderRules.selectTicks(0, 22.5), altotal = 0, alshotRams = 0, alchargeRams = 0, aldone = 0, albore = alE;
        // the block entity's loop: phase change -> ticks 0, ramAt -1; else ticks++; then a ram action; taken -> ramAt = ticks.
        // cycool: the breech refuses the cartridge this many ticks after the projectile (demo run 11-18 saw it refused at once)
        for (int cycool : new int[]{0, 45}) {                                     // 45: still refused 20 ticks into RAM_CHARGE
            int cyph = alSEL, cyt = 0, cysel = CrewAutoloaderRules.selectTicks(0, 22.5), cytotal = 0, cyshotRams = 0, cychargeRams = 0, cydone = 0, cybore = alE;
            int cyramAt = -1, cyaborts = 0, cyshotAt = -1;
            while (cyph != alI && cytotal < 1000) {
                boolean cyat = cyph == alTA && cyt >= 10;                            // the gun arrives after 10 ticks
                int[] cyr = CrewAutoloaderRules.step(cyph, cyt, cysel, true, cyat, cybore, cyramAt < 0 ? -1 : cyt - cyramAt);
                if (cyr[1] == CrewAutoloaderRules.A_ABORT) { cyaborts++; break; }
                if (cyr[0] != cyph) { cyph = cyr[0]; cyt = 0; cyramAt = -1; } else cyt++;
                if (cyr[1] == CrewAutoloaderRules.A_RAM_SHOT) { cyshotRams++; int b0 = cybore; cybore = alSH; cyshotAt = cytotal;
                    if (CrewAutoloaderRules.taken(b0, cybore, false)) cyramAt = cyt; }
                else if (cyr[1] == CrewAutoloaderRules.A_RAM_CHARGE) { cychargeRams++; int b0 = cybore;
                    if (cytotal - cyshotAt >= cycool) cybore = alRD;
                    if (CrewAutoloaderRules.taken(b0, cybore, true)) cyramAt = cyt; }
                else if (cyr[1] == CrewAutoloaderRules.A_DONE) cydone++;
                cytotal++;
            }
            ok(cyaborts == 0 && cyshotRams == 1 && cydone == 1 && cybore == alRD && (cycool == 0 ? cychargeRams == 1 : cychargeRams > 1),
                    "L1 cycle (charge cooldown " + cycool + "): one projectile, the charge retried in place until taken, done (" + cychargeRams + " charge rams)");
            ok(cytotal >= 100 && cytotal <= 150 + cycool, "L1 cycle about 6 s next door (" + cytotal + " ticks, cooldown " + cycool + ")");
        }
        // demo run 11-18: CBC accepts the shell and hands back the spent cartridge it pushed out - taken, keep the cartridge
        ok(CrewAutoloaderRules.taken(alE, alSH, false) && !CrewAutoloaderRules.taken(alE, alE, false) && CrewAutoloaderRules.taken(alSH, alRD, true)
                && !CrewAutoloaderRules.taken(alSH, alSH, true) && !CrewAutoloaderRules.taken(alSH, alRD, false), "L1 a ram is taken iff the bore moved on");
        // integration 11-18 (the dupe that got L1 reverted): whenever the bore ends up a state further on - the breech loaded what
        // was rammed - the carousel MUST take that round out of its cell, whatever stack CBC handed back; and never otherwise
        {
            boolean dupeFree = true;
            int[] bores = {alE, alSH, alRD, alUN};
            for (int b0 : bores) for (int b1 : bores) for (boolean ch : new boolean[]{false, true}) {
                boolean loaded = ch ? (b0 == alSH && b1 == alRD) : (b0 == alE && b1 == alSH);
                if (CrewAutoloaderRules.taken(b0, b1, ch) != loaded) dupeFree = false;
            }
            ok(dupeFree, "L1 dupe guard: bore moved to loaded <=> the round leaves its cell (all bore before/after x shot/charge)");
        }
        {   // user 11-18 "起码 3x3x1" / "再做一个 4x4 的"; v4 "必须加在上面": a ring round a hollow centre the turret's column passes through
            int L3 = CrewAutoloaderRules.SMALL, L4 = CrewAutoloaderRules.LARGE;
            boolean fpOk = CrewAutoloaderRules.PARTS == 9 && CrewAutoloaderRules.parts(L4) == 16 && CrewAutoloaderRules.partAt(2, 0) == -1 && CrewAutoloaderRules.partAt(0, -2) == -1
                    && CrewAutoloaderRules.partAt(L4, 3, 0) == -1 && CrewAutoloaderRules.partAt(L4, -2, 0) == -1;
            java.util.Set<String> fpseen = new java.util.HashSet<>(), f4seen = new java.util.HashSet<>();
            int hol3 = 0, hol4 = 0;
            for (int fpp = 0; fpp < 9; fpp++) {
                int[] fpo = CrewAutoloaderRules.partOffset(fpp);
                fpOk &= Math.abs(fpo[0]) <= 1 && Math.abs(fpo[1]) <= 1 && CrewAutoloaderRules.partAt(fpo[0], fpo[1]) == fpp && fpseen.add(fpo[0] + "," + fpo[1]);
                if (CrewAutoloaderRules.hollowPart(L3, fpp)) { hol3++; fpOk &= fpo[0] == 0 && fpo[1] == 0; }
            }
            for (int q4 = 0; q4 < 16; q4++) {
                int[] o4 = CrewAutoloaderRules.partOffset(L4, q4);
                fpOk &= o4[0] >= -1 && o4[0] <= 2 && o4[1] >= -1 && o4[1] <= 2 && CrewAutoloaderRules.partAt(L4, o4[0], o4[1]) == q4 && f4seen.add(o4[0] + "," + o4[1]);
                if (CrewAutoloaderRules.hollowPart(L4, q4)) { hol4++; fpOk &= o4[0] >= 0 && o4[0] <= 1 && o4[1] >= 0 && o4[1] <= 1; }
            }
            int c3 = CrewAutoloaderRules.controller(L3), c4 = CrewAutoloaderRules.controller(L4);
            ok(fpOk && fpseen.size() == 9 && f4seen.size() == 16 && hol3 == 1 && hol4 == 4 && CrewAutoloaderRules.ringCells(L3) == 8 && CrewAutoloaderRules.ringCells(L4) == 12
                    && c3 == CrewAutoloaderRules.partAt(L3, 0, -1) && c4 == CrewAutoloaderRules.partAt(L4, 0, -1) && !CrewAutoloaderRules.hollowPart(L3, c3) && !CrewAutoloaderRules.hollowPart(L4, c4),
                    "L1 v4 footprints: the 3x3 a ring of 8 round its centre cell, the 4x4 a ring of 12 round its inner 2x2 (hollow, never placed); the controller a ring cell (0,-1)");
            boolean[] f3 = new boolean[9];
            java.util.Arrays.fill(f3, true);
            f3[CrewAutoloaderRules.partAt(0, 0)] = false;                      // something in the hollow: the turret's column - fine
            boolean[] f3b = f3.clone();
            f3b[CrewAutoloaderRules.partAt(1, 1)] = false;                     // a ring cell taken: refused
            boolean[] f4 = new boolean[16];
            java.util.Arrays.fill(f4, true);
            for (int[] h : new int[][]{{0, 0}, {1, 0}, {0, 1}, {1, 1}}) f4[CrewAutoloaderRules.partAt(L4, h[0], h[1])] = false;
            boolean[] f4b = f4.clone();
            f4b[CrewAutoloaderRules.partAt(L4, 2, 2)] = false;
            ok(CrewAutoloaderRules.footprintFree(f3) && !CrewAutoloaderRules.footprintFree(f3b) && CrewAutoloaderRules.footprintFree(L4, f4) && !CrewAutoloaderRules.footprintFree(L4, f4b)
                    && !CrewAutoloaderRules.footprintFree(L4, f3) && !CrewAutoloaderRules.footprintFree(new boolean[8]),
                    "L1 v4 placing: every ring cell free, whatever stands in the hollow");
            int[] k3 = CrewAutoloaderRules.centreFor(L3, 9, 19, 10, 20, true), k4a = CrewAutoloaderRules.centreFor(L4, 9, 19, 10, 20, true),
                    k4b = CrewAutoloaderRules.centreFor(L4, 11, 21, 10, 20, true), k0 = CrewAutoloaderRules.centreFor(L4, 7, 8, 10, 20, false);
            ok(k3[0] == 10 && k3[1] == 20 && k4a[0] == 9 && k4a[1] == 19 && k4b[0] == 10 && k4b[1] == 20 && k0[0] == 7 && k0[1] == 8
                    && CrewAutoloaderRules.hollow(L4, 10 - k4a[0], 20 - k4a[1]) && CrewAutoloaderRules.hollow(L4, 10 - k4b[0], 20 - k4b[1])
                    && CrewAutoloaderRules.partAt(L4, 9 - k4a[0], 19 - k4a[1]) >= 0 && CrewAutoloaderRules.partAt(L4, 11 - k4b[0], 21 - k4b[1]) >= 0,
                    "L1 v4 placing: centred on the turret column near the spot (the column in the hollow, the spot inside the footprint); no column: on the spot");
            double[] ax3 = CrewAutoloaderRules.axisOn(L3, 0, 0, true), ax3d = CrewAutoloaderRules.axisFromController(L3);
            double[] ax4 = CrewAutoloaderRules.axisOn(L4, 1, 0, true), ax4d = CrewAutoloaderRules.axisOn(L4, 3, 3, true), ax4u = CrewAutoloaderRules.axisOn(L4, 1, 0, false);
            ok(near(ax3[0], 0.5) && near(ax3[1], 1.5) && near(ax3d[0], 0.5) && near(ax3d[1], 1.5) && near(ax4[0], 1.5) && near(ax4[1], 1.5)
                    && near(ax4d[0], 1.0) && near(ax4d[1], 2.0) && near(ax4u[0], 1.0) && near(ax4u[1], 2.0),
                    "L1 v4 axis: round the turret column's centre when it stands in the hollow, else the hollow's middle (from the controller's corner)");
            double in3 = CrewAutoloaderRules.ringEdge(L3) - CrewAutoloaderGeom.LEN, in4 = CrewAutoloaderRules.ringEdge(L4) - CrewAutoloaderGeom.LEN;
            ok(in3 > Math.sqrt(0.5) && in4 > Math.sqrt(0.5) && near(CrewAutoloaderGeom.edge(L3), CrewAutoloaderRules.ringEdge(L3)) && near(CrewAutoloaderRules.ringEdge(L4), 2.25)
                    && CrewAutoloaderRules.ringEdge(L3) <= 1.8 && near(CrewAutoloaderGeom.pickRadius(L4), 2.25 - CrewAutoloaderGeom.LEN / 2),
                    "L1 v4 ring sizes: 3x3 drawn to ~3.5 (cassettes' inner ends " + in3 + " clear the column cell's corners 0.707), 4x4 to 4.5");
            ok(CrewAutoloaderRules.gunClear(5, 7) && !CrewAutoloaderRules.gunClear(5, 6) && CrewAutoloaderRules.TOP > 1.5 && CrewAutoloaderRules.TOP < 2,
                    "L1 v4 clearance: the cassettes stand " + CrewAutoloaderRules.TOP + " high - the gun two layers above the carousel");
            double[] upa = {5.5, 4.5, 1.5};
            double[] q30 = CrewAutoloaderGeom.add(upa, CrewAutoloaderGeom.bore(-1, 0, 30), 2.0), u30 = CrewAutoloaderGeom.add(upa, CrewAutoloaderGeom.up(-1, 0, 30), 1.0);
            double[] g30 = CrewAutoloaderGeom.unpitch(q30, upa, -1, 0, 30), h30 = CrewAutoloaderGeom.unpitch(u30, upa, -1, 0, 30);
            ok(near(g30[0], 3.5) && near(g30[1], 4.5) && near(g30[2], 1.5) && near(h30[0], 5.5) && near(h30[1], 5.5) && near(h30[2], 1.5),
                    "L1 v4 gun sweep: a point on the bore 2 out at +30 deg is the gun's cell 2 out at 0 deg; 'up' stays up");
            // user 11-18: real-size rounds, 16 slot units, a big round (CBC's own: 10 x 16 x 10 px) takes 2 -> 8 big or 16 standard
            int UN = CrewAutoloaderRules.SLOTS;
            ok(UN == 16 && CrewAutoloaderRules.big(10) && CrewAutoloaderRules.big(12) && !CrewAutoloaderRules.big(9)
                    && near(CrewAutoloaderRules.crossPx(0.625, 1.0, 0.625), 10) && near(CrewAutoloaderRules.crossPx(1.0, 0.5, 0.75), 12),
                    "L1 units: 16; big from a 10 px cross-section (CBC ProjectileBlock is 10 px, the middle of its shape's sizes)");
            int[] uz = new int[UN];
            boolean[] uc = new boolean[UN];
            int nBig = 0;
            for (int k = 0; k < 10; k++) {
                int at = CrewAutoloaderRules.placeShot(uz, uc, true);
                if (at < 0) break;
                ok(at % 2 == 0, "L1 units: a big round starts on an even unit (" + at + ")");
                uz[at] = 2;
                nBig++;
            }
            ok(nBig == 8 && CrewAutoloaderRules.usedUnits(uz, uc) == 16 && CrewAutoloaderRules.placeShot(uz, uc, false) == -1,
                    "L1 units: 8 big fill the ring, then nothing fits");
            int[] sz = new int[UN];
            boolean[] sc = new boolean[UN];
            int nStd = 0;
            for (int k = 0; k < 20; k++) {
                int at = CrewAutoloaderRules.placeShot(sz, sc, false);
                if (at < 0) break;
                sz[at] = 1;
                nStd++;
            }
            ok(nStd == 16 && CrewAutoloaderRules.placeShot(sz, sc, true) == -1, "L1 units: 16 standard fill the ring, then nothing fits");
            {   // user 12-02: 16 charges in first, then CBC shells: every even unit takes one, each over its own charge
                int[] cz = new int[16]; boolean[] cc = new boolean[16]; java.util.Arrays.fill(cc, true); int put = 0;
                for (int k = 0; k < 16; k++) { int at = CrewAutoloaderRules.placeShot(cz, cc, true); if (at < 0) break; ok(at % 2 == 0 && cc[at], "big round over its own lone charge"); cz[at] = 2; put++; }
                ok(put == 8 && CrewAutoloaderRules.placeShot(cz, cc, true) == -1 && CrewAutoloaderRules.placeShot(cz, cc, false) == -1, "charges first: 8 big rounds still go in, then the ring is full");
            }
            int[] umz = new int[UN];
            boolean[] umc = new boolean[UN];
            for (int k = 0; k < 4; k++) umz[CrewAutoloaderRules.placeShot(umz, umc, true)] = 2;
            for (int k = 0; k < 8; k++) umz[CrewAutoloaderRules.placeShot(umz, umc, false)] = 1;
            ok(CrewAutoloaderRules.usedUnits(umz, umc) == 16 && CrewAutoloaderRules.placeShot(umz, umc, false) == -1 && CrewAutoloaderRules.placeShot(umz, umc, true) == -1,
                    "L1 units: a mix (4 big + 8 standard) uses exactly 16 units");
            int[] uhz = new int[UN];
            boolean[] uhc = new boolean[UN];
            uhz[0] = 1;                                                         // a standard round at 0 -> a big one cannot start at 1 (odd)
            int ub1 = CrewAutoloaderRules.placeShot(uhz, uhc, true);
            uhz[ub1] = 2;
            boolean[] uho = CrewAutoloaderRules.occupied(uhz, uhc);
            ok(ub1 == 2 && uho[2] && uho[3] && !uho[1] && CrewAutoloaderRules.placeShot(uhz, uhc, false) == 1, "L1 units: a big round takes its unit and the next; a standard one fills the gap");
            int[] upz = new int[UN];
            boolean[] upc = new boolean[UN];
            upz[4] = 2;
            ok(CrewAutoloaderRules.placeCharge(upz, upc) == 4, "L1 pairs: a charge goes to the round that has none");
            upc[4] = true;
            int ulone = CrewAutoloaderRules.placeCharge(upz, upc);
            upc[ulone] = true;                                                   // a charge alone keeps its unit ...
            ok(ulone == 0 && CrewAutoloaderRules.placeShot(upz, upc, true) == 0, "L1 pairs: a ulone charge's unit is taken by the next projectile");
            upc[1] = true;                                                      // ... a big one needs the next unit free too
            ok(CrewAutoloaderRules.placeShot(upz, upc, true) == 0 && CrewAutoloaderRules.placeShot(upz, upc, false) == 0, "L1 pairs (user 12-02): a big round takes a lone charge's unit even when the next unit holds a charge too");
            ok(near(CrewAutoloaderGeom.cassetteDeg(2, 2), 2.5 * 22.5) && near(CrewAutoloaderGeom.cassetteDeg(3, 1), 3 * 22.5),
                    "L1 v3 a cassette's angle: the middle of its units (a big one centred on its two)");
        }
        ok(CrewAutoloaderRules.keepBack(true, true, false) && CrewAutoloaderRules.keepBack(true, true, true) && !CrewAutoloaderRules.keepBack(false, true, true)
                && CrewAutoloaderRules.keepBack(false, true, false) && !CrewAutoloaderRules.keepBack(true, false, false),
                "L1 a stack handed back: kept unless it is our refused round (the cell still holds it)");
        int alST = CrewAutoloaderRules.STEP_TIER, alLO = CrewAutoloaderRules.LOWER_CASSETTE;
        ok(CrewAutoloaderRules.holdsPitch(alTA) && CrewAutoloaderRules.holdsPitch(alRC) && CrewAutoloaderRules.holdsPitch(alST) && !CrewAutoloaderRules.holdsPitch(alSEL)
                && !CrewAutoloaderRules.holdsPitch(alRE) && !CrewAutoloaderRules.holdsPitch(alLO) && !CrewAutoloaderRules.holdsPitch(alI),
                "L1 the gunner's pitch suppressed TO_ANGLE..RAM_CHARGE only (the cassette goes down with the gun already free)");
        int[] alab = CrewAutoloaderRules.step(alLI, 5, 1, false, true, alE, -1);
        int[] alab0 = CrewAutoloaderRules.step(alTA, 5, 1, false, false, alE, -1);
        int[] alabL = CrewAutoloaderRules.step(alLO, 5, 1, false, false, alE, -1);
        ok(alab[0] == alLO && alab[1] == CrewAutoloaderRules.A_ABORT && alab0[0] == alI && alab0[1] == CrewAutoloaderRules.A_ABORT
                && alabL[0] == alLO && alabL[1] == CrewAutoloaderRules.A_NONE,
                "L1 abort (turret no longer the crew's / stowing): the cassette up -> lowered first; not up -> idle; lowering goes on");
        int[] alrf = CrewAutoloaderRules.step(alRS, 0, 1, true, true, alE, -1);
        int[] alrf2 = CrewAutoloaderRules.step(alRS, CrewAutoloaderRules.RAM_RETRY - 1, 1, true, true, alE, -1);
        int[] alrf3 = CrewAutoloaderRules.step(alRS, CrewAutoloaderRules.RAM_WAIT - 1, 1, true, true, alE, -1);
        ok(alrf[0] == alRS && alrf[1] == CrewAutoloaderRules.A_NONE && alrf2[0] == alRS && alrf2[1] == CrewAutoloaderRules.A_RAM_SHOT
                && alrf3[0] == alLO && alrf3[1] == CrewAutoloaderRules.A_ABORT, "L1 projectile refused: wait, retry every RAM_RETRY, give up after RAM_WAIT (cassette lowered)");
        int[] alrc = CrewAutoloaderRules.step(alRC, 0, 1, true, true, alSH, -1);
        int[] alrc3 = CrewAutoloaderRules.step(alRC, CrewAutoloaderRules.RAM_WAIT - 1, 1, true, true, alSH, -1);
        ok(alrc[0] == alRC && alrc[1] == CrewAutoloaderRules.A_NONE && alrc3[0] == alLO && alrc3[1] == CrewAutoloaderRules.A_ABORT,
                "L1 charge refused (breech cooldown): stays in RAM_CHARGE, aborts only after RAM_WAIT (projectile in -> next cycle charge-only)");
        int[] alrx = CrewAutoloaderRules.step(alRC, 3, 1, true, true, alRD, -1);
        ok(alrx[0] == alLO && alrx[1] == CrewAutoloaderRules.A_ABORT, "L1 waiting on the charge but the bore was loaded by someone else: abort, cassette lowered");
        int[] alta = CrewAutoloaderRules.step(alTA, CrewAutoloaderRules.ANGLE_MAX - 1, 1, true, false, alE, -1);
        ok(alta[0] == alI && alta[1] == CrewAutoloaderRules.A_ABORT, "L1 gives up when the gun never reaches the loading angle");
        int[] alco = CrewAutoloaderRules.step(alTA, 3, 1, true, true, alSH, -1);
        int[] alco2 = CrewAutoloaderRules.step(alLI, CrewAutoloaderRules.LIFT_TICKS - 1, 1, true, true, alSH, -1);
        int[] alco3 = CrewAutoloaderRules.step(alST, CrewAutoloaderRules.STEP_TICKS - 1, 1, true, true, alSH, -1);
        ok(alco[0] == alLI && alco[1] == CrewAutoloaderRules.A_NONE && alco2[0] == alST && alco2[1] == CrewAutoloaderRules.A_NONE
                && alco3[0] == alRC && alco3[1] == CrewAutoloaderRules.A_RAM_CHARGE,
                "L1 charge-only cycle: lift the cassette, step to the charge tier (no projectile ram), ram the charge");
        int[] alhand = CrewAutoloaderRules.step(alSEL, 0, 5, true, false, alRD, -1);
        int[] alhand2 = CrewAutoloaderRules.step(alSEL, 0, 5, true, false, alSH, -1);
        ok(alhand[0] == alI && alhand[1] == CrewAutoloaderRules.A_ABORT && alhand2[0] == alSEL && alhand2[1] == CrewAutoloaderRules.A_NONE,
                "L1 loaded during SELECT: abort; a shell put in by hand: go on (the charge tier will be rammed)");
        {   // user 11-18 "完全参考 t90 的自动装弹机": the phase order, full and charge-only; an abort with the cassette up ends lowered
            String[] seqs = new String[2];
            for (int sq = 0; sq < 2; sq++) {
                int ph = alSEL, tk = 0, bore = sq == 0 ? alE : alSH, ramAt = -1, guard = 0;
                StringBuilder sb = new StringBuilder();
                sb.append(ph);
                while (ph != alI && guard++ < 1000) {
                    int[] sr = CrewAutoloaderRules.step(ph, tk, 6, true, ph == alTA && tk >= 3, bore, ramAt < 0 ? -1 : tk - ramAt);
                    if (sr[0] != ph) { ph = sr[0]; tk = 0; ramAt = -1; sb.append(',').append(ph); } else tk++;
                    if (sr[1] == CrewAutoloaderRules.A_RAM_SHOT) { bore = alSH; ramAt = tk; }
                    else if (sr[1] == CrewAutoloaderRules.A_RAM_CHARGE) { bore = alRD; ramAt = tk; }
                }
                seqs[sq] = sb.toString();
            }
            String full = alSEL + "," + alTA + "," + alLI + "," + alRS + "," + alST + "," + alRC + "," + alLO + "," + alRE + "," + alI;
            String chargeOnly = alSEL + "," + alTA + "," + alLI + "," + alST + "," + alRC + "," + alLO + "," + alRE + "," + alI;
            ok(full.equals(seqs[0]) && chargeOnly.equals(seqs[1]),
                    "L1 T-90 order: SELECT, TO_ANGLE, LIFT_CASSETTE, RAM_PROJECTILE, STEP_TIER, RAM_CHARGE, LOWER_CASSETTE, RETURN (" + seqs[0] + " / " + seqs[1] + ")");
            // v3 geometry (T-72 / T-90 reference): a gun facing -x at (4.5, 3.5, 1.5) on a ring axis at (4.5, 1.5), carousel floor y -0.84
            double[] ga = {5.5, 3.5, 1.5};
            double gfx = -1, gfz = 0, gdeg = 0;
            double[] gpick = CrewAutoloaderGeom.pick(4.5, 1.5, -0.84, gfx, gfz, 3);
            double[] gr0 = CrewAutoloaderGeom.ram(ga, gfx, gfz, gdeg, 0), gr1 = CrewAutoloaderGeom.ram(ga, gfx, gfz, gdeg, 1);
            double[] gface = CrewAutoloaderGeom.breechFace(ga, CrewAutoloaderGeom.bore(gfx, gfz, gdeg));
            double frontX = gr0[0] + CrewAutoloaderGeom.LEN / 2 * gfx;                 // the lifted cassette's nose end (x)
            ok(near(gface[0], 6.0) && near(frontX, 6.0 + CrewAutoloaderGeom.GAP) && near(gr0[1] + CrewAutoloaderGeom.FLOOR + CrewAutoloaderGeom.ROUND_R, 3.5)
                    && near(gr1[1], gr0[1] - CrewAutoloaderGeom.TIER) && near(gpick[0], 4.5 + CrewAutoloaderGeom.pickRadius(3)) && near(gpick[1], -0.84)
                    && CrewAutoloaderGeom.TRAY_SHOT == 1 && CrewAutoloaderGeom.TRAY_CHARGE == 0,
                    "L1 v3 hoist: picks behind the axis (-F) on the carousel; the lifted cassette's nose GAP behind the breech gface; tray 0 (the charge, user 11-19) on the line one TIER above tray 1 (the shot)");
            double[] gcL = CrewAutoloaderGeom.carriage(alLI, CrewAutoloaderRules.LIFT_TICKS, gpick, new double[]{4.5, 1.5}, ga, gfx, gfz, gdeg, false);
            double[] gcLo = CrewAutoloaderGeom.carriage(alLI, CrewAutoloaderRules.LIFT_TICKS, gpick, new double[]{4.5, 1.5}, ga, gfx, gfz, gdeg, true);
            double[] gcS = CrewAutoloaderGeom.carriage(alST, CrewAutoloaderRules.STEP_TICKS, gpick, new double[]{4.5, 1.5}, ga, gfx, gfz, gdeg, false);
            double[] gcD = CrewAutoloaderGeom.carriage(alLO, CrewAutoloaderRules.LOWER_TICKS, gpick, new double[]{4.5, 1.5}, ga, gfx, gfz, gdeg, false);
            double[] gc0 = CrewAutoloaderGeom.carriage(alLI, 0, gpick, new double[]{4.5, 1.5}, ga, gfx, gfz, gdeg, false);
            double[] gcH = CrewAutoloaderGeom.carriage(alLI, CrewAutoloaderRules.LIFT_TICKS / 2.0, gpick, new double[]{4.5, 1.5}, ga, gfx, gfz, gdeg, false);
            double[] gcE = CrewAutoloaderGeom.carriage(alLI, 1, gpick, new double[]{4.5, 1.5}, ga, gfx, gfz, gdeg, false);
            boolean mono = true, outside = true;
            double prevY = -1e9;
            for (int k = 0; k <= 26; k++) {
                double[] q = CrewAutoloaderGeom.carriage(alLI, k, gpick, new double[]{4.5, 1.5}, ga, gfx, gfz, gdeg, false);
                mono &= q[1] >= prevY - 1e-9;
                prevY = q[1];
                outside &= q[0] >= gpick[0] - 1e-9 && q[0] <= gr0[0] + 1e-9;
            }
            ok(near(gcL[1], gr1[1]) && near(gcL[0], gr1[0]) && near(gcLo[1], gr0[1]) && near(gcS[1], gr0[1]) && near(gcD[1], gpick[1]) && near(gc0[1], gpick[1])
                    && near(gcE[1], gpick[1]) && gcE[0] > gpick[0] && mono && outside,
                    "L1 v3 carriage: slides out along its spoke first, then straight up behind the breech to the shot's upper tray on the line; charge-only to the lower tray; STEP UP a tray (user 11-19); lowered back");
            double gst = CrewAutoloaderGeom.stroke(), gbs = CrewAutoloaderGeom.baseStart();
            double gout = CrewAutoloaderRules.RAM_TICKS * 0.45;
            ok(near(CrewAutoloaderGeom.chainReach(0, gst, gbs), 0) && near(CrewAutoloaderGeom.chainReach(gout, gst, gbs), gst)
                    && near(CrewAutoloaderGeom.chainReach(CrewAutoloaderRules.RAM_TICKS, gst, gbs), 0) && near(CrewAutoloaderGeom.chainReach(-1, gst, gbs), gbs)
                    && near(CrewAutoloaderGeom.roundTravel(gst), CrewAutoloaderGeom.ROUND_LEN + CrewAutoloaderGeom.GAP) && CrewAutoloaderGeom.roundTravel(gbs) == 0
                    && CrewAutoloaderGeom.roundVisible(CrewAutoloaderGeom.roundTravel(gst) - 0.1) && !CrewAutoloaderGeom.roundVisible(CrewAutoloaderGeom.roundTravel(gst)),
                    "L1 v3 chain: gout to the breech gface (the round's base goes in flush, then it is not drawn), back; pressing on the base while refused");
            boolean gin = true, gmono = true;
            double gprev = -1;
            for (double gage = 0; gage <= CrewAutoloaderRules.RAM_TICKS + 4; gage += 0.25) {
                double gtr = CrewAutoloaderGeom.roundTravelAt(gage);
                gmono &= gtr >= gprev - 1e-9;
                gprev = gtr;
                if (gage >= gout) gin &= !CrewAutoloaderGeom.roundVisible(gtr);
            }
            ok(gmono && gin && CrewAutoloaderGeom.roundTravelAt(-1) == 0 && CrewAutoloaderGeom.roundVisible(CrewAutoloaderGeom.roundTravelAt(gout * 0.5)),
                    "L1 v3 round: goes in with the chain tip and stays in the bore while the chain goes back (frame sheets 11-18: it came back out)");
            double[] gmo = CrewAutoloaderGeom.mouth(ga, gfx, gfz, gdeg);
            ok(near(gmo[0] - gst * gfx * -1, gface[0]) || near(gmo[0] + gst * gfx, gface[0]), "L1 v3 chain: mouth to breech gface = stroke");
            // the stub (T-90): gout of the breech into the catcher, up the chute to the hatch, thrown back over the turret's rear, lands
            double gland = 2.0;
            double[] s0 = CrewAutoloaderGeom.stub(0, ga, gfx, gfz, 1, gland, true), sC = CrewAutoloaderGeom.stub(CrewAutoloaderGeom.EJ_CATCH, ga, gfx, gfz, 1, gland, true);
            double[] gh = CrewAutoloaderGeom.hatch(ga, gfx, gfz, 1), gcc = CrewAutoloaderGeom.catcher(ga, gfx, gfz, 1);
            double[] sH = CrewAutoloaderGeom.stub(CrewAutoloaderGeom.EJ_CATCH + CrewAutoloaderGeom.EJ_LIFT - 1e-6, ga, gfx, gfz, 1, gland, true);
            double[] sF = CrewAutoloaderGeom.stub(CrewAutoloaderGeom.EJ_CATCH + CrewAutoloaderGeom.EJ_LIFT + 6, ga, gfx, gfz, 1, gland, true);
            double[] sL = CrewAutoloaderGeom.stub(1e6, ga, gfx, gfz, 1, gland, true), glp = CrewAutoloaderGeom.landing(ga, gfx, gfz, 1, gland, true);
            ok(near(s0[0], gface[0]) && near(sC[0], gcc[0]) && near(sC[2], gcc[2]) && sC[4] == 1 && near(sH[1], gh[1] + 0.05) && sF[4] == 2
                    && sF[1] > gh[1] && sF[0] > gh[0] && sL[4] == 3 && near(sL[1], gland) && near(glp[0], sL[0]) && glp[0] > ga[0] + 1,
                    "L1 v3 stub (roof): breech gface -> catcher -> up to the hatch -> thrown back (-F) and up -> lands behind the turret where the real cartridge is put");
            {   // user 11-19: open top - no chute: kicked out of the catcher (launch just over it, under the breech line), then thrown
                double[] lo = CrewAutoloaderGeom.launch(ga, gfx, gfz, 1, false), lr = CrewAutoloaderGeom.launch(ga, gfx, gfz, 1, true);
                double[] oH = CrewAutoloaderGeom.stub(CrewAutoloaderGeom.EJ_CATCH + CrewAutoloaderGeom.EJ_LIFT - 1e-6, ga, gfx, gfz, 1, gland, false);
                double[] oF = CrewAutoloaderGeom.stub(CrewAutoloaderGeom.EJ_CATCH + CrewAutoloaderGeom.EJ_LIFT + 6, ga, gfx, gfz, 1, gland, false);
                double[] oL = CrewAutoloaderGeom.stub(1e6, ga, gfx, gfz, 1, gland, false);
                ok(near(lo[0], gcc[0]) && near(lo[1], gcc[1] + CrewAutoloaderGeom.CATCH_H + CrewAutoloaderGeom.KICK) && lo[1] < ga[1] + 0.5 && lr[1] > lo[1]
                        && near(oH[1], lo[1]) && oF[4] == 2 && oF[1] > lo[1] && oL[4] == 3 && near(oL[1], gland),
                        "L1 v5 stub (open top, user 11-19): no chute - kicked out of the catcher (launch under the breech's top), thrown, lands");
            }
            double hO = CrewAutoloaderGeom.EJ_CATCH + CrewAutoloaderGeom.EJ_LIFT - CrewAutoloaderGeom.EJ_HATCH_OPEN;
            ok(CrewAutoloaderGeom.hatchDeg(0) == 0 && CrewAutoloaderGeom.hatchDeg(hO + CrewAutoloaderGeom.EJ_HATCH_OPEN) == 105
                    && CrewAutoloaderGeom.hatchDeg(CrewAutoloaderGeom.EJ_CATCH + CrewAutoloaderGeom.EJ_LIFT + 2) == 105 && CrewAutoloaderGeom.hatchDeg(200) == 0,
                    "L1 v3 hatch: opens before the stub reaches it, open while it is thrown, closed after");
            // the clipping self-check's sample points cover every part (and the gun's anchor cell is never inside the lifted cassette)
            var gparts = CrewAutoloaderCheck.parts(new double[]{4.5, 1.5}, -0.84, ga, gfx, gfz, gdeg, 3, 1);
            boolean allSampled = gparts.size() >= 8;
            for (var ge : gparts.values()) allSampled &= ge.size() > 4;
            boolean casClear = true;
            for (double[] q : gparts.get("cassette (lift / ram / lower)")) if (Math.floor(q[0]) == 5 && Math.floor(q[1]) == 3 && Math.floor(q[2]) == 1) casClear = false;
            boolean chainClear = true;
            for (double[] q : gparts.get("chain at full reach")) if (q[0] < 6.0) chainClear = false;
            ok(allSampled && casClear && chainClear, "L1 v3 self-check: " + gparts.size() + " gparts sampled; the cassette and chain never enter the breech's cell");
            // the catcher's stay: from the catcher's rear face to the near rail, never in the breech's cell or the cassette up top
            double[] gpk = CrewAutoloaderGeom.pick(4.5, 1.5, -0.84, gfx, gfz, 3);
            double[][][] gstay = CrewAutoloaderGeom.stay(gpk, new double[]{4.5, 1.5}, ga, gfx, gfz, gdeg, 1);
            double[][] grl = CrewAutoloaderGeom.rails(gpk, new double[]{4.5, 1.5}, ga, gfx, gfz, gdeg);
            double[] gpost = CrewAutoloaderGeom.add(grl[0], CrewAutoloaderGeom.side(gfx, gfz), CrewAutoloaderGeom.RAIL_HALF);
            double[] gcat = CrewAutoloaderGeom.catcher(ga, gfx, gfz, 1);
            boolean stayOk = near(gstay[1][1][0], gpost[0]) && near(gstay[1][1][2], gpost[2]) && near(gstay[0][1][0], gstay[1][0][0])
                    && near(gstay[0][0][1], gcat[1] + CrewAutoloaderGeom.CATCH_H / 2) && gpost[1] <= gstay[1][1][1] && grl[1][1] >= gstay[1][1][1];
            double[] gtop = CrewAutoloaderGeom.carriage(CrewAutoloaderRules.RAM_PROJECTILE, 0, gpk, new double[]{4.5, 1.5}, ga, gfx, gfz, gdeg, false);
            double[] gtd = CrewAutoloaderGeom.bore(gfx, gfz, gtop[3]), gtu = CrewAutoloaderGeom.up(gfx, gfz, gtop[3]), gts = CrewAutoloaderGeom.side(gfx, gfz);
            double[] gtm = CrewAutoloaderGeom.add(new double[]{gtop[0], gtop[1], gtop[2]}, gtu, CrewAutoloaderGeom.FULL_H / 2);
            for (double[] q : gparts.get("catcher stay")) {
                if (Math.floor(q[0]) == 5 && Math.floor(q[1]) == 3 && Math.floor(q[2]) == 1) stayOk = false;
                double[] gq = {q[0] - gtm[0], q[1] - gtm[1], q[2] - gtm[2]};
                double pd = gq[0] * gtd[0] + gq[1] * gtd[1] + gq[2] * gtd[2], pu = gq[0] * gtu[0] + gq[1] * gtu[1] + gq[2] * gtu[2], ps = gq[0] * gts[0] + gq[2] * gts[2];
                if (Math.abs(pd) < CrewAutoloaderGeom.LEN / 2 && Math.abs(pu) < CrewAutoloaderGeom.FULL_H / 2 && Math.abs(ps) < CrewAutoloaderGeom.BIG_W / 2) stayOk = false;
            }
            ok(stayOk, "L1 v3 catcher stay: catcher's rear face -> rails' plane -> near rail (on it), clear of the breech's cell and the cassette up top");
            {   // user 11-19 ("装弹机这些多余的突起杆子"): nothing over the breech's top, nothing in the gunner's line of sight
                var hparts = CrewAutoloaderCheck.parts(new double[]{4.5, 1.5}, -0.84, ga, gfx, gfz, gdeg, 3, 1);
                java.util.List<String> over = CrewAutoloaderCheck.overBreech(hparts, ga), sight = CrewAutoloaderCheck.sightBlockers(hparts, ga, gfx, gfz);
                double railTop = CrewAutoloaderGeom.rails(gpk, new double[]{4.5, 1.5}, ga, gfx, gfz, gdeg)[1][1];
                ok(over.isEmpty() && sight.isEmpty() && railTop <= ga[1] + 0.5 + CrewAutoloaderCheck.OVER_BREECH && !hparts.containsKey("ejection chute"),
                        "L1 v5 low profile: rails end at " + railTop + " (breech top " + (ga[1] + 0.5) + "), over the top " + over + ", sight blocked by " + sight + ", no chute");
                // the old layout (projectile in the lower tray, rammed first) put the full cassette 0.5 over the breech's top
                java.util.Map<String, java.util.List<double[]>> fake = new java.util.LinkedHashMap<>();
                double[] r0 = CrewAutoloaderGeom.ram(ga, gfx, gfz, gdeg, 0);
                fake.put("cassette (lift / ram / lower)", java.util.List.of(new double[]{r0[0], r0[1] + CrewAutoloaderGeom.FULL_H, r0[2]}));
                fake.put("carousel (all round)", java.util.List.of(new double[]{4.5, 9, 1.5}));
                java.util.Map<String, java.util.List<double[]>> ahead = new java.util.LinkedHashMap<>();
                ahead.put("hoist rails", java.util.List.of(new double[]{ga[0] + 3 * gfx, ga[1] + 0.75, ga[2]}));
                ok(CrewAutoloaderCheck.overBreech(fake, ga).equals(java.util.List.of("cassette (lift / ram / lower)")) && CrewAutoloaderCheck.sightBlockers(ahead, ga, gfx, gfz).equals(java.util.List.of("hoist rails"))
                        && CrewAutoloaderCheck.sightBlockers(fake, ga, gfx, gfz).isEmpty(),
                        "L1 v5 checks catch it: a full cassette with its lower tray on the line is over the breech; a rail 3 ahead at the eye blocks the sight (the carousel is never 'over')");
            }
            // abort with the cassette up: down, then RETURN ends it - no ram after the abort
            int ph = alRS, tk = 0, rams = 0, guard = 0;
            int[] ar = CrewAutoloaderRules.step(ph, CrewAutoloaderRules.RAM_WAIT - 1, 1, true, true, alE, -1);
            boolean lowered = ar[0] == alLO && ar[1] == CrewAutoloaderRules.A_ABORT, done = false;
            ph = ar[0];
            while (ph != alI && guard++ < 200) {
                ar = CrewAutoloaderRules.step(ph, tk, 1, true, false, alE, -1);
                if (ar[1] == CrewAutoloaderRules.A_RAM_SHOT || ar[1] == CrewAutoloaderRules.A_RAM_CHARGE) rams++;
                if (ar[1] == CrewAutoloaderRules.A_DONE) done = true;
                if (ar[0] != ph) { ph = ar[0]; tk = 0; } else tk++;
            }
            ok(lowered && done && rams == 0 && ph == alI, "L1 T-90 abort: the cassette goes down with its rounds, no ram after");
        }
        ok(CrewAutoloaderRules.refillNow(40, 3) && !CrewAutoloaderRules.refillNow(41, 3) && !CrewAutoloaderRules.refillNow(40, 0), "L1 slow refill only with a free cell");
        {   // user 11-18 "把炮弹推入炮后炮弹怎么还在弹药架上" (v4 log: refilled he_shell into cell 0 while its cassette was up)
            boolean idleOk = CrewAutoloaderRules.mayRefill(CrewAutoloaderRules.IDLE, false, 40, 3);
            boolean anyInCycle = false;
            for (int ph = CrewAutoloaderRules.SELECT; ph <= CrewAutoloaderRules.RETURN; ph++) anyInCycle |= CrewAutoloaderRules.mayRefill(ph, false, 40, 3);
            ok(idleOk && !anyInCycle && !CrewAutoloaderRules.mayRefill(CrewAutoloaderRules.IDLE, true, 40, 3),
                    "L1 refill: only an idle carousel, never in a cycle nor the tick a cycle starts");
            boolean[] aw = CrewAutoloaderRules.away(0, 2);
            ok(aw[0] && aw[1] && !aw[2] && !CrewAutoloaderRules.away(-1, 2)[0] && CrewAutoloaderRules.away(15, 2)[15],
                    "L1 away: the hoisted cassette's units (a big one keeps both)");
            // the v4 case: big AP rammed out of unit 0, its charge still in the cassette (a lone charge) - refill must not pick 0
            int[] vz = new int[CrewAutoloaderRules.SLOTS];
            boolean[] vc = new boolean[CrewAutoloaderRules.SLOTS];
            vc[0] = true;
            for (int u = 2; u < 8; u += 2) { vz[u] = 2; vc[u] = true; }
            ok(CrewAutoloaderRules.placeShot(vz, vc, true) == 0, "L1 away: without the mask a lone charge's unit takes the next round (the v4 bug)");
            int sAway = CrewAutoloaderRules.placeShot(vz, vc, true, aw), sStd = CrewAutoloaderRules.placeShot(vz, vc, false, aw);
            ok(sAway == 8 && sStd == 8, "L1 away: a new projectile goes elsewhere while the cassette is up (got " + sAway + "/" + sStd + ")");
            int[] cz = new int[CrewAutoloaderRules.SLOTS];
            cz[0] = 2;
            ok(CrewAutoloaderRules.placeCharge(cz, new boolean[CrewAutoloaderRules.SLOTS], aw) == 2
                    && CrewAutoloaderRules.placeCharge(cz, new boolean[CrewAutoloaderRules.SLOTS]) == 0,
                    "L1 away: a charge does not go into the hoisted cassette");
        }
    }

    // ---- LOADER-OPEN-1 (PL-029 card 4, offline 1-5): the open, fixed-angle autoloader ----
    {
        final int N = CrewAutoloaderRules.OWNER_NONE, CR = CrewAutoloaderRules.OWNER_CREW, AI = CrewAutoloaderRules.OWNER_AI,
                TV = CrewAutoloaderRules.OWNER_TAOV, PL = CrewAutoloaderRules.OWNER_PLAYER;
        // 1 ALIGN: the shortest way; <= 2 deg no realign; > 2 deg with the cassette up -> lower first
        ok(near(CrewAutoloaderRules.headDelta(170, -170), 20) && near(CrewAutoloaderRules.headDelta(-170, 170), -20)
                && near(CrewAutoloaderRules.headDelta(0, 90), 90) && near(Math.abs(CrewAutoloaderRules.headDelta(0, 180)), 180), "OPEN align: the head turns the shortest way");
        ok(near(CrewAutoloaderRules.headTarget(0), 180) && near(CrewAutoloaderRules.headTarget(90), -90) && near(CrewAutoloaderRules.headTarget(-170), 10),
                "OPEN align: the head's target is straight behind the gun");
        ok(CrewAutoloaderRules.alignTicks(170, -170) == 20 && CrewAutoloaderRules.alignTicks(0, 90) == 90 && CrewAutoloaderRules.alignTicks(5, 5) == 1,
                "OPEN align: one tick per degree turned (at least one)");
        ok(CrewAutoloaderRules.realign(10, 12, true) == CrewAutoloaderRules.R_NONE && CrewAutoloaderRules.realign(10, 8.1, false) == CrewAutoloaderRules.R_NONE
                && CrewAutoloaderRules.realign(179, -179.5, true) == CrewAutoloaderRules.R_NONE, "OPEN align: a change of <= 2 deg is not realigned (across +-180 too)");
        ok(CrewAutoloaderRules.realign(10, 12.5, true) == CrewAutoloaderRules.R_LOWER && CrewAutoloaderRules.realign(10, 12.5, false) == CrewAutoloaderRules.R_ALIGN
                && CrewAutoloaderRules.realign(0, 90, true) == CrewAutoloaderRules.R_LOWER, "OPEN align: > 2 deg with the cassette up -> lower it first, else align again");
        int[] a1 = CrewAutoloaderRules.step(CrewAutoloaderRules.SELECT, 29, 30, true, false, CrewAutoloaderRules.BORE_EMPTY, -1, CrewAutoloaderRules.BREECH_OPEN, 12, false);
        int[] a0 = CrewAutoloaderRules.step(CrewAutoloaderRules.SELECT, 29, 30, true, false, CrewAutoloaderRules.BORE_EMPTY, -1, CrewAutoloaderRules.BREECH_OPEN);
        int[] a2 = CrewAutoloaderRules.step(CrewAutoloaderRules.ALIGN, 10, 30, true, false, CrewAutoloaderRules.BORE_EMPTY, -1, CrewAutoloaderRules.BREECH_OPEN, 12, false);
        int[] a3 = CrewAutoloaderRules.step(CrewAutoloaderRules.ALIGN, 11, 30, true, false, CrewAutoloaderRules.BORE_EMPTY, -1, CrewAutoloaderRules.BREECH_OPEN, 12, false);
        ok(a1[0] == CrewAutoloaderRules.ALIGN && a0[0] == CrewAutoloaderRules.TO_ANGLE && a2[0] == CrewAutoloaderRules.ALIGN && a3[0] == CrewAutoloaderRules.TO_ANGLE
                && CrewAutoloaderRules.ALIGN > CrewAutoloaderRules.RETURN && !CrewAutoloaderRules.holdsPitch(CrewAutoloaderRules.ALIGN),
                "OPEN align: SELECT -> ALIGN (open mode only) -> TO_ANGLE after its ticks; appended phase, elevation untouched while aligning");
        int[] a4 = CrewAutoloaderRules.step(CrewAutoloaderRules.RAM_PROJECTILE, 3, 30, false, true, CrewAutoloaderRules.BORE_EMPTY, -1, CrewAutoloaderRules.BREECH_OPEN, 12, false);
        ok(a4[0] == CrewAutoloaderRules.LOWER_CASSETTE && a4[1] == CrewAutoloaderRules.A_ABORT, "OPEN align: the gun turned away with the cassette up -> the cassette goes down first");
        // 2 owners: five levels
        ok(CrewAutoloaderRules.loadOwner(true, true, true, true, true) == PL && CrewAutoloaderRules.loadOwner(false, true, false, true, true) == TV
                && CrewAutoloaderRules.loadOwner(false, false, true, true, true) == TV && CrewAutoloaderRules.loadOwner(false, false, false, true, true) == AI
                && CrewAutoloaderRules.loadOwner(false, false, false, false, true) == CR && CrewAutoloaderRules.loadOwner(false, false, false, false, false) == N,
                "OPEN owner: the highest of player > TAOV (campaign too) > our AI > crew > none");
        ok(CrewAutoloaderRules.leaseOwner(3) == PL && CrewAutoloaderRules.leaseOwner(1) == AI && CrewAutoloaderRules.leaseOwner(2) == CR && CrewAutoloaderRules.leaseOwner(0) == N,
                "OPEN owner: a trunnion's lease holder as an owner");
        // 2 (r2) the loading window: every owner taken over in it, no write outside it, TAOV paused / resumed in pairs
        int LI = CrewAutoloaderRules.LIFT_CASSETTE, RP = CrewAutoloaderRules.RAM_PROJECTILE, STT = CrewAutoloaderRules.STEP_TIER, RCH = CrewAutoloaderRules.RAM_CHARGE,
            LOW = CrewAutoloaderRules.LOWER_CASSETTE, TA = CrewAutoloaderRules.TO_ANGLE;
        ok(CrewAutoloaderRules.inWindow(TA, false) && CrewAutoloaderRules.inWindow(LI, false) && CrewAutoloaderRules.inWindow(RCH, false) && CrewAutoloaderRules.inWindow(LOW, true)
                && !CrewAutoloaderRules.inWindow(LOW, false) && !CrewAutoloaderRules.inWindow(CrewAutoloaderRules.SELECT, false) && !CrewAutoloaderRules.inWindow(CrewAutoloaderRules.ALIGN, false)
                && !CrewAutoloaderRules.inWindow(CrewAutoloaderRules.RETURN, true) && !CrewAutoloaderRules.inWindow(CrewAutoloaderRules.IDLE, false),
                "OPEN window: TO_ANGLE .. breech closed (an abort: until the cassette is down), nothing else");
        ok(CrewAutoloaderRules.windowEdge(false, true) == 1 && CrewAutoloaderRules.windowEdge(true, false) == -1 && CrewAutoloaderRules.windowEdge(true, true) == 0,
                "OPEN window: opens / closes once");
        ok(CrewAutoloaderRules.handBack(N) && !CrewAutoloaderRules.handBack(CR) && !CrewAutoloaderRules.handBack(AI) && !CrewAutoloaderRules.handBack(TV) && !CrewAutoloaderRules.handBack(PL),
                "OPEN window: the old elevation written back only when nobody controls the gun");
        ok(CrewAutoloaderRules.ladder(2) == 1 && CrewAutoloaderRules.ladder(0) == 2 && CrewAutoloaderRules.ladder(-1) == 2
                && near(CrewAutoloaderRules.windowWrite(1, TV, 20, 0), 20 - CrewAutoloaderRules.LAY_STEP) && near(CrewAutoloaderRules.windowWrite(2, TV, 20, 0), 0)
                && near(CrewAutoloaderRules.windowWrite(2, N, 20, 0), 20 - CrewAutoloaderRules.LAY_STEP), "OPEN window: paused / free - stepped; level 2 against a driver - the angle, written last");
        ok(CrewAutoloaderRules.mayBegin(false, 40, 0, 0) && CrewAutoloaderRules.mayBegin(true, 0.3, 0, 10) && !CrewAutoloaderRules.mayBegin(true, 0.3, 0, 9) && !CrewAutoloaderRules.mayBegin(true, 0.6, 0, 99),
                "OPEN window: taken over at once; only after a lost fight (level 3) laid level and still 10 ticks first");
        ok(CrewAutoloaderRules.fight(0, false, 9, 0) == 0 && CrewAutoloaderRules.fight(2, true, 0.6, 0) == 3 && CrewAutoloaderRules.fight(2, true, 0.4, 0) == 2
                && !CrewAutoloaderRules.fightLost(5) && CrewAutoloaderRules.fightLost(6), "OPEN window: ticks pushed off > 0.5 deg counted after arrival, lost past 5");
        int ost = 0;
        ost = CrewAutoloaderRules.still(ost, 0.1, 0.1); ost = CrewAutoloaderRules.still(ost, 0.1, 0.1); int ost2 = CrewAutoloaderRules.still(ost, 0.3, 0.1);
        ok(ost == 2 && ost2 == 0 && CrewAutoloaderRules.still(5, 1, Double.NaN) == 0, "OPEN window: the still-counter counts unmoved ticks, a move resets it");
        // the window against a TAOV-like driver writing each tick: 0 pausable (level 1), 1 weak unpausable (level 2),
        // 2 strong unpausable (-> level 3); 3 nobody on the gun (the one hand-back write)
        for (int sc = 0; sc < 4; sc++) {
            double v = sc == 1 ? 0.3 : sc == 3 ? 0 : 4, pitch = 25, target = 25, ang = 0, q;
            boolean pausable = sc == 0, paused = false, win = false, arr = false, fought = false, abortedX = false, waitOnlyX = false;
            int owner = sc == 3 ? N : TV, ph = CrewAutoloaderRules.SELECT, tk = 0, ramAtX = -1, bore = CrewAutoloaderRules.BORE_EMPTY, fc = 0, maxFc = 0;
            int writesOut = 0, writesIn = 0, restoreWrites = 0, pauses = 0, resumes = 0, rounds = 2, inBore = 0, idleAt = -1;
            boolean restoringX = false;
            double origX = pitch;
            for (int k = 0; k < 800; k++) {
                if (!paused) pitch += Math.max(-v, Math.min(v, target - pitch));
                if (ph == CrewAutoloaderRules.IDLE) {
                    if (idleAt < 0) idleAt = k;
                    if (k - idleAt >= 120) break;
                    if (restoringX) {                                                     // the hand-back, stepped (review 2)
                        if (!CrewAutoloaderRules.handBack(owner) || Math.abs(pitch - origX) < 1e-3) restoringX = false;
                        else { pitch = CrewAutoloaderRules.layStep(pitch, origX); restoreWrites++; }
                    }
                    continue;
                }
                boolean okk = true;
                if (win) { fc = CrewAutoloaderRules.fight(fc, arr, pitch, ang); maxFc = Math.max(maxFc, fc);
                    if (CrewAutoloaderRules.fightLost(fc)) { okk = false; fought = true; waitOnlyX = true; } }
                int[] rr = CrewAutoloaderRules.step(ph, tk, 5, okk, CrewAutoloaderRules.atAngle(pitch, ang, false), bore, ramAtX < 0 ? -1 : tk - ramAtX,
                        CrewAutoloaderRules.BREECH_OPEN, 5, false);
                if (rr[1] == CrewAutoloaderRules.A_ABORT) abortedX = true;
                if (rr[0] != ph) { tk = 0; ramAtX = -1; } else tk++;              // as the block entity: enter() first, then the ram
                if (rr[1] == CrewAutoloaderRules.A_RAM_SHOT) { rounds--; inBore++; bore = CrewAutoloaderRules.BORE_SHOT; ramAtX = tk; }
                if (rr[1] == CrewAutoloaderRules.A_RAM_CHARGE) { rounds--; inBore++; bore = CrewAutoloaderRules.BORE_READY; ramAtX = tk; }
                ph = rr[0];
                boolean in = !fought && CrewAutoloaderRules.inWindow(ph, abortedX);
                int edg = CrewAutoloaderRules.windowEdge(win, in);
                if (edg > 0) { win = true; arr = false; fc = 0; origX = pitch; if (pausable) paused = true; pauses++; }
                if (edg < 0) { win = false; paused = false; resumes++; }
                q = win ? CrewAutoloaderRules.windowWrite(pausable ? 1 : 2, owner, pitch, ang) : Double.NaN;
                if (edg < 0 && CrewAutoloaderRules.handBack(owner)) restoringX = true;
                if (win && q == ang) arr = true;
                boolean literal = ph == TA || ph == LI || ph == RP || ph == STT || ph == RCH || abortedX && ph == LOW;
                if (!Double.isNaN(q)) { pitch = q; if (literal) writesIn++; else writesOut++; }
            }
            String tag = "OPEN window sc" + sc + ": ";
            ok(pauses == resumes && pauses >= 1, tag + "pause / resume in pairs (" + pauses + "/" + resumes + ")");
            ok(writesOut == 0, tag + "no elevation write outside the window (" + writesOut + ")");
            ok(sc == 3 ? restoreWrites == (int) Math.ceil(25 / CrewAutoloaderRules.LAY_STEP) : restoreWrites == 0,
                    tag + "hand-back only when nobody controls the gun, 1.5 deg a tick (" + restoreWrites + " steps)");
            ok(rounds + inBore == 2, tag + "rounds conserved");
            if (sc == 2) ok(abortedX && waitOnlyX && inBore == 0 && maxFc > CrewAutoloaderRules.FIGHT_TICKS, tag + "a driver it cannot pause and that out-pulls it: aborted, nothing rammed, level 3");
            else ok(!abortedX && inBore == 2 && writesIn > 0 && maxFc <= CrewAutoloaderRules.FIGHT_TICKS, tag + "loaded inside the window (fight " + maxFc + ", aborted " + abortedX + ", inBore " + inBore + ", writesIn " + writesIn + ", ph " + ph + ")");
            if (sc == 0 || sc == 1) ok(Math.abs(pitch - target) < 0.5, tag + "after the window the driver lays the gun back (" + pitch + ")");
            if (sc == 3) ok(Math.abs(pitch - 25) < 1e-9, tag + "nobody on the gun: back at its old elevation");
        }
        // review 2: the TAOV hold is a lease; rams only in the right bore state; one carousel per gun across both paths
        ok(CrewAutoloaderRules.holdLive(100, 95) && !CrewAutoloaderRules.holdLive(100, 94) && CrewAutoloaderRules.HOLD_LEASE == 5,
                "OPEN lease: a TAOV hold not renewed for more than 5 ticks no longer holds (a save / stop inside the window frees TAOV)");
        ok(CrewAutoloaderRules.mayRam(CrewAutoloaderRules.BORE_EMPTY, false) && !CrewAutoloaderRules.mayRam(CrewAutoloaderRules.BORE_SHOT, false)
                && CrewAutoloaderRules.mayRam(CrewAutoloaderRules.BORE_SHOT, true) && !CrewAutoloaderRules.mayRam(CrewAutoloaderRules.BORE_EMPTY, true)
                && !CrewAutoloaderRules.mayRam(CrewAutoloaderRules.BORE_UNKNOWN, true) && !CrewAutoloaderRules.mayRam(CrewAutoloaderRules.BORE_READY, false),
                "OPEN ram: a projectile only into an empty bore, a charge only onto a projectile");
        {   // the charge pushed into an empty chamber reads UNKNOWN: without the precondition it stays in the gun AND its cell
            int boreX = CrewAutoloaderRules.BORE_EMPTY, cellX = 1, gunX = 0;
            if (CrewAutoloaderRules.mayRam(boreX, true)) { gunX++; int after = CrewAutoloaderRules.BORE_UNKNOWN; if (CrewAutoloaderRules.taken(boreX, after, true)) cellX--; }
            ok(cellX + gunX == 1, "OPEN ram: a charge offered to an empty bore is not pushed (no copy in gun + cell)");
        }
        ok(CrewAutoloaderRules.openYields(true) && !CrewAutoloaderRules.openYields(false) && !CrewAutoloaderRules.ringMayStart(true) && CrewAutoloaderRules.ringMayStart(false),
                "OPEN bind: an open carousel gives way to a turret's own; a turret's carousel waits while an open one serves the gun");
        // 3 one kind per carousel; old mixed data still chosen
        ok(CrewAutoloaderRules.accepts(3, true) && CrewAutoloaderRules.accepts(3, false) && !CrewAutoloaderRules.accepts(4, false) && CrewAutoloaderRules.accepts(4, true),
                "OPEN split (user 12-02): the 3x3 takes every round, the 4x4 big ones only");
        double[] degs = new double[16];
        for (int u = 0; u < 16; u++) degs[u] = CrewAutoloaderGeom.cassetteDeg(u, 1);
        boolean[] w = new boolean[16]; w[6] = true; w[14] = true;
        ok(CrewAutoloaderRules.nearestCell(w, degs, degs[13]) == 14 && CrewAutoloaderRules.nearestCell(w, degs, degs[5]) == 6 && CrewAutoloaderRules.nearestCell(new boolean[16], degs, 0) == -1,
                "OPEN split: no crew - the wanted cassette the carousel turns least to (any kind aboard, old mixed cells too)");
        ok(CrewAutoloaderRules.liftTicks(true) == Math.round(CrewAutoloaderRules.LIFT_TICKS * 1.25) && CrewAutoloaderRules.ramTicks(true) == Math.round(CrewAutoloaderRules.RAM_TICKS * 1.25)
                && CrewAutoloaderRules.liftTicks(false) == CrewAutoloaderRules.LIFT_TICKS && CrewAutoloaderRules.ramTicks(false) == CrewAutoloaderRules.RAM_TICKS,
                "OPEN split: the 4x4 lifts and rams 25% slower");
        int[] sl1 = CrewAutoloaderRules.step(CrewAutoloaderRules.LIFT_CASSETTE, CrewAutoloaderRules.LIFT_TICKS - 1, 30, true, true, CrewAutoloaderRules.BORE_EMPTY, -1, CrewAutoloaderRules.BREECH_OPEN, 5, true);
        int[] sl2 = CrewAutoloaderRules.step(CrewAutoloaderRules.LIFT_CASSETTE, CrewAutoloaderRules.LIFT_TICKS - 1, 30, true, true, CrewAutoloaderRules.BORE_EMPTY, -1, CrewAutoloaderRules.BREECH_OPEN, 5, false);
        ok(sl1[0] == CrewAutoloaderRules.LIFT_CASSETTE && sl2[0] == CrewAutoloaderRules.RAM_PROJECTILE, "OPEN split: the step machine uses the slower lift for the 4x4");
        // 4 binding: first come; column 1-4; reach; identity change / save mid-cycle -> clean end, rounds kept
        ok(CrewAutoloaderRules.mayBind(false, false) && !CrewAutoloaderRules.mayBind(true, false) && CrewAutoloaderRules.mayBind(true, true),
                "OPEN bind: one autoloader per gun, first come");
        ok(CrewAutoloaderRules.inColumn(1) && CrewAutoloaderRules.inColumn(4) && !CrewAutoloaderRules.inColumn(0) && !CrewAutoloaderRules.inColumn(5),
                "OPEN bind: the column 1..4 over the control cell (5 not bound)");
        ok(CrewAutoloaderRules.inReach(3, 5) && !CrewAutoloaderRules.inReach(3.01, 1) && !CrewAutoloaderRules.inReach(1, 5.01), "OPEN bind: the breech in reach (3 across, 5 up)");
        int[] id1 = CrewAutoloaderRules.step(CrewAutoloaderRules.RAM_CHARGE, 4, 30, false, true, CrewAutoloaderRules.BORE_SHOT, -1, CrewAutoloaderRules.BREECH_OPEN, 5, false);
        int[] id2 = CrewAutoloaderRules.step(CrewAutoloaderRules.ALIGN, 2, 30, false, true, CrewAutoloaderRules.BORE_EMPTY, -1, CrewAutoloaderRules.BREECH_OPEN, 5, false);
        ok(id1[0] == CrewAutoloaderRules.LOWER_CASSETTE && id1[1] == CrewAutoloaderRules.A_ABORT && id2[0] == CrewAutoloaderRules.IDLE && id2[1] == CrewAutoloaderRules.A_ABORT,
                "OPEN bind: the gun changed (not ok) -> abort; cassette up -> lowered first, nothing rammed");
    }
    System.out.println("RESULT pass=" + pass + " fail=" + fail);
    System.exit(fail == 0 ? 0 : 1);
  }
}
'''

# (name, file, old, new): each must make some check fail
OLD_SHIFT = ("p3-old-shift-tap-gets-off", "CrewGunRules.java", "return heldTicks >= SHIFT_HOLD_TICKS;", "return heldTicks >= 1;")
MUTATIONS = [
    OLD_SHIFT,
    ("p3-shift-tap-boundary", "CrewGunRules.java", "heldTicks < SHIFT_HOLD_TICKS ? SHIFT_TAP", "heldTicks <= SHIFT_HOLD_TICKS ? SHIFT_TAP"),
    ("p3-shift-hold-repeats", "CrewGunRules.java", "return heldTicks == SHIFT_HOLD_TICKS ? SHIFT_HOLD : SHIFT_NONE;", "return heldTicks >= SHIFT_HOLD_TICKS ? SHIFT_HOLD : SHIFT_NONE;"),
    ("p3-crew-over-ai", "CrewGunRules.java", "if (owner == OWNER_AI && !playerGunner) return AI_OWNED;", ""),
    ("p3-r1-limits-other", "CrewGunRules.java", 'case "out of reach", "above elevation limit", "below depression limit" -> R_REACH;', 'case "out of reach" -> R_REACH;'),
    ("p3-r1-owner-cache-long-while-laying", "CrewGunRules.java", "return laying ? OWNER_TICKS_LAYING : OWNER_TICKS;", "return OWNER_TICKS;"),
    ("p3-campaign-taken-over", "CrewGunRules.java", "if (owner == OWNER_CAMPAIGN) return CAMPAIGN_OWNED;", ""),
    ("p3-q9-writes-on-takeover-tick", "CrewGunRules.java", "return takenAt != Long.MIN_VALUE && now > takenAt;", "return takenAt != Long.MIN_VALUE && now >= takenAt;"),
    ("p3-backend-switches-while-present", "CrewGunRules.java", "if (current >= 0 && current < presentInOrder.length && presentInOrder[current]) return current;", ""),
    ("p3-q9-no-takeover", "CrewGunRules.java", "if (owner == OWNER_AI && !playerGunner) return AI_OWNED;", "if (owner == OWNER_AI) return AI_OWNED;"),
    ("p3-q9-taov-taken-over", "CrewGunRules.java", "if (owner == OWNER_TAOV) return TAOV_OWNED;", ""),
    ("p3-q9-player-gunner-beats-hand", "CrewGunRules.java", "if (owner == OWNER_HAND) return HAND_OWNED;", "if (owner == OWNER_HAND && !playerGunner) return HAND_OWNED;"),
    ("p3-crew-over-hand", "CrewGunRules.java", "if (owner == OWNER_HAND) return HAND_OWNED;", ""),
    ("p3-gun-without-gunner", "CrewGunRules.java", "if (!gunnerAlive) return NO_GUNNER;", ""),
    ("p3-commander-before-gunner", "CrewGunRules.java", "return role == CrewSeatAssign.ROLE_GUNNER ? 0 : role == CrewSeatAssign.ROLE_COMMANDER ? 1", "return role == CrewSeatAssign.ROLE_GUNNER ? 1 : role == CrewSeatAssign.ROLE_COMMANDER ? 0"),
    ("p3-miss-aims-at-origin", "CrewGunRules.java", "double d = Double.isFinite(hitDist) && hitDist >= 0 ? hitDist : AIM_FAR;", "double d = Double.isFinite(hitDist) ? hitDist : 0;"),
    ("p3-aim-dir-not-normalised", "CrewGunRules.java", "origin[0] + dir[0] / n * d, origin[1] + dir[1] / n * d, origin[2] + dir[2] / n * d", "origin[0] + dir[0] * d, origin[1] + dir[1] * d, origin[2] + dir[2] * d"),
    ("p3-yaw-sign", "CrewGunRules.java", "return new double[]{-Math.sin(y) * c, -Math.sin(p), Math.cos(y) * c};", "return new double[]{Math.sin(y) * c, -Math.sin(p), Math.cos(y) * c};"),
    ("p3-fire-window-never-expires", "CrewGunRules.java", "if (now - pendingSince > FIRE_WINDOW) return FW_EXPIRED;", ""),
    ("p3-fire-unready", "CrewGunRules.java", "return ready ? FW_FIRE : FW_WAIT;", "return FW_FIRE;"),
    ("p3-fire-without-press", "CrewGunRules.java", "if (pendingSince == Long.MIN_VALUE) return FW_NONE;", ""),
    ("p3-toggle-to-nothing", "CrewGunRules.java", "return he > 0;", "return true;"),
    ("p3-ammo-made-up-he", "CrewAmmoRules.java", "if (he) return heCount > 0 ? HE : NONE;", "if (he) return HE;"),
    ("p3-ammo-he-falls-back-to-ap", "CrewAmmoRules.java", "if (he) return heCount > 0 ? HE : NONE;", "if (he && heCount > 0) return HE;"),
    ("p3-shot-without-cartridge", "CrewAmmoRules.java", "if (carts <= 0) return NONE;                                   // a shot only with its cartridge aboard", ""),
    ("p3-accepted-by-any-reply", "CrewAmmoRules.java", "return cartridge ? before == BORE_SHOT && after == BORE_READY : before == BORE_EMPTY && after == BORE_SHOT;", "return true;"),
    ("p3-holds-mount-always", "CrewGunRules.java", "return state == GUN || state == IDLE;", "return true;"),
    ("p3-stop-on-takeover", "CrewGunRules.java", "return now == NO_GUNNER || now == IDLE;", "return true;"),
    ("p3-reason-no-he-hidden", "CrewGunRules.java", "if (loading && wantHe && he <= 0) return R_NO_HE;", ""),
    ("p3-cartridge-made-up", "CrewAmmoRules.java", "if (cartridge) return carts > 0 ? CARTRIDGE : NONE;", "if (cartridge) return CARTRIDGE;"),
    ("p3-intent-no-pitch-limit", "CrewGunIntent.java", "&& pitchDeg >= -90 && pitchDeg <= 90", ""),
    ("ui1-off-on-foot", "CrewWheelModel.java", ": new int[]{K_FOLLOW, K_HOLD, K_POINT, K_ALL, K_DISMISS};", ": new int[]{K_FOLLOW, K_HOLD, K_POINT, K_OFF, K_ALL, K_DISMISS};"),
    ("ui1-dismiss-on-release", "CrewWheelModel.java", "return k == K_FOLLOW || k == K_HOLD || k == K_POINT || k == K_OFF", "return k == K_DISMISS || k == K_FOLLOW || k == K_HOLD || k == K_POINT || k == K_OFF"),
    ("ui1-all-hold-for-one", "CrewWheelModel.java", "return k == K_ALL_FOLLOW || k == K_ALL_HOLD || k == K_ALL_POINT || k == K_ALL_OFF;\n    }\n\n    /** The command", "return k == K_ALL_FOLLOW || k == K_ALL_POINT || k == K_ALL_OFF;\n    }\n\n    /** The command"),
    ("ui1-unknown-op-ok", "CrewCommandRules.java", "return op >= OP_FOLLOW && op <= OP_DISMISS;", "return op >= 0;"),
    ("ui1-point-unbounded", "CrewCommandRules.java", "return dx * dx + dy * dy + dz * dz <= POINT_MAX * POINT_MAX;", "return true;"),
    ("ui1-no-rate-limit", "CrewCommandRules.java", "if (recent.size() >= RATE_PER_S) return false;", ""),
    ("ui1-rate-window-never-ends", "CrewCommandRules.java", "while (!recent.isEmpty() && now - recent.peekFirst() >= 20) recent.pollFirst();", ""),
    ("ui1-group-on-one-spot", "CrewCommandRules.java", "return new double[]{SPREAD_RING * Math.cos(a), SPREAD_RING * Math.sin(a)};", "return new double[]{0, 0};"),
    ("ui1-hold-jitter", "CrewCommandRules.java", "if (d <= HOLD_STOP || !moving && d <= HOLD_LEAVE) return 0;", "if (d <= HOLD_STOP) return 0;"),
    ("p2-throttle-instant", "CrewDriveRules.java", "double step = dt / (away ? upS : downS);", "double step = 1;"),
    ("p2-same-ramp-both-ways", "CrewDriveRules.java", "double step = dt / (away ? upS : downS);", "double step = dt / upS;"),
    ("p2-steer-mirrored", "CrewDriveRules.java", "tSteer = -Math.signum(xxa);", "tSteer = Math.signum(xxa);"),
    ("p2-no-brake", "CrewDriveRules.java", "jumping ? 1 : 0);", "0);"),
    ("p2-gunner-beats-commander", "CrewDriveRules.java", "role == CrewSeatAssign.ROLE_COMMANDER ? 1 : role == CrewSeatAssign.ROLE_GUNNER ? 2 : 3;", "role == CrewSeatAssign.ROLE_COMMANDER ? 2 : role == CrewSeatAssign.ROLE_GUNNER ? 1 : 3;"),
    ("p2-last-seated-wins", "CrewDriveRules.java", "seatedSince[i] < seatedSince[best]", "seatedSince[i] > seatedSince[best]"),
    ("p2-drive-over-ai-core", "CrewDriveRules.java", "if (aiCore) return AI_CORE;", ""),
    ("p2-drive-without-driver", "CrewDriveRules.java", "return driverPresent ? DRIVE : NO_DRIVER;", "return DRIVE;"),
    ("p2-tracks-steer-sides-swapped", "CrewDriveRules.java", "double l = clamp(v + d, vFwd), r = clamp(v - d, vFwd);", "double l = clamp(v - d, vFwd), r = clamp(v + d, vFwd);"),
    ("p2-tracks-no-limit", "CrewDriveRules.java", "double l = clamp(v + d, vFwd), r = clamp(v - d, vFwd);", "double l = v + d, r = v - d;"),
    ("p2-reverse-at-top-speed", "CrewDriveRules.java", "return throttle >= 0 ? throttle * vFwd : throttle * vRev;", "return throttle * vFwd;"),
    ("p2-no-crawl-cut", "CrewDriveRules.java", "if (Math.abs(v) < PIVOT_BELOW) v = 0;", ""),
    ("p2-no-turn-lead", "CrewDriveRules.java", "v = Math.copySign(Math.min(Math.abs(v), Math.abs(vNow) + lead), v);", ""),
    ("p2-no-coast-brake", "CrewDriveRules.java", "return new double[]{l, r, Math.max(in.brake(), coast(in, vNow))};", "return new double[]{l, r, in.brake()};"),
    ("p2-car-locked-diff", "CrewDriveRules.java", "double half = yaw * Math.max(0, track) / 2;", "double half = 0;"),
    ("no-speed-gate", "CrewBoardState.java", "if (!(in.speed() <= CrewRules.BOARD_MAX_SPEED)) return new CrewBoardOut(CLIMB, A_WAIT_STOP, true);", ""),
    ("reservation-ignores-expiry", "CrewSeatAssign.java", "return s.reservedBy() != null && s.reservedUntil() > now;", "return s.reservedBy() != null;"),
    ("crew-may-take-two-seats", "CrewSeatAssign.java", "if (given.contains(c.id())) continue;", ""),
    ("direct-board-ignores-distance", "CrewBoardState.java", "if (in.toSeat() <= CrewRules.DIRECT_BOARD_RADIUS) return new CrewBoardOut(CLIMB, A_NONE, true);", "return new CrewBoardOut(CLIMB, A_NONE, true);"),
    ("approach-not-widened", "CrewApproach.java", "public static double[] approach(double[] min, double[] max, double[] seat) {\n        if (!CrewRules.inWorld(min) || !CrewRules.inWorld(max) || !CrewRules.inWorld(seat)) return null;\n        double m = CrewRules.APPROACH_MARGIN;",
     "public static double[] approach(double[] min, double[] max, double[] seat) {\n        if (!CrewRules.inWorld(min) || !CrewRules.inWorld(max) || !CrewRules.inWorld(seat)) return null;\n        double m = 0;"),
    ("unloaded-counts-as-miss", "CrewSeatCheck.java", "if (footing == UNLOADED && !gone) return new CrewSeatVerdict(KEEP, -1, misses, -1);", ""),
    ("no-relocate-threshold", "CrewSeatCheck.java", "if (d <= threshold && d < bestD) {", "if (d < bestD) {"),
    ("climb-instant", "CrewBoardState.java", "if (in.now() - in.since() < CrewRules.CLIMB_TICKS) return new CrewBoardOut(CLIMB, A_NONE, false);", ""),
    ("orphan-not-gone", "CrewSeatCheck.java", "if (footing == ORPHAN && goneAt < 0) goneAt = now;", ""),
    ("no-grace", "CrewSeatCheck.java", "if (now - goneAt < CrewRules.SHIP_GONE_GRACE_TICKS) return new CrewSeatVerdict(WAIT, -1, 0, goneAt);", ""),
    ("gone-counts-misses", "CrewSeatCheck.java", "        if (gone) {\n", "        if (gone && misses < 0) {\n"),
    ("gone-unloaded-waits-forever", "CrewSeatCheck.java", "if (footing == UNLOADED && !gone) return new CrewSeatVerdict(KEEP, -1, misses, -1);", "if (footing == UNLOADED) return new CrewSeatVerdict(KEEP, -1, misses, goneAt);"),
    ("one-miss-kills", "CrewRules.java", "SEAT_MISSES_TO_DIE = 2;", "SEAT_MISSES_TO_DIE = 1;"),
    ("taken-twin-allowed", "CrewSeatCheck.java", "if (c == null || c.taken() || !CrewRules.inWorld(c.world())) continue;", "if (c == null || !CrewRules.inWorld(c.world())) continue;"),
    ("transient-state-saved", "CrewBoardState.java", "return saved == IDLE ? IDLE : FOLLOW;", "return saved;"),
    ("owner-gone-not-released", "CrewBoardState.java", "if (!in.alive() || !in.ownerOk() || !in.loaded() || !in.mine())", "if (!in.alive() || !in.loaded() || !in.mine())"),
    ("unloaded-not-released", "CrewBoardState.java", "if (!in.alive() || !in.ownerOk() || !in.loaded() || !in.mine())", "if (!in.alive() || !in.ownerOk() || !in.mine())"),
    ("no-spot-never-direct", "CrewBoardState.java", "if (in.toSeat() <= CrewRules.DIRECT_BOARD_RADIUS) return new CrewBoardOut(CLIMB, A_NONE, true);\n                return new CrewBoardOut(rest, A_GIVE_UP_NO_SPOT, true);", "return new CrewBoardOut(rest, A_GIVE_UP_NO_SPOT, true);"),
    ("no-spot-ignores-distance", "CrewBoardState.java", "if (in.toSeat() <= CrewRules.DIRECT_BOARD_RADIUS) return new CrewBoardOut(CLIMB, A_NONE, true);\n                return new CrewBoardOut(rest, A_GIVE_UP_NO_SPOT, true);", "return new CrewBoardOut(CLIMB, A_NONE, true);"),
    ("climb-any-rise", "CrewRules.java", "return rise > JUMP_RISE && rise <= CLIMB_RISE_MAX && horiz <= CLIMB_REACH;", "return rise > JUMP_RISE && horiz <= CLIMB_REACH;"),
    ("climb-from-afar", "CrewRules.java", "return rise > JUMP_RISE && rise <= CLIMB_RISE_MAX && horiz <= CLIMB_REACH;", "return rise > JUMP_RISE && rise <= CLIMB_RISE_MAX;"),
    ("exit-lift-old-window", "CrewRules.java", "return Math.abs(d) <= EXIT_LIFT_MAX ? d : Double.NaN;", "return Math.abs(d) <= 1.2 ? d : Double.NaN;"),
    ("outside-hull-no-margin", "CrewRules.java", "return x <= min[0] - halfWidth || x >= max[0] + halfWidth", "return x <= min[0] || x >= max[0]"),
    ("join-deletes-unlisted", "CrewRules.java", "return rosterCount < MAX_CREW_PER_PLAYER ? JOIN_READD : JOIN_REMOVE;", "return JOIN_REMOVE;"),
    ("join-ignores-cap", "CrewRules.java", "return rosterCount < MAX_CREW_PER_PLAYER ? JOIN_READD : JOIN_REMOVE;", "return JOIN_READD;"),
    ("join-ignores-dismissed", "CrewRules.java", "if (dismissed) return JOIN_REMOVE;", ""),
    ("probe-counts-miss", "CrewSeatCheck.java", "if (v.action() == MISS || v.action() == DIE) return new CrewSeatVerdict(KEEP, -1, misses, goneAt);", ""),
    ("probe-kills", "CrewSeatCheck.java", "if (v.action() == MISS || v.action() == DIE) return new CrewSeatVerdict(KEEP, -1, misses, goneAt);", "if (v.action() == MISS) return new CrewSeatVerdict(KEEP, -1, misses, goneAt);"),
    ("follow-owner-on-ship", "CrewBoardState.java", "return ownerOk && !ownerOnShip ? FOLLOW : IDLE;", "return ownerOk ? FOLLOW : IDLE;"),
    ("height-ignored-on-arrival", "CrewBoardState.java", "&& Math.abs(in.height()) <= CrewRules.ARRIVE_HEIGHT", ""),
    ("seated-in-wall-hurts", "CrewRules.java", '{"in_wall", "cramming", "fall", "fly_into_wall"}', '{"cramming", "fall", "fly_into_wall"}'),
    ("threshold-ignores-speed", "CrewRules.java", "return RELOCATE_BASE + v * t / 20.0;", "return RELOCATE_BASE;"),
    ("p1b-p1-arrival-with-route", "CrewBoardState.java", "if (arrived && !in.routePlanned()) return new CrewBoardOut(CLIMB, A_NONE, true);", "if (arrived) return new CrewBoardOut(CLIMB, A_NONE, true);"),
    ("p1b-lost-route-walks-off-roof", "CrewBoardState.java", "if (in.onHull() && in.toSeat() <= CrewRules.DIRECT_BOARD_RADIUS) return new CrewBoardOut(CLIMB, A_FALLBACK, true);", ""),
    ("drill-no-wait-for-group", "CrewBoardState.java", "if (in.groupReady()) return new CrewBoardOut(WALK, A_NONE, true);", "if (in.groupReady() || in.atSlot()) return new CrewBoardOut(WALK, A_NONE, true);"),
    ("drill-stuck-blocks-line", "CrewBoardState.java", "if (in.atSlot() || stuck(in)) return new CrewBoardOut(FORM_IN, A_ATTENTION, false);", "if (in.atSlot()) return new CrewBoardOut(FORM_IN, A_ATTENTION, false);"),
    ("drill-out-no-hold", "CrewBoardState.java", "if (in.now() - in.lastProgress() >= CrewRules.FORM_HOLD_TICKS) return new CrewBoardOut(rest, A_FORM_DONE, true);", "return new CrewBoardOut(rest, A_FORM_DONE, true);"),
    ("drill-commander-left-flank", "CrewRules.java", "return ((n - 1) / 2.0 - k) * FORM_SPACING;", "return (k - (n - 1) / 2.0) * FORM_SPACING;"),
    ("climb-no-pull-phase", "CrewMoves.java", "{0.56, 0.28, k - 0.2, P_PULL}", "{0.56, 0.28, k - 0.2, P_REACH}"),
    ("p1c-linear-path", "CrewMoves.java", "if (p1 == p2) return p1;\n", "if (true) return p1 + (p2 - p1) * u;\n"),
    ("p1c-hold-drifts", "CrewMoves.java", "if (p1 == p2) return p1;\n", ""),
    ("p1c-climb-few-poses", "CrewMoves.java", "{0.33, 0.13, 1.25, P_REACH_R}", "{0.33, 0.13, 1.25, P_STEP}"),
    ("p1c-no-rise", "CrewMoves.java", "{0.85, 0.7, k, P_KNEEL}, {1, 1, k, P_RISE}};", "{0.85, 0.7, k, P_KNEEL}, {1, 1, k, P_KNEEL}};"),
    ("p1c-climb-one-stage", "CrewMoves.java", "if (k >= 2) return", "if (k >= 99) return"),
    ("p1c-hatch-opens-a-cell-ahead", "CrewMoves.java", "for (int i = 1; i < f.length; i++) if (f[i][3] == P_HATCH) return 0.4 * f[i][0];", ""),
    ("p1c-no-close-from-inside", "CrewMoves.java", "{0.9, 0, -k, P_CROUCH}, {1, 0, -k, P_HATCH}", "{0.9, 0, -k, P_CROUCH}, {1, 0, -k, P_CROUCH}"),
    ("p1c-commander-mounts-first", "CrewRules.java", "return rank == 2 ? 0 : rank == 1 ? 1 : rank == 0 ? 2 : 3;", "return rank;"),
    ("p1c-mount-all-at-once", "CrewRules.java", "return MOUNT_GAP * Math.max(0, n);", "return 0;"),
    ("p1c-speed-unbounded", "CrewRules.java", "return 0.9 + 0.2 * unit(bits, 1);", "return 0.8 + 0.4 * unit(bits, 1);"),
    ("p1c-delay-unbounded", "CrewRules.java", "return (int) Math.min(8, Math.floor(unit(bits, 2) * 9));", "return (int) Math.floor(unit(bits, 2) * 12);"),
    ("p1c-everybody-alike", "CrewRules.java", "long z = bits + salt * 0x9E3779B97F4A7C15L;", "long z = salt * 0x9E3779B97F4A7C15L;"),
    ("hatch-no-rim-sit", "CrewMoves.java", "{0.45, 0, -0.55, P_RIM_SIT}", "{0.45, 0, -0.55 * k, P_REACH}"),
    ("jump-no-arc", "CrewMoves.java", "{0.45, 0.35, 0.3, P_JUMP}", "{0.45, 0.35, -0.3 * k, P_JUMP}"),
    ("c1-queue-unbounded", "CrewRules.java", "return since >= 0 && now - since < QUEUE_MAX_TICKS;", "return since >= 0;"),
    ("c1-queue-at-zero-lost", "CrewRules.java", "return since >= 0 && now", "return since > 0 && now"),
    ("p1b-queue-counts-as-stuck", "CrewBoardState.java", "return !in.queued() && in.now() - in.lastProgress() >= CrewRules.STUCK_TICKS;", "return in.now() - in.lastProgress() >= CrewRules.STUCK_TICKS;"),
    ("p1b-walk-never-stuck", "CrewBoardState.java", "if (stuck(in)) {\n                if (in.replans() < CrewRules.MAX_REPLANS) return new CrewBoardOut(WALK, A_REPLAN, false);", "if (false) {\n                if (in.replans() < CrewRules.MAX_REPLANS) return new CrewBoardOut(WALK, A_REPLAN, false);"),
    ("p1b-route-no-replan-limit", "CrewBoardState.java", "if (in.replans() < CrewRules.MAX_REPLANS) return new CrewBoardOut(ROUTE, A_REPLAN, false);", "return new CrewBoardOut(ROUTE, A_REPLAN, false);"),
    ("p1b-route-ignores-speed-on-ground", "CrewBoardState.java", "if (in.onHull()) return in.seatFree()", "if (true) return in.seatFree()"),
    ("p1b-walk-route-ignores-speed", "CrewBoardState.java", "if (!(in.speed() <= CrewRules.BOARD_MAX_SPEED)) return new CrewBoardOut(WALK, A_WAIT, false);", ""),
    ("p1b-exit-needs-reservation", "CrewBoardState.java", "if (!in.alive() || !in.loaded()) return new CrewBoardOut(rest, A_RELEASE, true);", "if (!in.alive() || !in.loaded() || !in.mine()) return new CrewBoardOut(rest, A_RELEASE, true);"),
    ("p1b-troop-seat-accepted", "CrewRules.java", "|| \"radaraddon:crew_seat_commander\".equals(blockId);", "|| \"radaraddon:crew_seat_commander\".equals(blockId) || blockId != null && blockId.startsWith(\"radaraddon:\");"),
    ("p1b-no-renew", "CrewRules.java", "return now - lastRenew >= RESERVE_RENEW_TICKS;", "return now - lastRenew >= RESERVATION_TICKS;"),
    ("shipyard-reference-accepted", "CrewSeatCheck.java", "if (candidates != null && CrewRules.inWorld(reference)) {", "if (candidates != null) {"),
    ("p3s-steer-no-pitch-clamp", "CrewGunRules.java", "double p = Math.max(lo, Math.min(hi, pitch + dp));", "double p = pitch + dp;"),
    ("p3s-steer-ws-swapped", "CrewGunRules.java", "double dp = ((keys & K_UP) != 0 ? s : 0) - ((keys & K_DOWN) != 0 ? s : 0);", "double dp = ((keys & K_DOWN) != 0 ? s : 0) - ((keys & K_UP) != 0 ? s : 0);"),
    ("p3s-steer-step-not-sens", "CrewGunRules.java", "double s = Double.isFinite(sens) ? Math.max(SENS_MIN, Math.min(SENS_MAX, sens)) : SENS_DEFAULT;", "double s = SENS_DEFAULT;"),
    ("p3s-steer-ad-swapped", "CrewGunRules.java", "double dy = ((keys & K_RIGHT) != 0 ? s : 0) - ((keys & K_LEFT) != 0 ? s : 0);", "double dy = ((keys & K_LEFT) != 0 ? s : 0) - ((keys & K_RIGHT) != 0 ? s : 0);"),
    ("p3s-no-local-conversion", "CrewGunRules.java", "for (int i = 0; i < 3; i++) w[i] = b[0][i] * l[0] + b[1][i] * l[1] + b[2][i] * l[2];", "for (int i = 0; i < 3; i++) w[i] = l[i];"),
    ("p3s-manual-uses-cross-range", "CrewGunRules.java", "return manual ? manualAim(origin, dir, rangeZero) : aimPoint(origin, dir, hitDist);", "return aimPoint(origin, dir, hitDist);"),
    ("p3s-manual-aim-far", "CrewGunRules.java", "return aimPoint(origin, dir, Math.max(r, MANUAL_MIN_RANGE));", "return aimPoint(origin, dir, AIM_FAR);"),
    ("p3s-manual-zero-at-sight", "CrewGunRules.java", "double r = Double.isFinite(rangeZero) && rangeZero > 0 ? rangeZero : MANUAL_MIN_RANGE;\n        return aimPoint(origin, dir, Math.max(r, MANUAL_MIN_RANGE));", "return aimPoint(origin, dir, rangeZero);"),
    ("p3s-sens-unbounded", "CrewGunRules.java", "return Math.max(SENS_MIN, Math.min(SENS_MAX, next));", "return next;"),
    ("p3s-zoom-below-min", "CrewGunRules.java", "return Math.max(lo, Math.min(hi, c + Integer.signum(dir) * MAG_STEP));", "return Math.min(hi, c + Integer.signum(dir) * MAG_STEP);"),
    ("p3s-optics-default-above-max", "CrewGunOptics.java", "magDefault = Float.isFinite(magDefault) ? Math.min(magMax, Math.max(MAG_MIN, magDefault)) : MAG_MIN;", "magDefault = Float.isFinite(magDefault) ? Math.max(MAG_MIN, magDefault) : MAG_MIN;"),
    ("p3s-optics-nan-mag", "CrewGunOptics.java", "magMax = Float.isFinite(magMax) ? Math.min(MAG_CAP, Math.max(MAG_MIN, magMax)) : MAG_MIN;", "magMax = Math.min(MAG_CAP, Math.max(MAG_MIN, magMax));"),
    ("p3s-optics-zero-unclamped", "CrewGunOptics.java", "rangeZero = Math.max(0, Math.min(RANGE_MAX, rangeZero));", ""),
    ("p3s-book-seat-exit-keeps-manual", "CrewGunSightBook.java", "        sentShip.remove(p);\n        sent.remove(p);\n        manual.remove(p);\n    }\n}", "        sentShip.remove(p);\n        sent.remove(p);\n    }\n}"),
    ("p3s-book-backend-change-noop", "CrewGunSightBook.java", "    public int backendChanged(long shipId) {\n        return dropShip(shipId);", "    public int backendChanged(long shipId) {\n        return 0;"),
    ("p3s-book-ship-gone-noop", "CrewGunSightBook.java", "    public int shipGone(long shipId) {\n        return dropShip(shipId);", "    public int shipGone(long shipId) {\n        return 0;"),
    ("p3s-book-no-resend-on-open", "CrewGunSightBook.java", "    public void opened(UUID p) {\n        sentShip.remove(p);\n        sent.remove(p);", "    public void opened(UUID p) {"),
    ("p3s-cache-never-expires", "CrewGunOpticsCache.java", "return t != null && now - t < TICKS && now >= t ? optics.get(shipId) : null;", "return optics.get(shipId);"),
    ("p3s-zero-cache-stale-noop", "CrewGunOpticsCache.java", "        return at.remove(shipId) != null;", "        return at.containsKey(shipId);"),
    ("p3s-zero-cache-stale-drops-last", "CrewGunOpticsCache.java", "    public boolean stale(long shipId) {\n        return at.remove(shipId) != null;", "    public boolean stale(long shipId) {\n        optics.remove(shipId);\n        return at.remove(shipId) != null;"),
    ("p3s-zero-unclamped", "CrewGunRules.java", "return Math.max(0, Math.min(CrewGunOptics.RANGE_MAX, rangeZero));", "return Math.max(0, rangeZero);"),
    ("p3s-zero-any-seat", "CrewGunRules.java", "if (state != GUN || !atSight) return Z_NOT_GUNNER;", "if (state != GUN) return Z_NOT_GUNNER;"),
    ("p3s-zero-any-state", "CrewGunRules.java", "if (state != GUN || !atSight) return Z_NOT_GUNNER;", "if (!atSight) return Z_NOT_GUNNER;"),
    ("p3s-zero-unseated", "CrewGunRules.java", "if (!seatedOnShip) return Z_NO_SEAT;", ""),
    ("p3s-zero-no-rate", "CrewGunRules.java", "return countedThisTick >= ZERO_PER_TICK ? Z_RATE : Z_OK;", "return Z_OK;"),
    ("p3s-zero-rate-off-by-one", "CrewGunRules.java", "return countedThisTick >= ZERO_PER_TICK ? Z_RATE : Z_OK;", "return countedThisTick > ZERO_PER_TICK ? Z_RATE : Z_OK;"),
    ("p3s-zero-base-ignores-pending", "CrewGunRules.java", "now - pendingAt < ZERO_PENDING_TICKS ? pending : opticsZero;", "now - pendingAt < 0 ? pending : opticsZero;"),
    ("p3s-zero-base-pending-forever", "CrewGunRules.java", "now - pendingAt >= 0 && now - pendingAt < ZERO_PENDING_TICKS ? pending", "now - pendingAt >= 0 ? pending"),
    ("p3s-wheel-x-beats-ctrl", "CrewGunRules.java", "        if (manual && ctrl) return W_SENS;\n        if (x && scope) return W_ZERO;", "        if (x && scope) return W_ZERO;\n        if (manual && ctrl) return W_SENS;"),
    ("p3s-wheel-x-without-scope", "CrewGunRules.java", "if (x && scope) return W_ZERO;", "if (x) return W_ZERO;"),
    ("p3s-wheel-x-ignored", "CrewGunRules.java", "if (x && scope) return W_ZERO;", ""),
    ("p3s-cache-forget-noop", "CrewGunOpticsCache.java", "        at.remove(shipId);\n        return optics.remove(shipId) != null;", "        return optics.containsKey(shipId);"),
    # CREW-P3T part B
    ("p3t-no-renewal", "backend/TurretCrewHold.java", "            ops.hold(held, now);\n            freed = false;", "            freed = false;"),
    ("p3t-crew-owner-not-free", "backend/TurretCrewRules.java", "        if (leaseHolder == TurretLease.AI) return CrewGunRules.OWNER_AI;", "        if (leaseHolder == TurretLease.AI || leaseHolder == TurretLease.CREW) return CrewGunRules.OWNER_AI;"),
    ("p3t-hand-not-hand", "backend/TurretCrewRules.java", "        if (leaseHolder == TurretLease.HAND) return CrewGunRules.OWNER_HAND;", ""),
    ("p3t-handover-keeps-old", "backend/TurretCrewHold.java", "        if (changed) {\n            free(ops);", "        if (changed) {"),
    ("p3t-handover-new-first", "backend/TurretCrewHold.java", "        if (changed) {\n            free(ops);\n            held = wanted;\n            freed = false;\n        }", "        if (changed) {\n            if (wanted != null) ops.hold(wanted, now);\n            free(ops);\n            held = wanted;\n            freed = false;\n        }"),
    ("p3t-nearest-farthest", "backend/TurretCrewRules.java", "if (d < bestD || d == bestD && before(c, cells[best])) {", "if (best < 0 || d > bestD || d == bestD && before(c, cells[best])) {"),
    ("p3t-nearest-tie-last", "backend/TurretCrewRules.java", "if (d < bestD || d == bestD && before(c, cells[best])) {", "if (d <= bestD) {"),
    ("p3t-tie-x-before-y", "backend/TurretCrewRules.java", "        if (a[1] != b[1]) return a[1] < b[1];\n", ""),
    ("p3t-release-twice", "backend/TurretCrewHold.java", "        if (held == null || freed) return;", "        if (held == null) return;"),
    ("p3t-release-calls-removed", "backend/TurretCrewHold.java", "        if (ops.gone(held)) return;\n", ""),
    ("p3t-release-gun-stripped", "backend/TurretCrewHold.java", "        if (ops.hasGun(held)) ops.haltGun(held);", "        ops.haltGun(held);"),
    ("p3t-forget-keeps-turret", "backend/TurretCrewHold.java", "    public void forget() {\n        held = null;", "    public void forget() {"),
    ("p3t-lost-writes", "backend/TurretCrewHold.java", "    public void lost() {\n        if (held != null) freed = true;", "    public void lost() {"),
    ("p3t-ship-first", "backend/TurretCrewRules.java", "        if (inTurret > 0) return SRC_TURRET;\n        return aboard > 0 ? SRC_SHIP : SRC_NONE;", "        if (aboard > 0) return SRC_SHIP;\n        return inTurret > 0 ? SRC_TURRET : SRC_NONE;"),
    ("p3t-seat-ignores-controller", "CrewGunRules.java", "        if (ctl >= 0 && ctl < seats.length) return ctl;\n", ""),
    ("p3t-seat-forgets-last", "CrewGunRules.java", "        if (last >= 0 && last < seats.length) return last;\n", ""),
    ("cam-r-third-negative-stale", "CrewSightRules.java", "        return ageTicks <= (on", "        return ageTicks >= 0 && ageTicks <= (on"),
    ("cam-r-says-laying", "CrewSightRules.java", "reason != CrewGunRules.R_NONE && reason != CrewGunRules.R_LAYING &&", "reason != CrewGunRules.R_NONE &&"),
    ("cam-r-gunner-orbits", "CrewSightRules.java", "role == CrewSeatAssign.ROLE_GUNNER ? CAM_TURRET", "role == CrewSeatAssign.ROLE_GUNNER ? CAM_ORBIT"),
    ("cam-r-head-returns-at-once", "CrewSightRules.java", "if (!(idle >= HEAD_IDLE)) return off;", ""),
    ("des-commander-only", "CrewDesignateRules.java", "if (role != CrewSeatAssign.ROLE_COMMANDER) return R_NOT_COMMANDER;", ""),
    ("des-taov-allowed", "CrewDesignateRules.java", "if (owner == CrewGunRules.OWNER_TAOV || state == CrewGunRules.TAOV_OWNED) return R_TAOV;", ""),
    ("des-hand-allowed", "CrewDesignateRules.java", "if (owner == CrewGunRules.OWNER_HAND || state == CrewGunRules.HAND_OWNED) return R_HAND;", ""),
    ("des-no-rate", "CrewDesignateRules.java", "if (sentThisTick > MAX_PER_TICK) return R_RATE;", ""),
    ("des-cancel-loose", "CrewDesignateRules.java", "> CANCEL_DEG;", "> CANCEL_DEG * 2;"),
    ("des-done-early", "CrewDesignateRules.java", "return held >= DONE_TICKS;", "return held >= DONE_TICKS - 1;"),
    ("des-done-in-window", "CrewDesignateRules.java", "if (pitchHeld || !(errDeg <= DONE_DEG)) return 0;", "if (!(errDeg <= DONE_DEG)) return 0;"),
    ("des-no-timeout", "CrewDesignateRules.java", "return now - since > TIMEOUT;", "return false;"),
    ("des-override-anyone", "CrewDesignateRules.java", "return sameCommander && sinceLastTicks >= 0", "return sinceLastTicks >= 0"),
    ("des-override-forever", "CrewDesignateRules.java", "sinceLastTicks <= REFRESH_TICKS;", "true;"),
    ("des-empty-seat-refused", "CrewDesignateRules.java", "if (!holds(state) && state != CrewGunRules.NO_GUNNER) return R_NOT_OURS;", "if (!holds(state)) return R_NOT_OURS;"),
    ("des-no-cmd-hold", "CrewDesignateRules.java", "return designating && st == CrewGunRules.NO_GUNNER ? CMD_HELD : st;", "return st;"),
    ("des-cmd-not-held", "CrewDesignateRules.java", "return CrewGunRules.holdsMount(state) || state == CMD_HELD;", "return CrewGunRules.holdsMount(state);"),
    ("des-ai-not-taken", "CrewDesignateRules.java", "playerGunner || designating);", "playerGunner);"),
    ("des-gunner-sit-releases", "CrewDesignateRules.java", "return prev == CMD_HELD && now != CMD_HELD && CrewGunRules.holdsMount(now);", "return false;"),
    ("des-no-clamp", "CrewDesignateRules.java", "if (!(max > 0) || d <= max) return p.clone();", "return p.clone();"),
    ("cam-r-third-no-hold", "CrewSightRules.java", "(on ? THIRD_HOLD : THIRD_FRESH)", "THIRD_FRESH"),
    ("cam-r-mark-on-loose", "CrewSightRules.java", "Math.hypot(px - cx, py - cy) <= MARK_ON_PX", "Math.abs(px - cx) <= MARK_ON_PX"),
    ("cam-r-mark-edge-never-pins", "CrewSightRules.java", "if (!behind && x >= margin", "if (x >= margin"),
    # LOADER-OPEN-1 (card 4 #5): >= 8 mutations, all must be killed
    ("open-writes-outside-window", "backend/CrewAutoloaderRules.java", "        return phase == TO_ANGLE || raised(phase) || aborted && phase == LOWER_CASSETTE;", "        return phase != IDLE;"),
    ("open-abort-no-resume", "backend/CrewAutoloaderBlockEntity.java", "        if (mode == CrewAutoloaderRules.MODE_OPEN) closeWindow(open, ", "        if (false) closeWindow(open, "),
    ("open-fight-no-abort", "backend/CrewAutoloaderRules.java", "        return count > FIGHT_TICKS;", "        return false;"),
    ("open-lease-never-expires", "backend/CrewAutoloaderRules.java", "        return now - renewedAt <= HOLD_LEASE;", "        return true;"),
    ("open-ram-any-bore", "backend/CrewAutoloaderRules.java", "        return charge ? bore == BORE_SHOT : bore == BORE_EMPTY;", "        return true;"),
    ("open-ring-ignores-open", "backend/CrewAutoloaderRules.java", "        return !openServes;", "        return true;"),
    ("open-turned-no-lower", "backend/CrewAutoloaderRules.java", "        return raised ? R_LOWER : R_ALIGN;", "        return R_ALIGN;"),
    ("open-handback-means-refused", "backend/CrewAutoloaderBlockEntity.java", "if (!in || !CrewAutoloaderRules.taken(before, after, charge)) {", "if (!in) {"),
    ("open-bind-two", "backend/CrewAutoloaderRules.java", "        return !otherLive || otherIsMe;", "        return true;"),
    ("open-3x3-takes-big", "backend/CrewAutoloaderRules.java", "        return size >= LARGE ? big : !big;", "        return size >= LARGE ? big : true;"),
    ("open-load-drops-other-kind", "backend/CrewAutoloaderBlockEntity.java", "            inv.deserializeNBT(tag.getCompound(\"AlInv\"));", "            inv.deserializeNBT(tag.getCompound(\"AlInv\"));\n            for (int i = 0; i < CrewAutoloaderRules.SLOTS; i++) if (!CrewAutoloaderRules.accepts(size(), bigItem(inv.getStackInSlot(i)))) inv.setStackInSlot(i, ItemStack.EMPTY);"),
    ("open-column-1-3", "backend/CrewAutoloaderRules.java", "COLUMN_MIN = 1, COLUMN_MAX = 4;", "COLUMN_MIN = 1, COLUMN_MAX = 3;"),
    ("open-align-long-way", "backend/CrewAutoloaderRules.java", "        return wrap180(to - from);", "        return to - from;"),
]


# LOADER-OPEN-1: block-entity source guards (not compiled here: Minecraft types) - copied with the mutations, checked in run()
GUARDED = ["backend/CrewAutoloaderBlockEntity.java"]


def open_guards(src_dir):
    """Card 3.6 invariants 1 / 3.5 old saves, read from the block entity's source: a round leaves its cell only when the bore
    moved on (CrewAutoloaderRules.taken in both rams); load() never filters or clears cells."""
    p = os.path.normpath(os.path.join(src_dir, GUARDED[0]))
    if not os.path.exists(p):
        return []
    with open(p, encoding="utf-8") as f:
        txt = f.read()
    bad = []
    if "if (!in || !CrewAutoloaderRules.taken(before, after, charge)) {" not in txt or "boolean taken = CrewAutoloaderRules.taken(before, after, charge);" not in txt:
        bad.append("FAIL OPEN invariant 1: a ram decides 'taken' by the bore moving on (CrewAutoloaderRules.taken)")
    if "if (!CrewAutoloaderRules.mayRam(before, charge)) return false;\n        boolean in = CrewQfBreech.load(" not in txt:
        bad.append("FAIL OPEN review C: ramOpen checks the bore state before pushing (CrewAutoloaderRules.mayRam)")
    e = txt.find("private void end(String why, boolean abort)")
    cw = txt.find("private void closeWindow(")
    if e < 0 or cw < 0 or "if (mode == CrewAutoloaderRules.MODE_OPEN) closeWindow(open," not in txt[e:txt.find("\n    }\n", e)] or "g.resume();" not in txt[cw:txt.find("\n    }\n", cw)]:
        bad.append("FAIL OPEN r2: every cycle end closes the window and resumes TAOV (end -> closeWindow -> resume)")
    i = txt.find("public void load(CompoundTag tag)")
    body = txt[i:txt.find("\n    @Override", i)] if i >= 0 else ""
    if not body or "accepts(" in body or "setStackInSlot(" in body:
        bad.append("FAIL OPEN 3.5: load() keeps every cell as saved (no filter, no clearing)")
    return bad


def run(src_dir, label):
    out = tempfile.mkdtemp(prefix="crew_")
    try:
        files = [os.path.normpath(os.path.join(src_dir, f)) for f in REAL]
        h = os.path.join(out, "CrewChecks.java")
        with open(h, "w", encoding="utf-8") as f:
            f.write(HARNESS)
        c = subprocess.run(["javac", "-nowarn", "-d", out] + files + [h], capture_output=True, text=True)
        if c.returncode != 0:
            return False, "COMPILE ERROR " + label + "\n" + c.stderr[-2000:]
        r = subprocess.run(["java", "-cp", out, "CrewChecks"], capture_output=True, text=True)
        g = open_guards(src_dir)
        txt = r.stdout.strip() + ("\n" + "\n".join(g) if g else "") + ("\nGUARDS open " + ("FAIL" if g else "pass"))
        return r.returncode == 0 and not g, txt
    finally:
        shutil.rmtree(out, ignore_errors=True)


RESEARCH = "origin/research/taov-controlcraft-ai-20261025"
DECOMP = "docs/ai/reference/decompiled/taov-0.7.21/src/com/verr1/taov/"
# (stub file, decompiled file, regex that must match the decompiled source) - card 9b "stub consistency"
STUB_SIGS = [
    ("TaovBaseNpc.java.txt", "entities/npcs/TaovBaseNpc.java", r"public class TaovBaseNpc extends PathfinderMob"),
    ("TaovBaseNpc.java.txt", "entities/npcs/TaovBaseNpc.java", r"public boolean isWorking\b"),
    ("TaovBaseNpc.java.txt", "entities/npcs/TaovBaseNpc.java", r"public void getUp\(Level \w+\)"),
    ("BaseCrewNpc.java.txt", "entities/npcs/crew/BaseCrewNpc.java", r"public class BaseCrewNpc extends TaovBaseNpc"),
    ("BaseCrewNpc.java.txt", "entities/npcs/crew/BaseCrewNpc.java", r"this\.f_21345_\.m_25352_"),
    ("NPCToolItem.java.txt", "items/npc_tool/NPCToolItem.java", r"public static List<UUID> getUUIDs\(ItemStack \w+\)"),
    ("NPCToolItem.java.txt", "items/npc_tool/NPCToolItem.java", r'"SelectedNPCs"'),
]


def stub_consistency():
    """Card 9b: every signature the stubs claim exists in the decompiled TAOV 0.7.21 (research branch). SKIP if not fetchable."""
    ok, bad = 0, []
    for stub, dec, rx in STUB_SIGS:
        r = subprocess.run(["git", "-C", ROOT, "show", RESEARCH + ":" + DECOMP + dec], capture_output=True, text=True)
        if r.returncode != 0:
            return "SKIP (research branch not fetched: git fetch origin research/taov-controlcraft-ai-20261025)"
        if re.search(rx, r.stdout):
            ok += 1
        else:
            bad.append(stub + " <- " + dec + " /" + rx + "/")
    return f"PASS {ok}/{len(STUB_SIGS)}" if not bad else "FAIL " + "; ".join(bad)


def protocol_contract():
    """Crew protocol 24: ids 0..29, exact physical optical and flight view, status point last."""
    bad = []
    net = open(os.path.join(PKG, "CrewNetwork.java"), encoding="utf-8").read()
    m = re.search(r'PROTOCOL\s*=\s*"(\d+)"', net)
    if not m or m.group(1) != "24":
        bad.append("protocol is " + (m.group(1) if m else "?") + ", want 24")
    if "PROTOCOL::equals, PROTOCOL::equals" not in net:
        bad.append("client / server acceptance is not PROTOCOL::equals")
    ids = [int(x) for x in re.findall(r"registerMessage\((\d+),", net)]
    if ids != list(range(len(ids))) or len(ids) != 30:
        bad.append("message ids " + str(ids))
    if not re.search(r"registerMessage\(6, CrewDesignatePacket\.class[^;]*PLAY_TO_SERVER", net, re.S):
        bad.append("id 6 is not CrewDesignatePacket C2S")
    if not re.search(r"registerMessage\(7, CrewAmmoSelectPacket\.class[^;]*PLAY_TO_SERVER", net, re.S):
        bad.append("id 7 is not CrewAmmoSelectPacket C2S")
    if not re.search(r"registerMessage\(8, CrewRadarPacket\.class[^;]*PLAY_TO_SERVER", net, re.S):
        bad.append("id 8 is not CrewRadarPacket C2S")
    if not re.search(r"registerMessage\(9, CrewWeaponPacket\.class[^;]*PLAY_TO_SERVER", net, re.S):
        bad.append("id 9 is not CrewWeaponPacket C2S")
    if not re.search(r"registerMessage\(10, CrewWeaponListPacket\.class[^;]*PLAY_TO_CLIENT", net, re.S):
        bad.append("id 10 is not CrewWeaponListPacket S2C")
    if not re.search(r"registerMessage\(11, CrewWeaponToolPacket\.class[^;]*PLAY_TO_SERVER", net, re.S):
        bad.append("id 11 is not CrewWeaponToolPacket C2S")
    if not re.search(r"registerMessage\(12, CrewRadarActionPacket\.class[^;]*PLAY_TO_SERVER", net, re.S):
        bad.append("id 12 is not CrewRadarActionPacket C2S")
    if not re.search(r"registerMessage\(13, CrewRadarFramePacket\.class[^;]*PLAY_TO_CLIENT", net, re.S):
        bad.append("id 13 is not CrewRadarFramePacket S2C")
    if not re.search(r"registerMessage\(14, CrewWeaponTargetPacket\.class[^;]*PLAY_TO_SERVER", net, re.S):
        bad.append("id 14 is not CrewWeaponTargetPacket C2S")
    if not re.search(r"registerMessage\(15, CrewWeaponTargetStatePacket\.class[^;]*PLAY_TO_CLIENT", net, re.S):
        bad.append("id 15 is not CrewWeaponTargetStatePacket S2C")
    if not re.search(r"registerMessage\(16, CrewWeaponProfilePacket\.class[^;]*PLAY_TO_SERVER", net, re.S):
        bad.append("id 16 is not CrewWeaponProfilePacket C2S")
    if not re.search(r"registerMessage\(17, CrewWeaponProfileStatePacket\.class[^;]*PLAY_TO_CLIENT", net, re.S):
        bad.append("id 17 is not CrewWeaponProfileStatePacket S2C")
    if not re.search(r"registerMessage\(18, CrewOpticalEnterPacket\.class[^;]*PLAY_TO_CLIENT", net, re.S):
        bad.append("id 18 is not CrewOpticalEnterPacket S2C")
    if not re.search(r"registerMessage\(19, CrewIrStatePacket\.class[^;]*PLAY_TO_CLIENT", net, re.S):
        bad.append("id 19 is not CrewIrStatePacket S2C")
    for id, name, direction in [(20,"CrewArmActionPacket","SERVER"),(21,"CrewArmStatePacket","CLIENT"),(22,"CrewWeaponMemberPacket","SERVER"),(23,"CrewWeaponMemberPagePacket","CLIENT"),(24,"CrewFlightPacket","SERVER"),(25,"CrewFlightPagePacket","CLIENT"),(26,"CrewFlightEnterPacket","CLIENT"),(27,"CrewFlightPosePacket","CLIENT"),(28,"CrewConsoleAction","SERVER"),(29,"CrewConsoleState","CLIENT")]:
        if not re.search(r"registerMessage\("+str(id)+r", "+name+r"\.class[^;]*PLAY_TO_"+direction, net, re.S):
            bad.append("wrong ARM packet direction: "+name)
    st = open(os.path.join(PKG, "CrewGunStatusPacket.java"), encoding="utf-8").read()
    enc = st[st.index("static void encode"):st.index("static CrewGunStatusPacket decode")]
    if enc.rfind("writeBoolean(p.designated)") < enc.rfind("writeByte(p.reason)"):
        bad.append("status: the designated point is not written after the old fields")
    return bad


def source_contract():
    bad = []
    for name in sorted(os.listdir(PKG)):
        if not name.endswith(".java") or name == "CrewTaovBridge.java":
            continue
        with open(os.path.join(PKG, name), encoding="utf-8") as f:
            if re.search(r"^\s*import\s+(static\s+)?com\.verr1\.", f.read(), re.M):
                bad.append(name)
    return bad


# CREW-P3S card 4.1 / review N2: the gun scope classes crew/client may use (the real packages: CannonScopeOptics is in client/)
# SCOPE-M1 (card 3.7 #9c): + cannon.ModernScopeEye, the modern scope's eyepiece geometry (read-only, no occupancy)
SCOPE_ALLOWED_CLIENT = {"cannon.CannonScopeAttachments", "cannon.CannonScopeBallistics", "client.CannonScopeOptics", "cannon.ModernScopeEye"}


def code_only(txt):
    """Java source without comments (the contracts are about references, not prose)."""
    txt = re.sub(r"/\*.*?\*/", " ", txt, flags=re.S)
    return re.sub(r"//[^\n]*", " ", txt)


def layer_contract():
    """CREW-P2 / TK-018 4b: the role layer (crew/, crew/client/) never imports track / ground-AI / TAOV types; only crew/backend/
    may. CREW-P3S: crew/ uses no scope class, crew/client/ only SCOPE_ALLOWED_CLIENT; nothing under crew/ occupies the scope or
    touches the scope's own client controller (review B1 (b'))."""
    bad = []
    for sub in ("", "client"):
        d = os.path.join(PKG, sub)
        for name in sorted(os.listdir(d)):
            if not name.endswith(".java"):
                continue
            with open(os.path.join(d, name), encoding="utf-8") as f:
                txt = code_only(f.read())
            if re.search(r"com\.yourname\.radaraddon\.(vehicle\.wheel|ai\.ground)\b", txt) or re.search(r"\bcom\.verr1\.", txt) and name != "CrewTaovBridge.java":
                bad.append(os.path.join(sub, name))
            for m in re.finditer(r"com\.yourname\.radaraddon\.((?:cannon|client)\.\w*(?:Scope|Optics)\w*)", txt):
                if sub != "client" or m.group(1) not in SCOPE_ALLOWED_CLIENT:
                    bad.append(os.path.join(sub, name) + " -> " + m.group(1))
    # CREW-P3S: the scope reads shared by every CBC-mount back end (and the container bench) stay ground-AI / TAOV free
    with open(os.path.join(PKG, "backend", "CrewScopeRead.java"), encoding="utf-8") as f:
        txt = code_only(f.read())
    if re.search(r"com\.yourname\.radaraddon\.(vehicle\.wheel|ai\.ground)\b|\bcom\.verr1\.", txt):
        bad.append("backend/CrewScopeRead.java -> ground AI / TAOV")
    # CREW-P3T: the turret gunner's rules / hold are pure (the turret's lease only); its back end never reaches TAOV or the
    # CBC-mount AI's lease (review H1: GroundGunHold is not the turret's)
    for name in ("TurretCrewRules.java", "TurretCrewHold.java", "TurretEyeRules.java", "CrewAutoloaderRules.java"):
        with open(os.path.join(PKG, "backend", name), encoding="utf-8") as f:
            txt = code_only(f.read())
        for m in re.finditer(r"^\s*import\s+([\w.]+);", txt, re.M):
            if not re.match(r"java\.|com\.yourname\.radaraddon\.(crew\.CrewGunRules|turret\.TurretLease)$", m.group(1)):
                bad.append("backend/" + name + " -> " + m.group(1) + " (must stay pure)")
    with open(os.path.join(PKG, "backend", "TurretGunBackend.java"), encoding="utf-8") as f:
        txt = code_only(f.read())
    if re.search(r"\bcom\.verr1\.|ScopeTaovBridge|GroundGunHold|GroundGunBackend", txt):
        bad.append("backend/TurretGunBackend.java -> TAOV / the CBC-mount AI's lease / GroundGunBackend")
    # user 11-18: the turret's optics keep the sight kind (a modern scope bound to the trunnion is the M1 sight, not T0)
    for m in re.finditer(r"new CrewGunOptics\(([^;]*)\);", txt, re.S):
        if "o.kind()" not in m.group(1):
            bad.append("backend/TurretGunBackend.java -> CrewGunOptics rebuilt without o.kind() (M1 sight lost on a turret)")
    for root, _, files in os.walk(PKG):
        for name in files:
            if name.endswith(".java"):
                with open(os.path.join(root, name), encoding="utf-8") as f:
                    txt = code_only(f.read())
                if re.search(r"\btryOccupy\b|CannonScopeClientController", txt):
                    bad.append(os.path.relpath(os.path.join(root, name), PKG) + " -> occupies the scope / its controller")
    return sorted(set(bad))


def mutated_copy(mut):
    name, fname, old, new = mut
    d = tempfile.mkdtemp(prefix="crewmut_")
    for f in REAL + GUARDED:
        dst = os.path.normpath(os.path.join(d, "crew", f))
        os.makedirs(os.path.dirname(dst), exist_ok=True)
        shutil.copy(os.path.join(PKG, f), dst)
    d = os.path.join(d, "crew")
    p = os.path.normpath(os.path.join(d, fname))
    with open(p, encoding="utf-8") as f:
        s = f.read()
    if old not in s:
        shutil.rmtree(d, ignore_errors=True)
        raise SystemExit("mutation anchor missing: " + name)
    with open(p, "w", encoding="utf-8") as f:
        f.write(s.replace(old, new, 1))
    return d


def main():
    args = sys.argv[1:]
    only = next((x.split("=", 1)[1] for x in args if x.startswith("--only=")), None)
    if "--old-shift" in args:
        # CREW-P3 regression: vanilla Shift gets off a crew seat on the first tick again (before P3) -> must fail
        d = mutated_copy(OLD_SHIFT)
        try:
            good, text = run(d, OLD_SHIFT[0])
        finally:
            shutil.rmtree(os.path.dirname(d), ignore_errors=True)
        print("\n".join(l for l in text.splitlines() if l.startswith("FAIL") or l.startswith("RESULT")))
        print("REGRESSION Shift tap gets off at once (before P3):", "PASSES (bad)" if good else "fails as expected")
        sys.exit(0 if not good else 1)
    if "--mutate" in args or only:
        killed = 0
        muts = [m for m in MUTATIONS if not only or only in m[0]]
        for m in muts:
            d = mutated_copy(m)
            try:
                good, text = run(d, m[0])
            finally:
                shutil.rmtree(os.path.dirname(d), ignore_errors=True)
            status = "SURVIVED" if good else "KILLED"
            killed += 0 if good else 1
            print(f"{status} {m[0]}")
            if only:
                print(text)
        print(f"MUTATIONS killed={killed}/{len(muts)}")
        sys.exit(0 if killed == len(muts) else 1)
    good, text = run(PKG, "working tree")
    print(text)
    bad = source_contract()
    print("SOURCE crew/ imports com.verr1 outside CrewTaovBridge: " + (", ".join(bad) if bad else "none"))
    lay = layer_contract()
    print("LAYER crew/ + crew/client/ use track / ground-AI / TAOV types or scope classes beyond the allowed: " + (", ".join(lay) if lay else "none"))
    bad = bad or lay
    proto = protocol_contract()
    print("PROTOCOL crew 24, console 28 C2S / 29 S2C, ids 6/7/8/9/11/12/14/16 C2S, weapon/radar/GPS/profile/EO 10/13/15/17/18 S2C, status point last: " + ("; ".join(proto) if proto else "ok"))
    bad = bad or proto
    stubs = stub_consistency()
    print("STUBS TAOV stand-ins vs decompiled 0.7.21: " + stubs)
    bad = bad or stubs.startswith("FAIL")
    sys.exit(0 if good and not bad else 1)


if __name__ == "__main__":
    main()
