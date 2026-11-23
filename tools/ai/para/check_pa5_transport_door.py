#!/usr/bin/env python3
"""PA-5 item 2: run the real ParaDoors / ShipEntries / ShipRoute on the jar transport blueprint.

The blueprint's blocks are put into ShipCells the way HullSnapshot.code does (full collision '#', partial 'H',
troop seat 'S'; copycat / slope / stairs / slab shapes are partial unless a double slab or 8 layers). The flight
is toward +Z (nose), so aft is (0, -1). Passes when the jump door is OK and every troop seat is reached from it.
Usage: check_pa5_transport_door.py [blueprint.nbt]   (default: the jar's default-para-transport.nbt)
"""
from __future__ import annotations

import pathlib, subprocess, sys, tempfile

HERE = pathlib.Path(__file__).resolve().parent
ROOT = HERE.parents[2]
sys.path.insert(0, str(HERE))
import check_pa4_blueprint as c4  # noqa: E402

SRC = ROOT / "src/main/java/com/yourname/radaraddon"
JAVA = [SRC / "hullwalk" / n for n in ("ShipCells.java", "ShipEntries.java", "ShipEntry.java", "ShipRoute.java",
                                       "ShipRouteOptions.java", "ShipRouteStep.java")] + \
       [SRC / "para/ParaDoors.java", SRC / "para/ParaDoorPick.java"]
DEFAULT = ROOT / "src/main/resources/data/radaraddon/ai_schematics/default-para-transport.nbt"

PARTIAL = ("slab", "layer", "stairs", "slice", "byte", "slope", "prism", "panel", "step", "black_seat", "static_line_cable",
           "jump_light", "jet_rudder", "fence", "pane", "wall")


def code(name: str, props: dict) -> str:
    n = name.split(":")[1]
    if n == "troop_seat":
        return "S"
    if n.endswith("slab") and props.get("type") == "double":
        return "#"
    if n.endswith("layer") and props.get("layers") == "8":
        return "#"
    if any(p in n for p in PARTIAL):
        return "H"
    return "#"


HARNESS = r"""
import com.yourname.radaraddon.hullwalk.*;
import com.yourname.radaraddon.para.*;
import java.nio.file.*; import java.util.*;
public final class DoorCheck {
  public static void main(String[] a) throws Exception {
    ShipCells c = new ShipCells(); List<int[]> cables = new ArrayList<>(), seats = new ArrayList<>();
    for (String l : Files.readAllLines(Path.of(a[0]))) {
      String[] f = l.trim().split(" "); if (f.length < 4) continue;
      int x = Integer.parseInt(f[0]), y = Integer.parseInt(f[1]), z = Integer.parseInt(f[2]);
      c.put(x, y, z, f[3].charAt(0));
      if (f.length > 4 && f[4].equals("cable")) cables.add(new int[]{x, y, z});
      if (f[3].equals("S")) seats.add(new int[]{x, y, z});
    }
    System.out.println("entries " + ShipEntries.find(c).size());
    ParaDoorPick p = ParaDoors.pick(c, cables, 0, -1, 20000);
    System.out.println("pick " + p);
    if (!p.ok()) System.exit(2);
    List<int[]> from = new ArrayList<>(); from.add(p.door.station());
    int reached = 0;
    for (int[] s : seats) {
      List<ShipRouteStep> r = ShipRoute.search(c, from, null, ShipRoute.seatGoal(s), 20000, ShipRouteOptions.PARA);
      if (r != null && r.size() >= 3) reached++; else System.out.println("seat not reached " + Arrays.toString(s));
    }
    System.out.println("seats reached " + reached + "/" + seats.size());
    System.exit(reached == seats.size() && !seats.isEmpty() ? 0 : 3);
  }
}
"""


def main() -> int:
    path = pathlib.Path(sys.argv[1]) if len(sys.argv) > 1 else DEFAULT
    _, cells = c4.load(path)
    with tempfile.TemporaryDirectory() as td:
        t = pathlib.Path(td)
        lines = [f"{x} {y} {z} {code(n, p)}" + (" cable" if n == "radaraddon:static_line_cable" else "") for n, p, x, y, z, _ in cells]
        (t / "cells.txt").write_text("\n".join(lines))
        (t / "DoorCheck.java").write_text(HARNESS)
        (t / "Nullable.java").write_text("package org.jetbrains.annotations; public @interface Nullable {}")
        out = t / "out"; out.mkdir()
        r = subprocess.run(["javac", "--release", "17", "-nowarn", "-encoding", "UTF-8", "-d", str(out), str(t / "DoorCheck.java"),
                            str(t / "Nullable.java"), *map(str, JAVA)], capture_output=True, text=True)
        if r.returncode:
            print(r.stderr[:3000]); return 1
        r = subprocess.run(["java", "-cp", str(out), "DoorCheck", str(t / "cells.txt")], capture_output=True, text=True)
        print(r.stdout.strip(), r.stderr.strip()[:1000])
        print(("PASS " if r.returncode == 0 else "FAIL ") + path.name)
        return r.returncode


if __name__ == "__main__":
    sys.exit(main())
