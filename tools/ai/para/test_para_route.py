"""PA-1 (docs/ai/tasks/2026-11-17-para-p1-board.md, acceptance 1-3; review K2/K5/K6/K7/N2): offline tests of the pure classes.

Compiles the REAL classes from src/main/java/com/yourname/radaraddon/para/ (ShipCells, ShipRoute, ShipRouteStep, ShipEntries,
ShipEntry, HullDetour, ParaRules; no Minecraft types) with a Java test main and runs it on:
  - the real hull snapshot from the PA-0 container run (tools/ai/para/hull-ground.txt: open tail door, oak side door, head-height
    window, floor hole, ladder up through a roof hatch, wing), and
  - a synthetic acceptance-5 cabin: 6 seats on two decks, a corner, an oak tail door, an open side door, a ladder with a wooden
    trapdoor hatch to the upper deck, a slab on the floor, a window.
  (default)  : run the checks on the working tree -> all must pass
  --mutate   : apply each source mutation to a copy, recompile, run -> every mutation must be KILLED (some check fails)
  --only=NAME: run just the mutation(s) whose name contains NAME and show the failing checks (regression demo, acceptance 3)
Offline harness only: "harness passes", never "game verified".
"""
import os
import shutil
import subprocess
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(os.path.dirname(HERE)))
SRC = os.path.join(ROOT, "src", "main", "java", "com", "yourname", "radaraddon")
PKG = SRC  # files below are relative to the mod package root
REAL = ["hullwalk/ShipCells.java", "hullwalk/ShipRoute.java", "hullwalk/ShipRouteStep.java", "hullwalk/ShipEntries.java",
        "hullwalk/ShipEntry.java", "hullwalk/HullDetour.java", "hullwalk/ShipRouteOptions.java", "hullwalk/HullDoors.java", "hullwalk/HullDoorKind.java", "hullwalk/HullLocks.java", "para/ParaRules.java"]
HULL = os.path.join(HERE, "hull-ground.txt")

HARNESS = r'''
import com.yourname.radaraddon.hullwalk.*;
import com.yourname.radaraddon.para.*;
import java.nio.file.*;
import java.util.*;

public class RouteChecks {
  static int pass, fail;
  static void ok(boolean c, String m){ if(c) pass++; else { fail++; System.out.println("FAIL " + m); } }
  static int[] c(int x, int y, int z){ return new int[]{x, y, z}; }
  static double[] p(double x, double z){ return new double[]{x, 0, z}; }
  static final int N = ParaRules.ROUTE_NODES;

  static ShipCells load(String f) throws Exception {
    ShipCells s = new ShipCells();
    for (String line : Files.readAllLines(Path.of(f))) { String[] q = line.trim().split(" "); if (q.length == 4) s.put(Integer.parseInt(q[0]), Integer.parseInt(q[1]), Integer.parseInt(q[2]), q[3].charAt(0)); }
    return s;
  }
  static boolean has(List<ShipRouteStep> r, int x, int y, int z){ if (r == null) return false; for (var s : r) if (s.x==x && s.y==y && s.z==z) return true; return false; }
  static boolean hasEntry(List<ShipEntry> es, int x, int y, int z, int dx, int dz){ for (var e : es) if (e.x==x && e.y==y && e.z==z && e.dx==dx && e.dz==dz) return true; return false; }
  static boolean entryAt(List<ShipEntry> es, int x, int y, int z){ for (var e : es) if (e.x==x && e.y==y && e.z==z) return true; return false; }
  static int count(List<ShipRouteStep> r, int action){ int n = 0; if (r != null) for (var s : r) if (s.action == action) n++; return n; }
  /** every move: one horizontal axis by 1 (no diagonals), height by at most 1; never through a blocking cell except a seat goal */
  static boolean wellFormed(ShipCells s, List<ShipRouteStep> r){
    if (r == null) return false;
    for (int i = 1; i < r.size(); i++) {
      var a = r.get(i-1); var b = r.get(i);
      int dx = Math.abs(a.x-b.x), dz = Math.abs(a.z-b.z), dy = Math.abs(a.y-b.y);
      if (dx + dz > 1 || dy > 1 || dx + dz + dy == 0) return false;
      boolean goal = i == r.size() - 1;
      if (s.blocks(b.x, b.y, b.z) && !(goal && s.at(b.x, b.y, b.z) == 'S')) return false;
      if (s.blocks(b.x, b.y + 1, b.z)) return false;
    }
    return true;
  }
  static String show(List<ShipRouteStep> r){ return r == null ? "null" : r.toString(); }

  /** Acceptance-5 cabin. x 0..13, z 0..6, floor y=0, walls y1..7, roof y=8; partition x=11 z1..4 (corner); upper deck y=4 over
   *  x1..4 with a hatch (trapdoor) at (4,4,3) over a ladder (4,1..3,3); seats: lower (6..9,1,1), upper (1,5,1),(2,5,1);
   *  oak tail door (13,1..2,3); open side door (10,1..2,6); slab at (8,1,3); window at (3,2,0). */
  static ShipCells cabin(){
    ShipCells s = new ShipCells();
    for (int x = 0; x <= 13; x++) for (int z = 0; z <= 6; z++) {
      s.put(x, 0, z, '#'); s.put(x, 8, z, '#');
      for (int y = 1; y <= 7; y++) if (x == 0 || x == 13 || z == 0 || z == 6) s.put(x, y, z, '#');
    }
    s.put(13, 1, 3, 'D'); s.put(13, 2, 3, 'D');
    s.put(10, 1, 6, ' '); s.put(10, 2, 6, ' ');
    s.put(3, 2, 0, ' ');
    for (int z = 1; z <= 4; z++) for (int y = 1; y <= 3; y++) s.put(11, y, z, '#');
    for (int x = 1; x <= 4; x++) for (int z = 1; z <= 5; z++) s.put(x, 4, z, '#');
    s.put(4, 4, 3, 'T');
    for (int y = 1; y <= 3; y++) s.put(4, y, 3, 'L');
    for (int x = 6; x <= 9; x++) s.put(x, 1, 1, 'S');
    s.put(1, 5, 1, 'S'); s.put(2, 5, 1, 'S');
    s.put(8, 1, 3, 'H');
    return s;
  }

  /** Tank: x 0..6, z 0..3, floor y0, 1-high interior y1 (walls round it), roof y2 at height h-1; hatches (wooden trapdoors) at
   *  (2,r,1) over the commander's seat (2,1,1), (3,r,2) over a landing cell (3,1,2) next to the gunner's seat (3,1,1), (5,r,2) over
   *  the driver's seat (5,1,2); a seat (1,1,2) with no hatch near. h = 3: the roof top is 3 cells above the ground. */
  static ShipCells tank(int h){
    ShipCells s = new ShipCells();
    int r = h - 1;
    for (int x = 0; x <= 6; x++) for (int z = 0; z <= 3; z++) {
      s.put(x, 0, z, '#'); s.put(x, r, z, '#');
      for (int y = 1; y < r; y++) if (x == 0 || x == 6 || z == 0 || z == 3 || y > 1) s.put(x, y, z, '#');
    }
    s.put(2, r, 1, 'T'); s.put(3, r, 2, 'T'); s.put(5, r, 2, 'T');
    if (r > 2) { s.put(2, 2, 1, ' '); s.put(3, 2, 2, ' '); s.put(5, 2, 2, ' '); }
    s.put(2, 1, 1, 'S'); s.put(3, 1, 1, 'S'); s.put(5, 1, 2, 'S'); s.put(1, 1, 2, 'S');
    return s;
  }

  public static void main(String[] a) throws Exception {
    // ================= real PA-0 hull (acceptance 1)
    ShipCells h = load(a[0]);
    List<ShipEntry> he = ShipEntries.find(h);
    System.out.println("hull-ground entries: " + he);
    ok(hasEntry(he, 8, 1, 2, 1, 0), "hull: tail door (8,1,2) out +x is an entry");
    ok(hasEntry(he, 4, 1, 4, 0, 1), "hull: side door (4,1,4) out +z is an entry");
    ok(!entryAt(he, 2, 1, 1) && !entryAt(he, 2, 2, 1), "hull: head-height window (2,2,0) is not an entry");
    ok(!entryAt(he, 5, 1, 2) && !entryAt(he, 7, 1, 2) && !entryAt(he, 6, 1, 1) && !entryAt(he, 6, 1, 3), "hull: floor hole (6,0,2) is not an entry");
    boolean roofE = false; for (var e : he) if (e.y >= 5) roofE = true;
    ok(!roofE, "hull: the roof top is never an entry");
    var tail = ShipRoute.find(h, c(9, 0, 2), c(2, 1, 2), N);
    System.out.println("hull tail -> front: " + show(tail));
    ok(tail != null && tail.get(1).action == ShipRoute.STEP_UP, "hull: from the tail station, step up into the door cell");
    ok(wellFormed(h, tail), "hull: tail route well formed");
    ok(tail != null && !has(tail, 6, 1, 2), "hull: tail route walks around the floor hole (6,1,2)");
    var side = ShipRoute.find(h, c(4, 0, 5), c(2, 1, 2), N);
    System.out.println("hull side door -> front: " + show(side));
    ok(side != null && side.get(1).opens && side.get(1).x == 4 && side.get(1).z == 4, "hull: side door route opens the oak door on entering it");
    ok(wellFormed(h, side), "hull: side route well formed");
    var lad = ShipRoute.find(h, c(1, 1, 2), c(7, 1, 2), N);
    ok(lad != null && wellFormed(h, lad), "hull: from the ladder foot to the tail");
    ok(ShipRoute.find(h, c(2, 1, 2), c(2, 5, 2), N) == null, "hull: the roof top (2,5,2) is not walkable");
    ok(ShipRoute.find(h, c(2, 1, 2), c(2, 1, -1), N) == null, "hull: no way out through the window");

    // ================= synthetic acceptance-5 cabin
    ShipCells s = cabin();
    List<ShipEntry> se = ShipEntries.find(s);
    System.out.println("cabin entries: " + se);
    ok(se.size() == 2 && hasEntry(se, 13, 1, 3, 1, 0) && hasEntry(se, 10, 1, 6, 0, 1), "cabin: exactly the tail door and the side door");
    int[][] seats = {{6,1,1},{7,1,1},{8,1,1},{9,1,1},{1,5,1},{2,5,1}};
    for (int[] st : seats) {
      var r = ShipRoute.find(s, c(14, 0, 3), st, N);
      ok(r != null && wellFormed(s, r), "cabin: tail station -> seat " + Arrays.toString(st));
      ok(r != null && r.get(1).action == ShipRoute.STEP_UP && r.get(1).opens, "cabin: first move steps up into the closed oak door and opens it " + Arrays.toString(st));
      ok(r != null && !has(r, 11, 1, 3) && !has(r, 11, 1, 4), "cabin: never through the partition " + Arrays.toString(st));
      ok(r != null && !has(r, 8, 1, 3), "cabin: never on the slab cell " + Arrays.toString(st));
      boolean high = false; if (r != null) for (var q : r) if (q.y >= 9) high = true;
      ok(!high, "cabin: never on the roof " + Arrays.toString(st));
      int seatsOn = 0; if (r != null) for (int i = 0; i < r.size() - 1; i++) if (s.at(r.get(i).x, r.get(i).y, r.get(i).z) == 'S') seatsOn++;
      ok(seatsOn == 0, "cabin: never through another seat " + Arrays.toString(st));
    }
    var corner = ShipRoute.find(s, c(14, 0, 3), c(6, 1, 1), N);
    System.out.println("cabin tail -> seat (6,1,1): " + show(corner));
    ok(has(corner, 12, 1, 5) && has(corner, 11, 1, 5), "cabin: tail route turns the corner round the partition at z=5");
    var up = ShipRoute.find(s, c(14, 0, 3), c(1, 5, 1), N);
    System.out.println("cabin tail -> upper seat (1,5,1): " + show(up));
    ok(count(up, ShipRoute.CLIMB_UP) >= 3, "cabin: climbs the ladder to the upper deck");
    boolean hatch = false; if (up != null) for (var q : up) if (q.x == 4 && q.y == 4 && q.z == 3 && q.opens && q.action == ShipRoute.CLIMB_UP) hatch = true;
    ok(hatch, "cabin: climbs into the trapdoor hatch (4,4,3) and opens it");
    boolean deck = false; if (up != null) for (int i = 1; i < up.size(); i++) if (up.get(i-1).x == 4 && up.get(i-1).y == 4 && up.get(i).y == 5 && up.get(i).action == ShipRoute.STEP_UP) deck = true;
    ok(deck, "cabin: steps from the hatch onto the upper deck");
    var sideR = ShipRoute.find(s, c(10, 0, 7), c(9, 1, 1), N);
    ok(sideR != null && sideR.get(1).action == ShipRoute.STEP_UP && !sideR.get(1).opens, "cabin: open side door, no door to open");
    var slab = ShipRoute.find(s, c(9, 1, 3), c(7, 1, 3), N);
    ok(slab != null && !has(slab, 8, 1, 3) && slab.size() > 3, "cabin: walks around the slab between (9,1,3) and (7,1,3)");
    var past = ShipRoute.find(s, c(5, 1, 1), c(10, 1, 1), N);
    ok(past != null && wellFormed(s, past) && !has(past, 7, 1, 1), "cabin: walks past the seat row, not through it");
    ok(ShipRoute.find(s, c(14, 0, 3), c(6, 1, 1), 5) == null, "cabin: node budget exhausted -> no route (K6)");
    // a closed partition: block the corridor round the corner -> no route
    ShipCells closed = cabin(); closed.put(11, 1, 5, '#'); closed.put(11, 2, 5, '#');
    ok(ShipRoute.find(closed, c(14, 0, 3), c(6, 1, 1), N) == null, "cabin: blocked corridor -> no route (D-A11 tells the player)");
    // a two-high step is not taken
    ShipCells ledge = new ShipCells();
    for (int x = 0; x <= 4; x++) { ledge.put(x, 0, 0, '#'); ledge.put(x, 6, 0, '#'); }
    ledge.put(3, 1, 0, '#'); ledge.put(4, 1, 0, '#'); ledge.put(3, 2, 0, '#'); ledge.put(4, 2, 0, '#');
    ok(ShipRoute.find(ledge, c(1, 1, 0), c(4, 3, 0), N) == null, "two-high ledge: not climbed without a ladder");
    ShipCells step1 = new ShipCells();
    for (int x = 0; x <= 4; x++) { step1.put(x, 0, 0, '#'); step1.put(x, 6, 0, '#'); }
    step1.put(3, 1, 0, '#'); step1.put(4, 1, 0, '#');
    var st1 = ShipRoute.find(step1, c(1, 1, 0), c(4, 2, 0), N);
    ok(st1 != null && count(st1, ShipRoute.STEP_UP) == 1, "one-high step: taken as STEP_UP");
    // an open balcony (floor, no roof) joining two rooms is not walked: only cabin cells are
    ShipCells bal = new ShipCells();
    for (int x = 0; x <= 6; x++) {
      for (int z = 0; z <= 5; z++) bal.put(x, 0, z, '#');
      for (int z = 0; z <= 4; z++) bal.put(x, 3, z, '#');
      for (int y = 1; y <= 2; y++) { bal.put(x, y, 0, '#'); bal.put(x, y, 4, '#'); }
    }
    for (int z = 0; z <= 4; z++) for (int y = 1; y <= 2; y++) { bal.put(0, y, z, '#'); bal.put(6, y, z, '#'); bal.put(3, y, z, '#'); }
    bal.put(1, 1, 4, ' '); bal.put(1, 2, 4, ' '); bal.put(5, 1, 4, ' '); bal.put(5, 2, 4, ' ');
    ok(ShipRoute.find(bal, c(1, 1, 2), c(5, 1, 2), N) == null, "open balcony between two rooms is not walked (roof top / outside never walked)");
    // low ceiling over the cell before a step: no head room to step up
    ShipCells low = new ShipCells();
    for (int x = 0; x <= 5; x++) { low.put(x, 0, 0, '#'); low.put(x, 6, 0, '#'); }
    low.put(3, 1, 0, '#'); low.put(4, 1, 0, '#'); low.put(5, 1, 0, '#'); low.put(2, 3, 0, '#');
    ok(ShipRoute.find(low, c(1, 1, 0), c(4, 2, 0), N) == null, "low ceiling over the step's foot: no step up (head room)");
    low.put(2, 3, 0, ' ');
    ok(ShipRoute.find(low, c(1, 1, 0), c(4, 2, 0), N) != null, "same step with head room: step up");
    // the queue points go straight out along the entry normal
    ShipEntry te = null; for (var e : se) if (e.x == 13) te = e;
    double[] q2 = te == null ? null : te.queuePoint(2, ParaRules.QUEUE_STEP);
    ok(q2 != null && Math.abs(q2[0] - (14.5 + 2 * ParaRules.QUEUE_STEP)) < 1e-9 && Math.abs(q2[2] - 3.5) < 1e-9, "queue point 2 is 2 queue steps further out (K7)");

    // ================= detour round a parked hull (K2 / N2)
    double[] mn = {0, 0, 0}, mx = {9, 4, 5};
    double m = ParaRules.DETOUR_MARGIN;
    ok(HullDetour.around(mn, mx, m, p(-5, 2.5), p(-5, 10)).length == 0, "detour: same side, nothing in the way -> no way points");
    double[][][] cases = {
      {{-5, 2.5}, {14, 2.5}}, {{4.5, -6}, {4.5, 11}}, {{-5, 2.5}, {6, 7}}, {{14, -1}, {-4, 6}}, {{11, 6}, {-3, -1}}};
    int[] want = {2, 2, 1, 2, 2};
    for (int i = 0; i < cases.length; i++) {
      double[] P = p(cases[i][0][0], cases[i][0][1]), T = p(cases[i][1][0], cases[i][1][1]);
      double[][] w = HullDetour.around(mn, mx, m, P, T);
      boolean clear = true; double px = P[0], pz = P[2];
      for (double[] q : w) { if (HullDetour.crosses(0, 0, 9, 5, px, pz, q[0], q[1])) clear = false; px = q[0]; pz = q[1]; }
      if (HullDetour.crosses(0, 0, 9, 5, px, pz, T[0], T[2])) clear = false;
      boolean corners = true; for (double[] q : w) if (!((q[0] == -m || q[0] == 9 + m) && (q[1] == -m || q[1] == 5 + m))) corners = false;
      ok(clear, "detour case " + i + ": no leg crosses the hull " + Arrays.deepToString(w));
      ok(corners, "detour case " + i + ": way points are corners of the widened box");
      ok(w.length == want[i], "detour case " + i + ": " + want[i] + " corner(s), got " + w.length);
    }
    double[][] shortWay = HullDetour.around(mn, mx, m, p(-5, 4), p(14, 4));
    ok(shortWay.length == 2 && shortWay[0][1] == 5 + m, "detour: takes the shorter way round (via +z)");

    // ================= CREW-P1b: crew boarding a tank like a player (card 3.1, acceptance 1, R1 / R7 / R16)
    ShipRouteOptions CR = ShipRouteOptions.CREW, PA = ShipRouteOptions.PARA;
    ShipCells t = tank(3);
    List<int[]> st = ShipEntries.boardingPoints(t, 0, CR);
    boolean n=false, so=false, e=false, w=false, onHull=false;
    for (int[] q : st) { if (q[2] < 0) n = true; if (q[2] > 3) so = true; if (q[0] > 6) e = true; if (q[0] < 0) w = true; if (t.at(q[0], q[1] - 1, q[2]) != ' ') onHull = true; }
    ok(n && so && e && w, "tank: stations on all four sides (" + st.size() + ")");
    ok(!onHull, "tank: no station stands on the hull");
    var cmd = ShipRoute.search(t, st, null, ShipRoute.seatGoal(c(2, 1, 1)), N, CR);
    System.out.println("tank -> commander seat: " + show(cmd));
    ok(cmd != null && cmd.get(1).action == ShipRoute.VAULT && cmd.get(1).y - cmd.get(0).y == 3, "tank: climbs 3 cells onto the roof (VAULT)");
    ok(cmd != null && cmd.get(cmd.size() - 1).action == ShipRoute.HATCH_DOWN && cmd.get(cmd.size() - 1).opens, "tank: commander drops through the opened hatch straight into the seat (R1)");
    var gun = ShipRoute.search(t, st, null, ShipRoute.seatGoal(c(3, 1, 1)), N, CR);
    System.out.println("tank -> gunner seat: " + show(gun));
    boolean viaHatch = false; if (gun != null) for (int i = 1; i < gun.size() - 1; i++) if (gun.get(i).action == ShipRoute.HATCH_DOWN && gun.get(i).x == 3 && gun.get(i).z == 2 && gun.get(i).y == 1) viaHatch = true;
    ok(viaHatch && gun.get(gun.size() - 1).action == ShipRoute.WALK, "tank: gunner drops through the second hatch, then slides into the seat beside the landing cell (R1)");
    var drv = ShipRoute.search(t, st, null, ShipRoute.seatGoal(c(5, 1, 2)), N, CR);
    ok(drv != null && drv.get(drv.size() - 1).action == ShipRoute.HATCH_DOWN && drv.get(drv.size() - 1).x == 5, "tank: driver through the driver's hatch");
    ok(ShipRoute.search(t, st, null, ShipRoute.seatGoal(c(1, 1, 2)), N, CR) == null, "tank: a seat 2+ cells from any landing cell has no route (old P1 flow)");
    ok(ShipRoute.search(t, st, null, ShipRoute.seatGoal(c(2, 1, 1)), N, PA) == null, "tank: paratrooper options never walk the roof");
    ShipCells tall = tank(4);
    List<int[]> stT = ShipEntries.boardingPoints(tall, 0, CR);
    ok(ShipRoute.search(tall, stT, null, ShipRoute.seatGoal(c(2, 1, 1)), N, CR) == null, "tank 4 cells high: no 4-cell climb");
    // overhang over a station: no climb from under it
    ShipCells ov = tank(3); ov.put(7, 2, 1, '#');
    List<int[]> one = new ArrayList<>(); one.add(c(7, 0, 1));
    ok(ShipRoute.search(ov, one, null, ShipRoute.seatGoal(c(2, 1, 1)), N, CR) == null, "tank: no climb from under an overhang (head room)");
    // shortest (R16): multi-start equals the cheapest single start
    double best = Double.POSITIVE_INFINITY;
    for (int[] q : st) { List<int[]> s1 = new ArrayList<>(); s1.add(q); best = Math.min(best, ShipRoute.cost(ShipRoute.search(t, s1, null, ShipRoute.seatGoal(c(3, 1, 1)), N, CR))); }
    ok(gun != null && Math.abs(ShipRoute.cost(gun) - best) < 1e-9, "tank: the multi-start route is the cheapest (" + ShipRoute.cost(gun) + " vs " + best + ")");
    // leaving (R2): from the commander's seat to any station
    List<int[]> fromSeat = new ArrayList<>(); fromSeat.add(c(2, 1, 1));
    var out = ShipRoute.search(t, fromSeat, null, st, N, CR);
    System.out.println("tank commander -> out: " + show(out));
    ok(out != null && out.get(1).action == ShipRoute.HATCH_UP && out.get(1).opens, "leaving: up out of the hatch from the seat");
    ok(out != null && out.get(out.size() - 1).action == ShipRoute.DROP && out.get(out.size() - 1).y == 0, "leaving: drops off the roof to a station");
    ok(ShipRoute.search(tall, fromSeat, null, stT, N, CR) == null, "leaving a 4-high tank: no 4-cell drop");
    List<int[]> fromGun = new ArrayList<>(); fromGun.add(c(3, 1, 1));
    var outG = ShipRoute.search(t, fromGun, null, st, N, CR);
    System.out.println("tank gunner -> out: " + show(outG));
    boolean upHatch = false, vaultFromUnderHatch = false;
    if (outG != null) for (int i = 1; i < outG.size(); i++) {
      if (outG.get(i).action == ShipRoute.HATCH_UP && outG.get(i).x == 3 && outG.get(i).z == 2) upHatch = true;
      if (outG.get(i).action == ShipRoute.VAULT && outG.get(i - 1).x == 3 && outG.get(i - 1).z == 2 && outG.get(i - 1).y == 1) vaultFromUnderHatch = true;
    }
    ok(upHatch && !vaultFromUnderHatch, "leaving the gunner's seat: up through the hatch, never a climb past it");

    // a crew seat with a roof right above is still reachable horizontally (crew slide in), not for a standing paratrooper
    ok(ShipRoute.search(t, st, null, ShipRoute.seatGoal(c(3, 1, 1)), N, new ShipRouteOptions(true, 3, 3, true, true)) == null, "seat under the roof needs the crew's no-headroom rule");
    // side-door vehicle (truck): oak door in the side, one seat inside, 2-high interior; crew walk in through the door
    ShipCells tr = new ShipCells();
    for (int x = 0; x <= 4; x++) for (int z = 0; z <= 2; z++) { tr.put(x, 0, z, '#'); tr.put(x, 3, z, '#'); for (int y = 1; y <= 2; y++) if (x == 0 || x == 4 || z == 0 || z == 2) tr.put(x, y, z, '#'); }
    tr.put(2, 1, 2, 'D'); tr.put(2, 2, 2, 'D'); tr.put(1, 1, 1, 'S');
    var truck = ShipRoute.search(tr, ShipEntries.boardingPoints(tr, 0, CR), null, ShipRoute.seatGoal(c(1, 1, 1)), N, CR);
    ok(truck != null && truck.get(1).action == ShipRoute.STEP_UP && truck.get(1).opens && truck.get(1).z == 2, "truck: steps up into the side door, opening it");
    // a hatch over a 2-high interior: dropping 3 cells, the hatch is above the head -> still opened (forced)
    List<int[]> onHatch = new ArrayList<>(); onHatch.add(c(2, 4, 1));
    var deep = ShipRoute.search(tall, onHatch, null, ShipRoute.seatGoal(c(2, 1, 1)), N, CR);
    ok(deep != null && deep.get(deep.size() - 1).action == ShipRoute.HATCH_DOWN && deep.get(deep.size() - 1).opens, "deep hatch: 3-cell drop through the hatch, opened");
    boolean inside = false; for (int[] q : ShipEntries.boardingPoints(t, 1, CR)) if (q[0] >= 0 && q[0] <= 6 && q[2] >= 0 && q[2] <= 3) inside = true;
    ok(!inside, "stations are never on the hull (ground level given inside the hull)");
    // ---- door ledger (R7)
    HullDoors dl = new HullDoors(); long dk = ShipCells.key(2, 2, 1);
    dl.willPass("a", dk); dl.willPass("b", dk); dl.opening(dk, true);
    ok(!dl.passed("a", dk, false), "doors: one of two passed -> stays open");
    ok(!dl.passed("b", dk, true), "doors: last one still standing in it -> stays open");
    dl.willPass("b", dk);
    ok(dl.passed("b", dk, false), "doors: last one out, it was closed -> close");
    HullDoors d2 = new HullDoors(); d2.willPass("a", dk); d2.opening(dk, false);
    ok(!d2.passed("a", dk, false), "doors: it was open before -> left open");
    HullDoors d3 = new HullDoors(); d3.willPass("a", dk); d3.willPass("b", dk); d3.opening(dk, true);
    ok(!d3.passed("a", dk, false) && d3.exit("b", q -> false).contains(dk), "doors: the last pending one stops early -> close (R7)");
    HullDoors d5 = new HullDoors(); d5.willPass("a", dk); d5.opening(dk, true);
    ok(!d5.passed("a", dk, true), "doors: passed while standing in it -> stays open for now");
    ok(d5.exit("a", q -> false).contains(dk), "doors: that one sits down / ends -> the door is settled and closes (R7)");
    HullDoors d6 = new HullDoors(); d6.willPass("a", dk); d6.opening(dk, true); d6.passed("a", dk, true);
    ok(d6.sweep(q -> true).isEmpty() && d6.sweep(q -> false).contains(dk), "doors: the sweep closes it once nobody stands in it");
    HullDoors d4 = new HullDoors(); d4.willPass("a", dk); d4.opening(dk, true); d4.opening(dk, false);
    ok(d4.passed("a", dk, false), "doors: the first opener's 'was closed' counts");

    // ---- CREW-P1c item 1: iron hatches open for crew only (vanilla only)
    ok(HullDoorKind.code(false, true, false, true, true) == ShipCells.TRAPDOOR && HullDoorKind.code(true, true, false, true, true) == ShipCells.DOOR, "P1c: iron trapdoor / door is a hatch / door for crew");
    ok(HullDoorKind.code(false, true, false, true, false) == ShipCells.SOLID && HullDoorKind.code(true, true, false, true, false) == ShipCells.SOLID, "P1c: iron trapdoor / door is a wall for paratroopers");
    ok(HullDoorKind.code(false, true, true, false, false) == ShipCells.TRAPDOOR && HullDoorKind.code(false, true, true, false, true) == ShipCells.TRAPDOOR, "P1c: wooden hatch opens for both");
    ok(HullDoorKind.code(true, false, false, true, true) == ShipCells.SOLID && HullDoorKind.code(true, false, true, false, true) == ShipCells.SOLID, "P1c: other mods' doors stay walls (even 'wooden' / 'iron')");
    ok(HullDoorKind.code(false, true, false, false, true) == ShipCells.SOLID, "P1c: a vanilla trapdoor neither wooden nor iron stays a wall");
    // a 3-high hull (1-high interior) with an iron roof hatch: the crew get in through it, paratroopers find no way in
    ShipCells ir = new ShipCells(), ip = new ShipCells();
    for (int x = 0; x <= 4; x++) for (int z = 0; z <= 2; z++) for (int y = 0; y <= 2; y++) {
      boolean shell = y == 0 || y == 2 || x == 0 || x == 4 || z == 0 || z == 2;
      if (!shell) continue;
      boolean ih = x == 2 && y == 2 && z == 1;
      ir.put(x, y, z, ih ? HullDoorKind.code(false, true, false, true, true) : '#');
      ip.put(x, y, z, ih ? HullDoorKind.code(false, true, false, true, false) : '#');
    }
    ir.put(2, 1, 1, 'S'); ip.put(2, 1, 1, 'S');
    var ironIn = ShipRoute.search(ir, ShipEntries.boardingPoints(ir, 0, CR), null, ShipRoute.seatGoal(c(2, 1, 1)), N, CR);
    var ironPara = ShipRoute.search(ip, ShipEntries.boardingPoints(ip, 0, PA), null, ShipRoute.seatGoal(c(2, 1, 1)), N, PA);
    ok(ironIn != null && ironIn.get(ironIn.size() - 1).action == ShipRoute.HATCH_DOWN, "P1c: crew climb up and in through the iron hatch");
    ok(ironPara == null, "P1c: paratroopers: the iron hatch is a wall (no way in)");
    // ---- code review C1: what a walker holds, one at a time through a shared hatch (R3)
    // gun = [(3,0,4), (3,3,3)V^, (3,3,2), (3,1,2)Hv+open, (3,1,1)]; the hatch (3,2,2) is over the landing cell (3,1,2)
    long hK = ShipCells.key(3, 2, 2), landK = ShipCells.key(3, 1, 2), entryK = ShipCells.key(3, 3, 3);
    java.util.Map<Integer, long[]> gl = HullLocks.locks(t, gun, false);
    java.util.function.BiFunction<long[], Long, Boolean> has = (arr, k) -> { if (arr == null) return false; for (long x : arr) if (x == k) return true; return false; };
    ok(has.apply(gl.get(1), entryK), "C1 locks: the entry (first cell on the hull) is held getting in");
    ok(has.apply(gl.get(2), hK), "C1 locks: stepping onto the hatch already holds the hatch (nobody walks onto an open hatch)");
    ok(has.apply(gl.get(3), hK) && has.apply(gl.get(3), landK), "C1 locks: the hatch move holds the hatch and its landing cell");
    java.util.Set<Long> held = new java.util.HashSet<>(); for (long[] v : gl.values()) for (long x : v) held.add(x);
    java.util.Set<Long> r2 = HullLocks.release(held, gl, 2), r3 = HullLocks.release(held, gl, 3), r4 = HullLocks.release(held, gl, 4);
    ok(r2.contains(entryK) && !r2.contains(hK), "C1 release: on the hatch: the entry is let go, the hatch kept");
    ok(!r3.contains(hK) && !r3.contains(landK), "C1 release: on the landing cell: hatch and landing still held (until seated / moved on)");
    ok(r4.contains(hK) && r4.contains(landK), "C1 release: past the landing cell: all let go");
    // a second walker for the commander's seat beside the same landing cell waits on the roof, not on the hatch
    ShipCells sh = tank(3); sh.put(2, 2, 1, '#'); sh.put(2, 1, 1, '.'); sh.put(2, 1, 2, 'S');       // commander now beside the gunner's landing
    var g2 = ShipRoute.search(sh, st, null, ShipRoute.seatGoal(c(3, 1, 1)), N, CR);
    var c2 = ShipRoute.search(sh, st, null, ShipRoute.seatGoal(c(2, 1, 2)), N, CR);
    System.out.println("shared hatch: gunner " + show(g2) + " / commander " + show(c2));
    boolean shared = false, clash = false;
    if (g2 != null && c2 != null) {
      java.util.Map<Integer, long[]> lg = HullLocks.locks(sh, g2, false), lc = HullLocks.locks(sh, c2, false);
      int hg = -1, hc = -1;
      for (int i = 1; i < g2.size(); i++) if (g2.get(i).action == ShipRoute.HATCH_DOWN) hg = i;
      for (int i = 1; i < c2.size(); i++) if (c2.get(i).action == ShipRoute.HATCH_DOWN) hc = i;
      shared = hg > 0 && hc > 0 && g2.get(hg).x == c2.get(hc).x && g2.get(hg).z == c2.get(hc).z;
      // gunner holds his hatch step (on the landing cell); the commander's step onto the hatch wants a cell of it
      if (shared) for (long x : lc.get(hc - 1)) if (has.apply(lg.get(hg), x)) clash = true;
    }
    ok(shared && clash, "C1 shared hatch: the second one cannot step onto the hatch while the first is in its landing cell");
    // leaving through a hatch: the move up holds the hatch and the cell on top of it
    java.util.Map<Integer, long[]> ol = HullLocks.locks(t, out, true);
    ok(has.apply(ol.get(1), ShipCells.key(2, 2, 1)) && has.apply(ol.get(1), ShipCells.key(2, 3, 1)), "C1 leaving: the hatch move up holds the hatch and the cell on top");
    ok(!has.apply(ol.get(1), ShipCells.key(2, 1, 1)), "C1 leaving: no entry lock on the seat cell");
    // two going out through one door never wait in the same cell: each step holds the cell it goes to
    boolean cellsHeld = true; for (int k = 1; k < gun.size(); k++) if (!has.apply(gl.get(k), ShipCells.key(gun.get(k).x, gun.get(k).y, gun.get(k).z))) cellsHeld = false;
    ok(cellsHeld, "C1 locks: every step holds the cell the body goes to (no two people in one cell)");

    // ================= rules (acceptance 11 boundaries)
    ok(ParaRules.spawnCode(16, 0) == ParaRules.SPAWN_OK, "spawn 16 ok");
    ok(ParaRules.spawnCode(17, 0) == ParaRules.SPAWN_TOO_MANY, "spawn 17 refused");
    ok(ParaRules.spawnCode(0, 0) == ParaRules.SPAWN_BAD, "spawn 0 refused");
    ok(ParaRules.spawnCode(10, 54) == ParaRules.SPAWN_OK && ParaRules.spawnCode(11, 54) == ParaRules.SPAWN_FULL, "alive cap 64");
    ok(!ParaRules.worldLegTimedOut(599) && ParaRules.worldLegTimedOut(600), "world leg 30 s of still time");
    ok(!ParaRules.mayAdvance(1.0) && ParaRules.mayAdvance(1.6) && ParaRules.mayAdvance(Double.NaN), "carrier gap 1.5 (K7)");
    ok(ParaRules.inWorld(100, -40) && !ParaRules.inWorld(28_700_000, 12_000_000) && !ParaRules.inWorld(Double.NaN, 0), "inWorld rejects shipyard / NaN (K4)");
    ok(ParaRules.speedFor(ShipRoute.CLIMB_UP) < ParaRules.speedFor(ShipRoute.WALK), "climbing is slower");
    // code review 8.7 L1: the outside station's ground rule (a floor up on landing gear / a hovering hull counts up to 1.6)
    ok(ParaRules.stationGround(1.0, 0.0), "station: ground one block under the feet");
    ok(ParaRules.stationGround(1.15, 0.0), "station: hull floor 0.15 off the ground (taxi run)");
    ok(ParaRules.stationGround(1.6, 0.0) && !ParaRules.stationGround(1.61, 0.0), "station: 1.6 drop the limit");
    ok(!ParaRules.stationGround(3.0, 0.0), "station: 3 blocks up is no station");
    ok(ParaRules.stationGround(0.0, 0.5) && !ParaRules.stationGround(0.0, 0.7), "station: a 0.6 bump under the feet, not more");
    // user 11-18 (PA-3 revision 3): single file and the queue by order number
    ok(ParaRules.fileHold(1.9) && !ParaRules.fileHold(2.0) && !ParaRules.fileHold(5) && !ParaRules.fileHold(Double.NaN), "file: stand while the one ahead is within 2.0; none ahead -> walk");
    ok(ParaRules.countsStill(false, false, 0) && !ParaRules.countsStill(true, false, 0) && !ParaRules.countsStill(false, true, 0) && !ParaRules.countsStill(false, false, 2),
       "8.5 N4: world-leg clock counts only a free walk with the plane still (not the plane moving, not standing in file, not queued)");
    ok(ParaRules.QUEUE_STEP >= ParaRules.FILE_GAP, "file: queue points no closer than the file gap");
    ok(ParaRules.queuePlace(new long[]{}, 7) == 0, "queue: alone -> next in");
    ok(ParaRules.queuePlace(new long[]{3, 4, 5, 9}, 6) == 3, "queue: three sent before him");
    {   // one board command: six orders made in the same tick get places 0..5 (by tick they were all 0)
        long[] seqs = {11, 12, 13, 14, 15, 16};
        boolean distinct = true;
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (long me : seqs) {
            long[] others = java.util.Arrays.stream(seqs).filter(x -> x != me).toArray();
            if (!seen.add(ParaRules.queuePlace(others, me))) distinct = false;
        }
        ok(distinct && seen.size() == 6 && seen.contains(0) && seen.contains(5), "queue: one command's six orders get places 0..5");
    }
    ok(!ParaRules.stationGround(1.0, Double.NaN), "station: no ground found");

    System.out.println("PASS " + pass + " FAIL " + fail);
    System.exit(fail == 0 ? 0 : 1);
  }
}
'''

# (name, file, old, new): each must make some check fail
MUTATIONS = [
    ("n4-file-counts", "ParaRules.java", "return !planeMoving && !fileHold && queuePlace <= 0;", "return !planeMoving && queuePlace <= 0;"),
    ("n4-queue-counts", "ParaRules.java", "return !planeMoving && !fileHold && queuePlace <= 0;", "return !planeMoving && !fileHold;"),
    ("n4-k9-lost", "ParaRules.java", "return !planeMoving && !fileHold && queuePlace <= 0;", "return !fileHold && queuePlace <= 0;"),
    ("u1118-file-never-holds", "ParaRules.java", "return Double.isFinite(distToAhead) && distToAhead < FILE_GAP;", "return false;"),
    ("u1118-file-gap-small", "ParaRules.java", "public static final double FILE_GAP = 2.0;", "public static final double FILE_GAP = 1.0;"),
    ("u1118-queue-step-old", "ParaRules.java", "public static final double QUEUE_STEP = 2.0,", "public static final double QUEUE_STEP = 1.5,"),
    ("u1118-queue-ties-zero", "ParaRules.java", "for (long s : sentBefore) if (s < mine) q++;", "for (long s : sentBefore) if (s < mine - 100) q++;"),
    ("p1c-iron-for-everybody", "HullDoorKind.java", "return wooden || crew && iron;", "return wooden || iron;"),
    ("p1c-iron-never", "HullDoorKind.java", "return wooden || crew && iron;", "return wooden;"),
    ("p1c-other-mods-open", "HullDoorKind.java", "if (!vanilla) return false;", ""),
    ("c1-no-lock-before-hatch", "HullLocks.java", "if (k + 1 < r.size() && hatchMove(r.get(k + 1).action)) for (long d : doorCells(c, b, r.get(k + 1))) s.add(d);", ""),
    ("c1-no-cell-lock", "HullLocks.java", "            s.add(ShipCells.key(b.x, b.y, b.z));\n", ""),
    ("c1-release-early", "HullLocks.java", "if (e.getKey() >= here)", "if (e.getKey() > here)"),
    ("door-is-wall", "ShipCells.java", "return c == SOLID || c == HALF || c == SEAT;", "return c == SOLID || c == HALF || c == SEAT || c == DOOR;"),
    ("ladder-not-vertical", "ShipRoute.java", "relax(c, open, g, came, pos, k, gn, x, y + 1, z, CLIMB_UP, COST_CLIMB, false, goalCells);", ""),
    ("step-two-high", "ShipRoute.java", "for (int v = 2; v <= o.maxVault; v++)", "for (int v = 2; v <= Math.max(2, o.maxVault); v++)"),
    ("roof-walkable", "ShipRoute.java", "&& (o.exterior || c.roofed(x, y, z));", "&& (true || c.roofed(x, y, z));"),
    ("mid-ladder-walkable", "ShipRoute.java", "floorAt(c, o, x, y - 1, z) && (o.exterior", "(floorAt(c, o, x, y - 1, z) || c.climbable(x, y, z)) && (o.exterior"),
    ("entry-ignores-roof", "ShipCells.java", "            if (c == SOLID || c == HALF) return false;\n", ""),
    ("diagonal-moves", "ShipRoute.java", "{{1, 0}, {-1, 0}, {0, 1}, {0, -1}};", "{{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, -1}, {1, -1}, {-1, 1}};"),
    ("detour-edge-midpoints", "HullDetour.java", "double[][] corner = {{x0, z0}, {x1, z0}, {x1, z1}, {x0, z1}};",
     "double[][] corner = {{(x0 + x1) / 2, z0}, {x1, (z0 + z1) / 2}, {(x0 + x1) / 2, z1}, {x0, (z0 + z1) / 2}};"),
    ("slab-walkable", "ShipCells.java", "return c == SOLID || c == HALF || c == SEAT;", "return c == SOLID || c == SEAT;"),
    ("seat-walkable", "ShipCells.java", "return c == SOLID || c == HALF || c == SEAT;", "return c == SOLID || c == HALF;"),
    ("p1b-vault-4", "ShipRouteOptions.java", "CREW = new ShipRouteOptions(true, 3, 3, true, false);", "CREW = new ShipRouteOptions(true, 4, 3, true, false);"),
    ("p1b-drop-4", "ShipRouteOptions.java", "CREW = new ShipRouteOptions(true, 3, 3, true, false);", "CREW = new ShipRouteOptions(true, 3, 4, true, false);"),
    ("p1b-para-walks-roof", "ShipRouteOptions.java", "PARA = new ShipRouteOptions(false, 0, 0, false, true);", "PARA = new ShipRouteOptions(true, 0, 0, false, true);"),
    ("p1b-crew-seat-needs-headroom", "ShipRouteOptions.java", "CREW = new ShipRouteOptions(true, 3, 3, true, false);", "CREW = new ShipRouteOptions(true, 3, 3, true, true);"),
    ("p1b-vault-no-headroom", "ShipRoute.java", "if (clearNoHatch(c, x, z, y + 1, y + v + 1) && clearNoHatch", "if (clearNoHatch"),
    ("p1b-vault-past-hatch", "ShipRoute.java", "if (clearNoHatch(c, x, z, y + 1, y + v + 1) &&", "if (clearNoHatch(c, x, z, y + 2, y + v + 1) &&"),
    ("p1b-drop-through-hatch", "ShipRoute.java", "if (clearNoHatch(c, nx, nz, y - v + 1, y + 1) && enterable(c, o, nx, y - v, nz, goals))", "if (enterable(c, o, nx, y - v, nz, goals))"),
    ("p1b-hatch-not-opened", "ShipRoute.java", "relax(c, open, g, came, pos, k, gn, x, ty, z, HATCH_DOWN, y - ty, true, goalCells);", "relax(c, open, g, came, pos, k, gn, x, ty, z, HATCH_DOWN, y - ty, false, goalCells);"),
    ("p1b-no-hatch-up", "ShipRoute.java", "relax(c, open, g, came, pos, k, gn, x, ty, z, HATCH_UP, ty - y, true, goalCells);", ""),
    ("p1b-door-closes-at-once", "HullDoors.java", "if (!d.pending.isEmpty() || occupied) return false;", "if (occupied) return false;"),
    ("p1b-door-closes-open-door", "HullDoors.java", "return Boolean.TRUE.equals(d.wasClosed);", "return true;"),
    ("p1b-exit-keeps-door-open", "HullDoors.java", "if (e.getValue().pending.isEmpty() && settle(e.getKey(), e.getValue(), occupied != null && occupied.test(e.getKey()))) close.add(e.getKey());", ""),
    ("p1b-exit-ignores-passed-doors", "HullDoors.java", "            e.getValue().pending.remove(who);\n            // also", "            if (!e.getValue().pending.remove(who)) continue;\n            // also"),
    ("p1b-last-opener-wins", "HullDoors.java", "if (d.wasClosed == null) d.wasClosed = wasClosed;", "d.wasClosed = wasClosed;"),
    ("p1b-station-on-hull", "ShipEntries.java", "|| ShipRoute.floorAt(c, o, x, groundY - 1, z)) continue;", ") continue;"),
    ("no-node-budget", "ShipRoute.java", "if (++expanded > maxNodes) return null;", ""),
    ("trapdoor-not-opened", "ShipCells.java", "return a == DOOR || a == TRAPDOOR || b == DOOR || b == TRAPDOOR;", "return a == DOOR || b == DOOR;"),
    ("spawn-cap-off-by-one", "ParaRules.java", "if (n > SPAWN_MAX) return SPAWN_TOO_MANY;", "if (n > SPAWN_MAX + 1) return SPAWN_TOO_MANY;"),
    ("station-drop-1.1", "ParaRules.java", "STATION_DROP = 1.6;", "STATION_DROP = 1.1;"),
    ("station-drop-5", "ParaRules.java", "STATION_DROP = 1.6;", "STATION_DROP = 5.0;"),
    ("station-rise-any", "ParaRules.java", "&& -drop <= STATION_RISE;", ";"),
    ("detour-long-way", "HullDetour.java", "return length(p, fwd, t) <= length(p, back, t) ? fwd : back;", "return fwd;"),
    ("no-headroom-on-step", "ShipRoute.java", "if (c.passable(x, y + 2, z) && enterable(c, o, nx, y + 1, nz, goals))", "if (enterable(c, o, nx, y + 1, nz, goals))"),
]


def run(src_dir, label):
    out = tempfile.mkdtemp(prefix="para_")
    try:
        files = [os.path.join(src_dir, f) for f in REAL]
        h = os.path.join(out, "RouteChecks.java")
        with open(h, "w", encoding="utf-8") as f:
            f.write(HARNESS)
        env = dict(os.environ)
        env.pop("JAVA_TOOL_OPTIONS", None)
        c = subprocess.run(["javac", "-nowarn", "-encoding", "UTF-8", "-d", out] + files + [h], capture_output=True, text=True, env=env)
        if c.returncode != 0:
            return False, "COMPILE ERROR " + label + "\n" + c.stderr[-2000:]
        r = subprocess.run(["java", "-cp", out, "RouteChecks", HULL], capture_output=True, text=True, env=env)
        return r.returncode == 0, (r.stdout + r.stderr).strip()
    finally:
        shutil.rmtree(out, ignore_errors=True)


def mutated_copy(mut):
    name, fname, old, new = mut
    d = tempfile.mkdtemp(prefix="paramut_")
    for f in REAL:
        os.makedirs(os.path.join(d, os.path.dirname(f)), exist_ok=True)
        shutil.copy(os.path.join(PKG, f), os.path.join(d, f))
    p = os.path.join(d, next(f for f in REAL if os.path.basename(f) == fname))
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
    if "--mutate" in args or only:
        killed = 0
        muts = [m for m in MUTATIONS if not only or only in m[0]]
        for m in muts:
            d = mutated_copy(m)
            try:
                good, text = run(d, m[0])
            finally:
                shutil.rmtree(d, ignore_errors=True)
            status = "SURVIVED" if good else "KILLED"
            killed += 0 if good else 1
            print(f"{status} {m[0]}")
            if only:
                print("\n".join(l for l in text.splitlines() if l.startswith(("FAIL", "PASS", "COMPILE"))))
        print(f"MUTATIONS killed={killed}/{len(muts)}")
        sys.exit(0 if killed == len(muts) else 1)
    good, text = run(PKG, "working tree")
    print(text)
    sys.exit(0 if good else 1)


if __name__ == "__main__":
    main()
