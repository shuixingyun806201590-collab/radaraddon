"""PA-0 S7 (docs/ai/tasks/2026-11-17-para-p0-spike.md, acceptance 3): tests of the exit-finder prototype ShipExitFinder.java.

Runs on the real hull snapshot dumped in the container (hull-ground.txt: tail door open, oak side door, head-height window,
floor hole, ladder up through a roof hatch, wing) and on synthetic hulls for the review F7 negatives (cockpit gap out of line
reach, open roof). Prototype only (tools/), not game code.
"""
import os
import shutil
import subprocess
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))

HARNESS = r'''
import java.nio.file.*;
import java.util.*;

public class ExitChecks {
  static int pass, fail;
  static void ok(boolean c, String m){ if(c) pass++; else { fail++; System.out.println("FAIL " + m); } }
  static ShipExitFinder load(String f) throws Exception {
    ShipExitFinder s = new ShipExitFinder();
    for (String line : Files.readAllLines(Path.of(f))) { String[] p = line.trim().split(" "); if (p.length == 4) s.put(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]), p[3].charAt(0)); }
    return s;
  }
  static ShipExitFinder box(int lx, int lz, boolean roof) {
    ShipExitFinder s = new ShipExitFinder();
    for (int x = 0; x < lx; x++) for (int z = 0; z < lz; z++) {
      s.put(x, 0, z, '#');
      if (roof) s.put(x, 4, z, '#');
      for (int y = 1; y <= 3; y++) if (x == 0 || x == lx - 1 || z == 0 || z == lz - 1) s.put(x, y, z, '#');
    }
    return s;
  }
  static void hole(ShipExitFinder s, int x, int y, int z){ s.cells.remove(ShipExitFinder.key(x, y, z)); }
  static boolean has(List<ShipExitFinder.Exit> es, int x, int y, int z){ for (var e : es) if (e.x()==x && e.y()==y && e.z()==z) return true; return false; }

  public static void main(String[] a) throws Exception {
    List<double[]> cable = List.of(new double[]{6.5, 3.5, 2.5});
    // ---- the real hull from the container (para-ground run)
    ShipExitFinder h = load(a[0]);
    var ex = h.exits(cable, 4.5);
    System.out.println("real hull candidates:");
    for (var e : ex) System.out.printf("  (%d,%d,%d) out(%d,%d) toAnchor=%.2f usable=%b%n", e.x(), e.y(), e.z(), e.dx(), e.dz(), e.toAnchor(), e.usable());
    ok(has(ex, 8, 1, 2), "tail door cell (8,1,2) is an exit");
    ok(has(ex, 4, 1, 4), "side door cell (4,1,4) is an exit");
    ok(!has(ex, 2, 1, 1) && !has(ex, 2, 2, 1), "head-height window at (2,2,0) is not an exit");
    ok(!has(ex, 5, 1, 2) && !has(ex, 7, 1, 2) && !has(ex, 6, 1, 1) && !has(ex, 6, 1, 3), "floor hole (bomb bay) at (6,0,2) is not an exit");
    boolean roofTop = false; for (var e : ex) if (e.y() >= 5) roofTop = true;
    ok(!roofTop, "roof top (above the hatch) is never an exit");
    var door = h.jumpDoor(cable, 4.5);
    ok(door != null && door.x() == 8 && door.z() == 2, "jump door = the tail door, nearest to the static line");
    ok(h.jumpDoor(List.of(new double[]{1.5, 3.5, 2.5}), 4.5) == null || h.jumpDoor(List.of(new double[]{1.5, 3.5, 2.5}), 4.5).toAnchor() <= 4.5,
       "anchor at the nose: any door returned is within the line length");
    // ---- synthetic: cockpit gap at the nose (feet level) far from the cable -> candidate but not usable
    ShipExitFinder c = box(12, 5, true);
    hole(c, 0, 1, 2); hole(c, 0, 2, 2);          // cockpit gap in the nose wall
    hole(c, 11, 1, 2); hole(c, 11, 2, 2);        // tail door
    var ce = c.exits(List.of(new double[]{9.5, 3.5, 2.5}), 4.5);
    ok(has(ce, 0, 1, 2), "cockpit gap is a geometric candidate");
    boolean gapUsable = false; for (var e : ce) if (e.x()==0 && e.usable()) gapUsable = true;
    ok(!gapUsable, "cockpit gap 9 m from the static line is not usable (line length 4.5)");
    var cd = c.jumpDoor(List.of(new double[]{9.5, 3.5, 2.5}), 4.5);
    ok(cd != null && cd.x() == 11, "the tail door (in reach) is the jump door, not the cockpit gap");
    // ---- synthetic: open roof (no roof) -> the open top is never an exit; a wall door with a lintel still works
    ShipExitFinder o = box(8, 5, false);
    hole(o, 7, 1, 2); hole(o, 7, 2, 2);
    var oe = o.exits(List.of(new double[]{5.5, 3.5, 2.5}), 4.5);
    boolean top = false; for (var e : oe) if (e.y() >= 3) top = true;
    ok(!top, "open-roof hull: the open top is never an exit");
    var od = o.jumpDoor(List.of(new double[]{5.5, 3.5, 2.5}), 4.5);
    ok(od != null && od.x() == 7 && od.z() == 2, "open-roof hull: the side door with a lintel is still the jump door");
    // ---- synthetic: no static line anchors -> no jump door
    ok(h.jumpDoor(List.of(), 4.5) == null, "no static line -> no jump door (do not jump, tell the player)");
    // ---- synthetic: a door blocked by a solid block outside at foot level -> not an exit
    ShipExitFinder b = box(8, 5, true);
    hole(b, 7, 1, 2); hole(b, 7, 2, 2); b.put(8, 1, 2, '#');
    ok(b.exits(List.of(new double[]{5.5, 3.5, 2.5}), 4.5).isEmpty(), "door blocked outside at foot level is not an exit");
    System.out.println("RESULT pass=" + pass + " fail=" + fail);
    System.exit(fail == 0 ? 0 : 1);
  }
}
'''


def main():
    out = tempfile.mkdtemp(prefix="paraexit_")
    try:
        h = os.path.join(out, "ExitChecks.java")
        with open(h, "w", encoding="utf-8") as f:
            f.write(HARNESS)
        c = subprocess.run(["javac", "-nowarn", "-d", out, os.path.join(HERE, "ShipExitFinder.java"), h], capture_output=True, text=True)
        if c.returncode != 0:
            print("COMPILE ERROR\n" + c.stderr[-3000:])
            sys.exit(1)
        r = subprocess.run(["java", "-cp", out, "ExitChecks", os.path.join(HERE, "hull-ground.txt")], capture_output=True, text=True)
        print(r.stdout.strip())
        sys.exit(r.returncode)
    finally:
        shutil.rmtree(out, ignore_errors=True)


if __name__ == "__main__":
    main()
