"""Run the shipped thermal shaders on a real (headless) OpenGL context: far-range heat and the sea-surface marker.

Needs moderngl and an OpenGL 3.3 context (Windows desktop, or Linux under `xvfb-run -a`). Prints SKIP otherwise.
Reproduces the old pipeline (heat drawn over a copy of the scene depth with a polygon offset) to show that a hull
past ~700 blocks lost its heat, and checks the current pipeline keeps it.
"""
from __future__ import annotations

import math
import struct
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SH = ROOT / "src/main/resources/assets/radaraddon/shaders"
N = 64
NEAR, FAR = 0.05, 768.0  # vanilla: 12-chunk render distance * 4
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


def perspective(fov, aspect, n, f):
    t = 1 / math.tan(math.radians(fov) / 2)
    return [t / aspect, 0, 0, 0, 0, t, 0, 0, 0, 0, (f + n) / (n - f), -1, 0, 0, 2 * f * n / (n - f), 0]


def ortho(w, h):
    return [2 / w, 0, 0, 0, 0, 2 / h, 0, 0, 0, 0, -1, 0, -1, -1, 0, 1]


def quad(dist, tilt_deg, half, temp=142 / 255):
    """Quad centred on the view axis at distance dist, tilted about x (90 = edge-on)."""
    c, s = math.cos(math.radians(tilt_deg)), math.sin(math.radians(tilt_deg))
    pts = []
    for x, y in ((-1, -1), (1, -1), (1, 1), (-1, -1), (1, 1), (-1, 1)):
        py, pz = y * half * c, -dist + y * half * s
        pts += [x * half, py, pz, temp, temp, temp, 1.0, 0.5, 0.5]
    return struct.pack(f"{len(pts)}f", *pts)


def main() -> int:
    try:
        import moderngl
        ctx = moderngl.create_standalone_context(require=330)
    except Exception as e:  # no GL here
        print(f"SKIP thermal_far_range: no OpenGL 3.3 context ({e.__class__.__name__}); run under xvfb-run -a")
        return 0
    surf = ctx.program(vertex_shader=(SH / "core/thermal_surface.vsh").read_text(),
                       fragment_shader=(SH / "core/thermal_surface.fsh").read_text())
    flir = ctx.program(vertex_shader=(SH / "program/flir.vsh").read_text(),
                       fragment_shader=(SH / "program/flir.fsh").read_text())
    white = ctx.texture((1, 1), 4, b"\xff\xff\xff\xff")
    gray = ctx.texture((N, N), 4, b"\x60\x60\x60\xff" * N * N)

    def target():
        col = ctx.texture((N, N), 4)
        dep = ctx.depth_texture((N, N))
        dep.compare_func = ""
        return col, dep, ctx.framebuffer([col], dep)

    def set_uniform(prog, name, value):
        if name in prog:
            prog[name].value = value

    def draw_surface(fbo, data, plane=(0.0, 0.0, 0.0, 1.0)):
        fbo.use()
        set_uniform(surf, "ModelViewMat", tuple([1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1]))
        set_uniform(surf, "ProjMat", tuple(perspective(30, 1, NEAR, FAR)))
        set_uniform(surf, "WaterPlane", plane)
        set_uniform(surf, "Sampler0", 0)
        white.use(0)
        vbo = ctx.buffer(data)
        vao = ctx.vertex_array(surf, [(vbo, "3f 4f 2f", "Position", "Color", "UV0")])
        vao.render()

    def thermal(dist, tilt, old, plane=(0.0, 0.0, 0.0, 1.0), heat_on=True):
        half = dist * 0.1
        ctx.enable(moderngl.DEPTH_TEST)
        ctx.depth_func = "<="
        s_col, s_dep, s_fbo = target()
        s_fbo.clear(0, 0, 0, 1, depth=1.0)
        draw_surface(s_fbo, quad(dist, tilt, half))
        h_col, h_dep, h_fbo = target()
        h_fbo.clear(0, 0, 0, 0, depth=1.0)
        if old:  # previous pipeline: scene depth copied in (depth only), POLYGON_OFFSET_LAYERING (-1,-10)
            ctx.copy_framebuffer(ctx.framebuffer(depth_attachment=h_dep), ctx.framebuffer(depth_attachment=s_dep))
            ctx.polygon_offset = (-1.0, -10.0)
        if heat_on:
            draw_surface(h_fbo, quad(dist, tilt, half), plane)
        ctx.polygon_offset = (0.0, 0.0)
        ctx.disable(moderngl.DEPTH_TEST)
        o_col, _, o_fbo = target()
        o_fbo.use()
        gray.use(0)
        h_col.use(1)
        h_dep.use(2)
        s_dep.use(3)
        s_dep.use(4)
        for i, name in enumerate(("DiffuseSampler", "HeatSampler", "HeatDepth", "SceneDepth", "DhDepth")):
            set_uniform(flir, name, i)
        set_uniform(flir, "ProjMat", tuple(ortho(N, N)))
        set_uniform(flir, "OutSize", (float(N), float(N)))
        set_uniform(flir, "InSize", (float(N), float(N)))
        set_uniform(flir, "Tint", (1.0, 1.0, 1.0))  # program/flir.json default
        set_uniform(flir, "Polarity", 0.0)
        set_uniform(flir, "Time", 0.0)
        fs = ctx.buffer(struct.pack("8f", 0, 0, N, 0, N, N, 0, N))
        ctx.vertex_array(flir, [(fs, "2f", "Position")]).render(moderngl.TRIANGLE_FAN)
        raw = o_col.read()
        px = raw[((N // 2) * N + N // 2) * 4]
        heat_alpha = h_col.read()[((N // 2) * N + N // 2) * 4 + 3]
        return px, heat_alpha

    cold, _ = thermal(300, 0, old=False, heat_on=False)
    for dist, tilt in ((100, 0), (300, 0), (500, 0), (700, 0), (720, 0), (400, 75)):
        new, _ = thermal(dist, tilt, old=False)
        check(new - cold > 30, f"new pipeline keeps heat at {dist} blocks tilt {tilt}: {new} vs cold {cold}")
    old_near, _ = thermal(100, 0, old=True)
    check(old_near - cold > 30, f"old pipeline had heat close in: {old_near}")
    old_far, _ = thermal(720, 0, old=True)
    check(old_far - cold <= 30, f"old pipeline reproduces far-range loss at 720 blocks: {old_far} vs cold {cold}")
    old_grazing, _ = thermal(400, 75, old=True)
    print(f"info: old pipeline 400 blocks tilt 75 -> {old_grazing} (cold {cold}); new keeps heat")

    # Sea plane: everything at y < 0 in view space is "under water" -> marker alpha 0.375, shown as LOD sea, no heat.
    under, alpha = thermal(300, 0, old=False, plane=(0.0, 1.0, 0.0, 1000.0))
    check(under - cold > 30, "plane above nothing (all above water) keeps heat")
    under, alpha = thermal(300, 0, old=False, plane=(0.0, 1.0, 0.0, -1000.0))
    check(abs(alpha - 96) <= 2, f"submerged hull writes the water marker (alpha {alpha})")
    check(under - cold <= 30 and under < 80, f"submerged hull does not glow and reads as sea: {under}")
    print(f"{'PASS' if FAIL == 0 else 'FAIL'} thermal_far_range {PASS} passed, {FAIL} failed "
          f"({ctx.info['GL_RENDERER']})")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
