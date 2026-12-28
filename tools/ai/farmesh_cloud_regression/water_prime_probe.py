#!/usr/bin/env python3
"""Read-only real-GL diagnosis of DH pixel-yield versus a nearer FarMesh water face.

Runs the unchanged Java-embedded PRIME shader plus far_cover.glsl into a real
depth attachment, then executes the full production far_mesh fragment shader.
The vertex fixture supplies a nearer water fragment; all world-column masks are
disabled to isolate the old pixel-yield mechanism from the new atlas.
No claim is made that a synthetic depth pattern identifies a user's jar/world.
"""
from pathlib import Path
import argparse
import ctypes as C
import hashlib
import json
import re
import subprocess

import numpy as np

from gl_harness import GL, depth_for
from mesh_probe import VERTEX


ROOT = Path(__file__).resolve().parents[3]
COMPOSITE = "src/main/java/com/yourname/radaraddon/dhground/client/DhGroundComposite.java"
COVER = "src/main/resources/assets/radaraddon/shaders/include/far_cover.glsl"
MESH = "src/main/resources/assets/radaraddon/shaders/core/far_mesh.fsh"
DEFAULT_BASELINE_REF = "df5ab3729173cb34676942138a212cd703271ef0"


def source(root, name, baseline, baseline_ref=DEFAULT_BASELINE_REF):
    if baseline:
        return subprocess.check_output(["git", "show", baseline_ref + ":" + name], cwd=root, text=True)
    return (root / name).read_text()


def native(gl, name, result, arguments):
    function = C.CFUNCTYPE(result, *arguments)(gl.egl.eglGetProcAddress(name.encode()))
    setattr(gl, name, function)


def programs(gl, sources):
    composite = sources[COMPOSITE]
    main = re.search(r'private static final String PRIME_MAIN = """(.*?)""";', composite, re.S).group(1)
    vertex_literal = re.search(r'(?:private )?static final String PRIME_VSH = ("(?:[^"\\]|\\.)*");', composite).group(1)
    prime_vertex = json.loads(vertex_literal)
    prime_fragment = "#version 150\n" + sources[COVER] + "\n" + main
    prime = gl.program(prime_vertex, prime_fragment, "actual Java PRIME_MAIN and far_cover")
    water_vertex = VERTEX.replace("#version 150", "#version 150\nuniform float ProbeWindowDepth;")
    water_vertex = water_vertex.replace("vec4(p * 2.0 - 1.0, 0.0, 1.0)",
                                        "vec4(p * 2.0 - 1.0, ProbeWindowDepth * 2.0 - 1.0, 1.0)")
    water = gl.program(water_vertex, sources[MESH], "actual FarMesh water fragment")
    return prime, water, hashlib.sha256(prime_fragment.encode()).hexdigest()


def bind(gl, program, textures, uniforms):
    gl.glUseProgram(program)
    for unit, (name, texture) in enumerate(textures.items()):
        gl.glActiveTexture(0x84C0 + unit)
        gl.glBindTexture(0x0DE1, texture)
        gl.uniform(program, name, unit)
    for name, value in uniforms.items():
        gl.uniform(program, name, value)


def draw_case(gl, prime, water, depths, *, up, water_distance, ground_yield, water_yield):
    h, w = depths.shape
    gl.glActiveTexture(0x84C0)
    framebuffer = C.c_uint()
    gl.glGenFramebuffers(1, C.byref(framebuffer))
    gl.glBindFramebuffer(0x8D40, framebuffer.value)
    color = gl.texture(np.zeros((h, w, 4), np.float32))
    gl.glFramebufferTexture2D(0x8D40, 0x8CE0, 0x0DE1, color, 0)
    attachment = (C.c_uint * 1)(0x8CE0)
    gl.glDrawBuffers(1, attachment)
    depth = C.c_uint()
    gl.glGenTextures(1, C.byref(depth))
    gl.glBindTexture(0x0DE1, depth.value)
    gl.glTexImage2D(0x0DE1, 0, 0x8CAC, w, h, 0, 0x1902, 0x1406, None)  # DEPTH_COMPONENT32F
    for parameter in (0x2800, 0x2801):
        gl.glTexParameteri(0x0DE1, parameter, 0x2600)
    gl.glFramebufferTexture2D(0x8D40, 0x8D00, 0x0DE1, depth.value, 0)
    if gl.glCheckFramebufferStatus(0x8D40) != 0x8CD5:
        raise AssertionError("Incomplete depth-prime fixture FBO")
    gl.glViewport(0, 0, w, h)
    gl.glClearDepth(1.)
    gl.glClearColor(0., 0., 0., 0.)
    gl.glDepthMask(1)
    gl.glColorMask(1, 1, 1, 1)
    gl.glClear(0x0100 | 0x4000)
    gl.glEnable(0x0B71)
    gl.glDepthFunc(0x0201)  # GL_LESS, exactly as DhGroundComposite.prime
    gl.glColorMask(0, 0, 0, 0)

    mc = gl.texture(np.ones((h, w), np.float32))
    dh = gl.texture(depths)
    prime_uniforms = {
        "FarScene": (.05, 1024., 1., 100000.), "FarBias": (1.5, .002, 0., .002),
        "FarProj": (1., 1., 1., 100000.), "FarYield": (1., 0., 0., 0.), "FarEmptyGap": 0.,
    }
    for is_water, yield_flag in ((False, ground_yield), (True, water_yield)):
        if yield_flag is None:
            continue
        bind(gl, prime, {"Mc": mc, "Dh": dh},
             {**prime_uniforms, "FarUp": (*up, .5 if is_water else 0.), "FarDhYield": float(yield_flag)})
        gl.glDrawArrays(0x0004, 0, 3)
    gl.glFinish()
    primed = np.empty((h, w), np.float32)
    gl.glReadPixels(0, 0, w, h, 0x1902, 0x1406, primed.ctypes.data)

    # The fragment shader is unmodified, and its existing owner diagnostic is
    # after every fragment ownership test. Disable only the new spatial masks.
    flat = gl.texture(np.ones((2, 2, 4), np.float32))
    dark = gl.texture(np.zeros((2, 2, 4), np.float32))
    integer = gl.texture_int(np.zeros((2, 1, 4), np.int32))[1]
    textures = {"Sampler0": flat, "Sampler1": dark, "Sampler2": flat,
                "DhDepth": dh, "McDepth": mc, "MacroMap": flat, "FarDhCoverage": integer}
    uniforms = {
        "ProbeXZ": (0., 0.), "ProbeWater": 1., "ProbeWindowDepth": float(depth_for(water_distance, 1., 100000.)),
        "FarPass": 2., "FarWaterDiag": 6., "FarNearOrigin": (0., 0., 0.),
        "FarVanillaSquare": (0., 0., 0., 0.), "FarDh": (0., 0., 0., 0.), "FarDhCoverageLevels": 0,
    }
    gl.glColorMask(1, 1, 1, 1)
    gl.glDepthFunc(0x0203)  # GL_LEQUAL for actual mesh, as production
    bind(gl, water, textures, uniforms)
    gl.glDrawArrays(0x0004, 0, 3)
    gl.glFinish()
    rgba = np.empty((h, w, 4), np.float32)
    gl.glReadBuffer(0x8CE0)
    gl.glReadPixels(0, 0, w, h, 0x1908, 0x1406, rgba.ctypes.data)
    gl.glDisable(0x0B71)
    error = gl.glGetError()
    if error:
        raise AssertionError(f"GL error 0x{error:x}")
    return primed, rgba


def execute(root, baseline, baseline_ref=DEFAULT_BASELINE_REF):
    sources = {name: source(root, name, baseline, baseline_ref) for name in (COMPOSITE, COVER, MESH)}
    gl = GL()
    native(gl, "glEnable", None, [C.c_uint])
    native(gl, "glDepthFunc", None, [C.c_uint])
    native(gl, "glDepthMask", None, [C.c_ubyte])
    native(gl, "glColorMask", None, [C.c_ubyte] * 4)
    native(gl, "glClearDepth", None, [C.c_double])
    prime, water, prime_sha = programs(gl, sources)

    sky = np.ones((9, 9), np.float32)
    dense_wall = np.full_like(sky, depth_for(1000., 1., 100000.))
    sparse_wall = sky.copy()
    sparse_wall[:, 4] = dense_wall[:, 4]
    isolated = sky.copy()
    isolated[2, 4] = dense_wall[2, 4]
    seabed = sky.copy()
    seabed[2:7, 2:7] = depth_for(1064., 1., 100000.)
    cases = [
        ("all_sky_water_control", sky, (0., 1., 0.), 500., 1, 1, (2, 4), 1.),
        ("continuous_vertical_DH_wall_control", dense_wall, (0., 1., 0.), 500., 1, 1, (2, 4), 1.),
        ("sparse_vertical_DH_wall_yield_on", sparse_wall, (0., 1., 0.), 500., 1, 1, (2, 4), 0.),
        ("sparse_vertical_DH_wall_yield_off_control", sparse_wall, (0., 1., 0.), 500., 0, 0, (2, 4), 1.),
        ("isolated_DH_depth_yield_on", isolated, (0., 1., 0.), 500., 1, 1, (2, 4), 0.),
        ("horizontal_DH_seabed_yield_on", seabed, (0., 0., 1.), 1000., 1, 1, (4, 4), 0.),
        ("horizontal_DH_seabed_yield_off_control", seabed, (0., 0., 1.), 1000., 0, 0, (4, 4), 1.),
        ("disabling_only_water_yield_retains_ground_zero", seabed, (0., 0., 1.), 1000., 1, 0, (4, 4), 0.),
    ]
    measurements = []
    for name, depth, up, distance, gy, wy, point, expected_alpha in cases:
        primed, rgba = draw_case(gl, prime, water, depth, up=up, water_distance=distance,
                                ground_yield=gy, water_yield=wy)
        alpha = float(rgba[point][3])
        measurements.append({"name": name, "observed_as_predicted": alpha == expected_alpha,
                             "probe_depth_before_water": float(primed[point]), "water_alpha": alpha,
                             "zero_primed_pixels": int(np.count_nonzero(primed == 0.)),
                             "finite": bool(np.isfinite(primed).all() and np.isfinite(rgba).all())})
    report = {
        "kind": "read_only_DH_pixel_yield_water_hole_diagnosis", "baseline_snapshot": baseline,
        "scope": "actual_prime_depth_writes_then_actual_far_mesh_fragment_with_spatial_masks_disabled",
        "renderer": gl.renderer, "version": gl.version, "measurements": measurements,
        "all_predictions_observed": all(m["observed_as_predicted"] and m["finite"] for m in measurements),
        "source_sha256": {name: hashlib.sha256(text.encode()).hexdigest() for name, text in sources.items()},
        "assembled_prime_shader_sha256": prime_sha,
    }
    if baseline:
        report["baseline_ref"] = baseline_ref
        report["baseline_commit"] = subprocess.check_output(["git", "rev-parse", baseline_ref + "^{commit}"], cwd=root, text=True).strip()
    return report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=ROOT)
    parser.add_argument("--baseline", action="store_true", help="Read the pinned baseline revision, without checking out or editing files")
    parser.add_argument("--baseline-ref", default=DEFAULT_BASELINE_REF,
                        help="Exact git revision for the baseline; defaults to original df5ab3729, never silently falls back")
    parser.add_argument("--report", type=Path)
    args = parser.parse_args()
    report = execute(args.root, args.baseline, args.baseline_ref)
    text = json.dumps(report, indent=2)
    if args.report:
        args.report.write_text(text + "\n")
    print(text)
    return 0 if report["all_predictions_observed"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
