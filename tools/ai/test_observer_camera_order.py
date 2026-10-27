"""OBS-06 structural guard: the live observer's vehicle camera is solved inside ViewportEvent.ComputeCameraAngles.

User 10-27: "观战视角VS机体如果速度太快的话 视角看飞机就会来回抽搐卡顿". VS moves every ship's render transform to this frame's
partial tick at the head of GameRenderer.render (VS MixinGameRenderer.preRender -> updateRenderTransforms(tickDelta)); Forge fires
RenderTickEvent START before GameRenderer.render, and ComputeCameraAngles inside renderLevel after it. Solved at START, the camera
framed last frame's hull while the hull was drawn at this frame's: off by speed x frame time, which changes every frame.

This is a call-site check, not a behaviour test: the ordering against VS only exists in the game (runtime NOT_RUN).
The numeric part models the effect: a hull at 120 m/s, frames with real-world jitter; the old (stale) framing moves the hull on
screen by metres from frame to frame, the new one by zero.
"""
from pathlib import Path
import random
import re
import sys

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon/client/observer/ObserverController.java"
FAILS = []


def check(ok, name):
    print(("PASS " if ok else "FAIL ") + name)
    if not ok:
        FAILS.append(name)


def body(source, signature):
    start = source.index(signature)
    brace = source.index("{", start)
    depth, i = 0, brace
    while True:
        if source[i] == "{":
            depth += 1
        elif source[i] == "}":
            depth -= 1
            if depth == 0:
                return source[brace:i + 1]
        i += 1


def main():
    src = SRC.read_text(encoding="utf-8")
    render_tick = body(src, "public static void frame(TickEvent.RenderTickEvent event)")
    camera = body(src, "public static void camera(ViewportEvent.ComputeCameraAngles event)")
    vehicle = body(src, "private static void vehicleFrame()")
    check("ObserverRig.solve(" in vehicle and "VsPhysics.pointToWorld(ship, bounds.getCenter(), true)" in vehicle,
          "vehicle camera (rig solve on the ship's render transform) lives in vehicleFrame")
    check("vehicleFrame()" in camera and camera.index("vehicleFrame()") < camera.index("event.setYaw(yaw)"),
          "ComputeCameraAngles solves the vehicle camera before applying it (after VS updated this frame's transforms)")
    check("vehicleFrame" not in render_tick and "ObserverRig.solve" not in render_tick and "pointToWorld" not in render_tick,
          "RenderTickEvent START no longer reads ship transforms (they are last frame's there)")
    check("weaponFrame(event.renderTickTime)" in render_tick, "weapon view (entity partial positions) still solved at render-tick start")
    check(len(re.findall(r"\bObserverRig\.solve\(", src)) == 1, "one vehicle solve per frame")

    # Model: hull at x = v t; VS render pose = x(frame time). Old: camera placed from the previous frame's pose.
    rnd = random.Random(7)
    v, t, prev = 120.0, 0.0, None
    old_offsets, new_offsets = [], []
    for _ in range(600):
        t += 1 / 60 * (0.6 + 0.8 * rnd.random())   # 60 FPS with +-40 % frame-time jitter
        hull = v * t
        if prev is not None:
            old_offsets.append(hull - prev)          # hull drawn here, camera framed at last frame's pose
            new_offsets.append(hull - hull)
        prev = hull
    swing = lambda xs: max(xs) - min(xs)
    print(f"hull on-screen offset swing: old {swing(old_offsets):.2f} m, new {swing(new_offsets):.2f} m")
    check(swing(old_offsets) > 1.0 and swing(new_offsets) == 0, "model: stale framing makes the hull jump >1 m between frames at 120 m/s; same-frame framing does not")
    return 1 if FAILS else 0


if __name__ == "__main__":
    rc = main()
    print(("FAILED: " + "; ".join(FAILS)) if FAILS else "ALL PASS")
    sys.exit(rc)
