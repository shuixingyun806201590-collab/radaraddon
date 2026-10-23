#!/usr/bin/env python3
"""Create propagateNewSource loop guard (user 10-23: ghost / stuck rotation on world and ship Create parts).

Compiles the real KineticPropagatorGuard + ShipYardCaptureGuard and replays propagation walks with Mixin's semantics:
the RETURN injector (exitNewSource) runs only when the HEAD injector did not cancel. The old version pushed a "not
pushed" flag on every cancel; nobody ever popped it, so every later exit in the same tick was off by one and finished
blocks stayed on the walk, after which Create's legitimate re-entry of a block was cancelled as a loop. The old logic is
replayed in Python as the positive control.
"""
import pathlib
import shutil
import subprocess
import sys
import tempfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
FAILS = []


def check(ok, name):
    print(("PASS " if ok else "FAIL ") + name)
    if not ok:
        FAILS.append(name)


HARNESS = r"""
package com.yourname.radaraddon.compat.create;
public class GuardHarness {
  // Mixin semantics: exit only if enter returned true.
  static boolean call(Object be){ boolean ok=KineticPropagatorGuard.enterNewSource(be); return ok; }
  public static void main(String[] a){
    Object A=new Object(),B=new Object(),C=new Object(),D=new Object();
    // A -> B -> C -> A (real loop: A in walk, not top) is cancelled
    boolean x1=call(A), x2=call(B), x3=call(C), loop=call(A);
    System.out.println("LOOP_CANCELLED "+(!loop));
    KineticPropagatorGuard.exitNewSource(C); KineticPropagatorGuard.exitNewSource(B); KineticPropagatorGuard.exitNewSource(A);
    System.out.println("DEPTH_AFTER "+KineticPropagatorGuard.depth());
    // later in the same tick: D -> A -> (A again: legit re-entry, top==A) must pass
    boolean d=call(D), a2=call(A), again=call(A);
    System.out.println("REENTRY_OK "+(d&&a2&&again));
    KineticPropagatorGuard.exitNewSource(A); KineticPropagatorGuard.exitNewSource(A); KineticPropagatorGuard.exitNewSource(D);
    // B reached from a fresh walk must not be treated as a loop
    boolean b2=call(B); KineticPropagatorGuard.exitNewSource(B);
    System.out.println("FRESH_OK "+b2);
    System.out.println("DEPTH_END "+KineticPropagatorGuard.depth());
    // capture: everything cancelled, nothing left behind
    com.yourname.radaraddon.shipyard.ShipYardCaptureGuard.begin();
    boolean cap=call(C);
    com.yourname.radaraddon.shipyard.ShipYardCaptureGuard.end();
    System.out.println("CAPTURE_CANCELLED "+(!cap)+" DEPTH_CAP "+KineticPropagatorGuard.depth());
  }
}
"""


def old_replay():
    walk, pushed = [], []

    def enter(be):
        if be in walk and walk[-1] is not be:
            pushed.append(False)
            return False
        walk.append(be); pushed.append(True)
        return True

    def exit_(be):
        did = bool(pushed) and pushed.pop()
        if did and walk and walk[-1] is be:
            walk.pop()

    A, B, C, D = object(), object(), object(), object()
    enter(A); enter(B); enter(C); enter(A)  # cancelled: no exit (Mixin)
    exit_(C); exit_(B); exit_(A)
    stuck = len(walk)
    ok = enter(D) and enter(A) and enter(A)
    return stuck, ok


def main():
    stuck, ok = old_replay()
    print(f"old guard: {stuck} block(s) left on the walk; later legit re-entry passed={ok}")
    check(stuck > 0, "positive control: the old flag stack leaves finished blocks on the walk after one cancelled loop")
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        check(False, "javac/java available")
        return 1
    with tempfile.TemporaryDirectory() as tmp:
        src, out = pathlib.Path(tmp) / "src", pathlib.Path(tmp) / "out"
        (src / "com/yourname/radaraddon/compat/create").mkdir(parents=True)
        (src / "com/yourname/radaraddon/shipyard").mkdir(parents=True)
        shutil.copy2(SRC / "compat/create/KineticPropagatorGuard.java", src / "com/yourname/radaraddon/compat/create/")
        shutil.copy2(SRC / "shipyard/ShipYardCaptureGuard.java", src / "com/yourname/radaraddon/shipyard/")
        (src / "com/yourname/radaraddon/compat/create/GuardHarness.java").write_text(HARNESS, encoding="utf-8")
        r = subprocess.run([javac, "-encoding", "UTF-8", "-d", str(out), *map(str, src.rglob("*.java"))], capture_output=True, text=True)
        check(r.returncode == 0, "real guard compiles on its own" + ("" if r.returncode == 0 else ": " + r.stderr[-1200:]))
        if r.returncode:
            return 1
        txt = subprocess.run([java, "-cp", str(out), "com.yourname.radaraddon.compat.create.GuardHarness"], capture_output=True, text=True).stdout
        print(txt)
    check("LOOP_CANCELLED true" in txt, "a real A->B->C->A loop is still cancelled")
    check("DEPTH_AFTER 0" in txt, "after the loop is cancelled and the walk unwinds, nothing is left on the walk")
    check("REENTRY_OK true" in txt, "Create's legitimate re-entry of the same block passes later in the same tick")
    check("FRESH_OK true" in txt and "DEPTH_END 0" in txt, "a block from an earlier walk is not mistaken for a loop")
    check("CAPTURE_CANCELLED true DEPTH_CAP 0" in txt, "during shipyard capture every propagation is cancelled and leaves nothing")
    g = (SRC / "compat/create/KineticPropagatorGuard.java").read_text(encoding="utf-8")
    check("PUSHED" not in g, "no separate flag stack that a cancelled call can unbalance")
    gm = (SRC / "mixin/create/MixinKineticGhostPower.java").read_text(encoding="utf-8")
    br = (SRC / "compat/create/CreateKineticMixinBridge.java").read_text(encoding="utf-8")
    check("Math.floorMod(level.getGameTime() + self.getBlockPos().hashCode(), 8) != 0" in gm and "GHOST_PERIOD = 8" in br
          and "Math.floorMod(at.getGameTime() + self.getBlockPos().hashCode(), GHOST_PERIOD) != 0" in br,
          "ghost-power check staggers in the mixin with the bridge's period (no per-tick reflection for every world block)")
    rd = (SRC / "compat/create/CreateKineticRedeploy.java").read_text(encoding="utf-8")
    check("SCHEMATIC_PASTE.get()[0]++;" in rd and "if (--d[0] <= 0) SCHEMATIC_PASTE.remove();" in rd and "return SCHEMATIC_PASTE.get()[0] > 0;" in rd,
          "ship paste flag counts depth: a nested deploy cannot end the outer paste early")
    return 1 if FAILS else 0


if __name__ == "__main__":
    rc = main()
    print(("FAILED: " + "; ".join(FAILS)) if FAILS else "ALL PASS")
    sys.exit(rc)
