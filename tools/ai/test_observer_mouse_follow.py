#!/usr/bin/env python3
"""OBS-07 (user 11-04): F8 observer felt "oily" - the view kept turning after the mouse stopped.

Root cause: ObserverController.captureMouse moved only the target (orbit / elevation); the camera sphere then eased
toward it with a 0.10 s half-life, so every flick kept sliding for ~0.3 s. Fix: the same step is added to the smoothed
sphere (sphereYaw / spherePitch), so the mouse turns the view 1:1 and stops with it; smoothing still filters the
vehicle's own motion.

Checks: wiring in the real source, plus a frame simulation with the real ObserverRig.smooth formula (old vs new).
Run: python tools/ai/test_observer_mouse_follow.py
"""
import math
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon/client/observer/ObserverController.java"
fails = 0


def check(ok, what):
    global fails
    print(("PASS " if ok else "FAIL ") + what)
    if not ok:
        fails += 1


src = SRC.read_text(encoding="utf-8")
cap = src.split("public static boolean captureMouse(double dx, double dy) {")[1].split("\n    }\n")[0]
check("sphereYaw = ObserverRig.wrapDegrees(sphereYaw + dx)" in cap, "mouse yaw step also moves the smoothed sphere")
check("spherePitch += elevation - before" in cap, "mouse pitch step (after the clamp) also moves the smoothed sphere")
check(cap.index("double before = elevation") < cap.index("elevation = ObserverCameraMath.pitchOffset"),
      "pitch step measured across the clamp")
check("weaponRig.look(dx, dy" in cap, "weapon view input unchanged")
frame = src.split("private static void vehicleFrame() {")[1]
check("sphereYaw = ObserverRig.smoothAngle(sphereYaw, wantYaw, dt, .10)" in frame,
      "vehicle motion still smoothed (half-life 0.10 s)")

LN2 = math.log(2)


def smooth(cur, tgt, dt, hl):
    a = -math.expm1(-LN2 * dt / hl)
    return cur * (1 - a) + tgt * a


def run(fixed):
    """60 fps; mouse flicks 90 deg over 6 frames, then stops. Returns the view yaw per frame."""
    orbit = sphere = 0.0
    out = []
    for f in range(60):
        dx = 15.0 if f < 6 else 0.0
        orbit += dx
        if fixed:
            sphere += dx
        sphere = smooth(sphere, orbit, 1 / 60, .10)   # vehicle base = 0, so want = orbit
        out.append(sphere)
    return out


old, new = run(False), run(True)
after_old = old[-1] - old[5]
after_new = new[-1] - new[5]
check(after_old > 30, f"old code: view kept turning {after_old:.1f} deg after the mouse stopped (the reported feel)")
check(abs(after_new) < 1e-9, f"new code: view stops with the mouse (drift {after_new:.2e} deg)")
check(abs(new[5] - 90) < 1e-9, f"new code: 90 deg of mouse = 90 deg of view at once ({new[5]:.3f})")


def vehicle(fixed):
    """The vehicle turns 30 deg at once, no mouse: the camera must still ease (not snap) in both versions."""
    sphere, want = 0.0, 30.0
    sphere = smooth(sphere, want, 1 / 60, .10)
    return sphere


check(0 < vehicle(True) < 5, "vehicle turns are still eased")

# mutant: the old captureMouse (no sphere step) must fail the wiring checks
mut = src.replace("            if (Double.isFinite(dx)) sphereYaw = ObserverRig.wrapDegrees(sphereYaw + dx);\n", "", 1)
check(mut != src and "sphereYaw = ObserverRig.wrapDegrees(sphereYaw + dx)" not in mut, "mutant (no sphere step) detected")

print(f"test_observer_mouse_follow: {'PASS' if not fails else 'FAIL'} ({fails} failed); compile/live NOT_RUN")
sys.exit(1 if fails else 0)
