#!/usr/bin/env python3
"""Reproduce the rejected cloud-classification experiment on native OpenGL.

The pinned previous compositor is the image and timing baseline. RG32F summaries
are produced by the actual classifier into real FBOs, never substituted by a CPU
certificate. CPU classification and logical-call witnesses provide independent
checks. Optional bracketed software timings include BOTH candidate passes; they
do not predict Minecraft FPS or user-GPU performance.
"""
from __future__ import annotations

import argparse
import ctypes as C
import hashlib
import json
from pathlib import Path
import re
import statistics
import time

import numpy as np

from cloud_composite_probe import half_colour
from gl_harness import GL, depth_for, perspective, read_shader

ROOT = Path(__file__).resolve().parents[3]
UNITS = {"SceneDepth": 0, "FarDepth": 1, "Cloud": 2, "Metadata": 3,
         "Noise": 4, "Shape": 5, "DhDepth": 6, "Classification": 7}


class Target:
    """An actual GL target, with explicit deletion and no retained history."""
    def __init__(self, gl, width, height, components=2, half=False):
        self.gl, self.width, self.height = gl, width, height
        self.components = components
        handle, framebuffer = C.c_uint(), C.c_uint()
        gl.glGenTextures(1, C.byref(handle)); self.texture = handle.value
        gl.glActiveTexture(0x84C0); gl.glBindTexture(0x0DE1, self.texture)
        internal = 0x8230 if components == 2 else (0x881A if half else 0x8814)
        format_ = 0x8227 if components == 2 else 0x1908
        gl.glTexImage2D(0x0DE1, 0, internal, width, height, 0, format_, 0x1406, None)
        for parameter in (0x2801, 0x2800): gl.glTexParameteri(0x0DE1, parameter, 0x2600)
        for parameter in (0x2802, 0x2803): gl.glTexParameteri(0x0DE1, parameter, 0x812F)
        gl.glGenFramebuffers(1, C.byref(framebuffer)); self.framebuffer = framebuffer.value
        self.bind()
        gl.glFramebufferTexture2D(0x8D40, 0x8CE0, 0x0DE1, self.texture, 0)
        gl.glDrawBuffers(1, (C.c_uint * 1)(0x8CE0))
        if gl.glCheckFramebufferStatus(0x8D40) != 0x8CD5:
            raise AssertionError("Incomplete classification test target")

    def bind(self):
        self.gl.glBindFramebuffer(0x8D40, self.framebuffer)
        self.gl.glViewport(0, 0, self.width, self.height)

    def read(self):
        self.bind()
        result = np.empty((self.height, self.width, self.components), np.float32)
        self.gl.glReadBuffer(0x8CE0)
        self.gl.glReadPixels(0, 0, self.width, self.height,
                            0x8227 if self.components == 2 else 0x1908,
                            0x1406, result.ctypes.data)
        return result

    def close(self):
        texture, framebuffer = C.c_uint(self.texture), C.c_uint(self.framebuffer)
        self.gl.glDeleteFramebuffers(1, C.byref(framebuffer))
        self.gl.glDeleteTextures(1, C.byref(texture))
        if self.gl.glIsFramebuffer(framebuffer.value) or self.gl.glIsTexture(texture.value):
            raise AssertionError("Deleted classification target remains live")
        self.texture = self.framebuffer = 0


def reference_summary(metadata):
    height, width, _ = metadata.shape
    result = np.empty((height, width, 2), np.float32)
    for y in range(height):
        for x in range(width):
            taps = np.array([metadata[np.clip(y + dy, 0, height - 1), np.clip(x + dx, 0, width - 1)]
                             for dy in (-1, 0, 1) for dx in (-1, 0, 1)])
            same = np.all(taps[:, 3] >= .5) and np.all(taps[:, 1] == taps[0, 1])
            result[y, x] = [taps[0, 1], (2. if np.all(taps[:, 3] == 2.) else 1.) if same else 0.]
    return result


def counter_source(source):
    source = source.replace("#version 330 core", "#version 330 core\n"
                            "int metadataCalls=0, summaryCalls=0, colourCalls=0, rescueCalls=0;", 1)
    source = source.replace("texelFetch(Metadata,", "countMetadata(")
    source = source.replace("texelFetch(Classification,", "countSummary(")
    source = source.replace("texelFetch(Cloud,", "countNearest(")
    source = source.replace("textureLod(Cloud,", "countLinear(")
    helpers = """
vec4 countMetadata(ivec2 p,int lod){metadataCalls++;return texelFetch(Metadata,p,lod);}
vec4 countSummary(ivec2 p,int lod){summaryCalls++;return texelFetch(Classification,p,lod);}
vec4 countNearest(ivec2 p,int lod){colourCalls++;return texelFetch(Cloud,p,lod);}
vec4 countLinear(vec2 p,float lod){colourCalls++;return textureLod(Cloud,p,lod);}
"""
    source = source.replace("uniform sampler2D Classification;", "uniform sampler2D Classification;\n" + helpers)
    source = re.sub(r"(vec4 traceCloudPrepared\([^{};]*\)\s*\{)", r"\1\nrescueCalls++;", source, count=1)
    source = source.replace("void main()", "void productionMain()", 1)
    return source + "\nvoid main(){productionMain();result=vec4(metadataCalls,summaryCalls,colourCalls,rescueCalls);}\n"


def execute(root, baseline, timings=False, candidate=None):
    gl = GL()
    for name, result, args in (
            ("glDeleteFramebuffers", None, [C.c_int, C.POINTER(C.c_uint)]),
            ("glIsFramebuffer", C.c_ubyte, [C.c_uint]), ("glIsTexture", C.c_ubyte, [C.c_uint])):
        setattr(gl, name, C.CFUNCTYPE(result, *args)(gl.egl.eglGetProcAddress(name.encode())))
    folder = candidate or root / "tools/ai/farmesh_cloud_regression/fixtures/cloud_classification_r2"
    vertex = read_shader(folder / "cumulus.vert")
    current_source = read_shader(folder / "composite.frag")
    old = gl.program(vertex, read_shader(baseline / "composite.frag"), "pinned compositor")
    current = gl.program(vertex, current_source, "classified compositor")
    classifier = gl.program(vertex, read_shader(folder / "classify.frag"), "internal classifier")
    counter = gl.program(vertex, counter_source(current_source), "logical-call witness")
    tests, comparisons, counts = [], [], []
    def check(name, passed, **details):
        tests.append({"name": name, "passed": bool(passed), **details})
    check("production_classify_and_composite_compile_link", True)
    noise = gl.texture3d(np.full((4, 4, 4, 4), [.4, .95, .5, .5], np.float32))
    shape = gl.texture3d(np.zeros((4, 4, 4, 4), np.float32))
    common = {"InverseView": np.eye(4), "Camera": (0., 64., 0.), "SeaLevel": 63.,
              "Sun": (0., 1., 0.), "CloudLight": (.95, .98, 1.), "SkyLight": (.6, .65, .7),
              "SunSamples": 5, "RainEnabled": 0, "ImpulseCount": 0, "StormCount": 0,
              "HasFar": 0, "HasDh": 0, "FarPlanes": (1., 80000.), "DhPlanes": (7.5, 12000.),
              "HasClassification": 1}

    def configure(program, textures, uniforms):
        gl.glUseProgram(program)
        for name, texture in textures.items():
            unit = UNITS[name]
            target, handle = texture if isinstance(texture, tuple) else (0x0DE1, texture)
            gl.glActiveTexture(0x84C0 + unit); gl.glBindTexture(target, handle)
            gl.uniform(program, name, unit)
        for name, value in uniforms.items(): gl.uniform(program, name, value)

    def classify(target, metadata_texture):
        target.bind(); gl.glUseProgram(classifier)
        gl.glActiveTexture(0x84C0 + 3); gl.glBindTexture(0x0DE1, metadata_texture)
        gl.uniform(classifier, "Metadata", 3)
        gl.glDrawArrays(4, 0, 3)

    def compare(name, colour, metadata, width, height, *, scene=None, witness=False,
                summary_target=None, uniforms=None):
        ch, cw, _ = colour.shape
        ctex, _ = half_colour(gl, colour)
        mtex = gl.texture(metadata)
        sdata = np.ones((height, width), np.float32) if scene is None else scene
        stexture = gl.texture(sdata)
        summary = summary_target or Target(gl, cw, ch)
        classify(summary, mtex)
        native_summary = summary.read()
        check(name + "_native_summary_matches_independent_rule", np.array_equal(native_summary, reference_summary(metadata)))
        tex = {"SceneDepth": stexture, "FarDepth": stexture, "Cloud": ctex, "Metadata": mtex,
               "Noise": noise, "Shape": shape, "DhDepth": stexture, "Classification": summary.texture}
        uni = {**common, "InverseProjection": np.linalg.inv(perspective(aspect=width / height)),
               "Resolution": (float(cw), float(ch)), **(uniforms or {})}
        output = Target(gl, width, height, 4)
        rendered = []
        for program in (old, current):
            output.bind(); configure(program, tex, uni); gl.glDrawArrays(4, 0, 3)
            rendered.append(output.read())
        error = float(np.max(np.abs(rendered[0] - rendered[1])))
        check(name + "_two_pass_equivalence", np.isfinite(rendered).all() and error <= 3e-6,
              max_component_error=error, tolerance=3e-6)
        comparisons.append({"name": name, "max_component_error": error,
                            "min_alpha": float(rendered[1][..., 3].min()), "max_alpha": float(rendered[1][..., 3].max())})
        if witness:
            output.bind(); configure(counter, tex, uni); gl.glDrawArrays(4, 0, 3)
            values = output.read()
            counts.append({"name": name, **{key: sorted(float(v) for v in np.unique(values[..., i]))
                for i, key in enumerate(("metadata_calls", "summary_calls", "colour_calls", "rescue_calls"))}})
        output.close()
        if summary_target is None: summary.close()
        for handle in (ctex, mtex, stexture): gl.glDeleteTextures(1, C.byref(C.c_uint(handle)))
        return rendered[1], native_summary

    rng = np.random.default_rng(20261204)
    for index, (cw, ch, width, height) in enumerate(((1, 1, 17, 11), (3, 5, 21, 19), (7, 5, 31, 23),
                                                  (13, 8, 59, 37), (17, 11, 17, 11))):
        colour = rng.random((ch, cw, 4), dtype=np.float32); colour[..., :3] *= colour[..., 3:4]
        meta = np.full_like(colour, [60., 14000., 0., 1.])
        compare("homogeneous_odd_and_clamped_" + str(index), colour, meta, width, height, witness=index == 2)
    cw, ch, width, height = 13, 7, 47, 29
    colour = rng.random((ch, cw, 4), dtype=np.float32); colour[..., :3] *= colour[..., 3:4]
    meta = np.full_like(colour, [60., 14000., 0., 1.])
    x, y = np.meshgrid(np.arange(cw), np.arange(ch))
    mixed = meta.copy(); mixed[..., 1] -= (x % 3) * 60.
    compare("complex_depth_keeps_original_footprint", colour, mixed, width, height, witness=True)
    invalid = meta.copy(); invalid[(x + y) % 3 == 0, 3] = 0.
    compare("invalid_neighbour_cannot_receive_certificate", colour, invalid, width, height)
    clear = meta.copy(); clear[..., 3] = 2.
    zero = np.zeros_like(colour)
    result, _ = compare("strict_clear", zero, clear, width, height, witness=True)
    check("strict_clear_no_residual", np.count_nonzero(result) == 0)
    clear_mixed = mixed.copy(); clear_mixed[..., 3] = 2.
    compare("clear_with_mixed_geometry", zero, clear_mixed, width, height)
    faint = np.full_like(colour, [2**-21, 2**-22, 2**-23, 2**-20])
    result, _ = compare("faint_measurement_is_not_clear", faint, meta, width, height)
    check("faint_alpha_retained", result[..., 3].min() > 0.)
    for difference in (12., 12.4, 13., 40.):
        threshold = meta.copy(); threshold[..., 1] = 14000. - difference * 168.
        compare("original_support_cutoff_" + str(difference), colour, threshold, width, height)
    old_clear = clear.copy(); old_clear[..., 1] = 400.
    result, _ = compare("clear_old_surface_cannot_hide_revealed_fog", zero, old_clear, width, height)
    check("revealed_fog_positive", result[..., 3].max() > .01)
    all_invalid = meta.copy(); all_invalid[..., 3] = 0.
    result, _ = compare("all_invalid_exact_rescue", zero, all_invalid, 32, 16, witness=True)
    check("invalid_data_not_mistaken_for_sky", result[..., 3].max() > .01)
    scene = np.ones((height, width), np.float32); scene[:, width // 2] = depth_for(400., .05, 1024.)
    result, _ = compare("one_pixel_silhouette_keeps_foreground_fog", colour, meta, width, height, scene=scene)
    check("silhouette_foreground_fog_survives", result[8:20, width // 2, 3].min() > .01)
    compare("nearest_foreground_surface", colour, meta, width, height,
            scene=np.full_like(scene, depth_for(.06, .05, 1024.)))

    # Reuse one actual RG32F target over changing complete/invalid/current frames.
    summary = Target(gl, cw, ch)
    for name, values, evidence, expected in (("empty", zero, clear, 2.), ("cloud", colour, meta, 1.),
                                           ("invalidated", zero, all_invalid, 0.), ("empty_again", zero, clear, 2.)):
        result, certificate = compare("rebuild_shared_target_" + name, values, evidence, width, height,
                                      summary_target=summary)
        check("same_target_current_flags_" + name, np.all(certificate[..., 1] == expected))
    summary.close()
    for w, h in ((2, 2), (8, 6), (18, 10), (2, 2)):
        target = Target(gl, w, h)
        evidence = gl.texture(np.full((h, w, 4), [60., 14000., 0., 2.], np.float32))
        classify(target, evidence)
        check("actual_rg32f_allocate_draw_release_" + str((w, h)), np.all(target.read()[..., 1] == 2.))
        target.close(); gl.glDeleteTextures(1, C.byref(C.c_uint(evidence)))

    by_name = {entry["name"]: entry for entry in counts}
    steady = by_name["homogeneous_odd_and_clamped_2"]
    check("full_resolution_summary_replaces_nine_metadata_fetches",
          steady["metadata_calls"] == [0.] and steady["summary_calls"] == [1.] and steady["colour_calls"] == [4.])
    empty = by_name["strict_clear"]
    check("certified_clear_uses_one_summary_no_colour", empty["metadata_calls"] == [0.]
          and empty["summary_calls"] == [1.] and empty["colour_calls"] == [0.])
    complex_ = by_name["complex_depth_keeps_original_footprint"]
    check("complex_pixels_still_read_all_nine_original_metadata", complex_["metadata_calls"] == [9.])
    check("no_gl_errors", gl.glGetError() == 0)

    timing = []
    if timings:
        W, H, CW, CH = 640, 360, 320, 180
        target, summary = Target(gl, W, H, 4, half=True), Target(gl, CW, CH)
        scene_source = "#version 330 core\nin vec2 uv;out vec4 result;\n" + read_shader(folder / "depth.glsl")
        scene_source += "\nvoid main(){result=vec4(cloudSceneDistance(uv,cloudEyeRay(uv)));}\n"
        scene_program = gl.program(vertex, scene_source, "exact timing metadata")
        inv = np.linalg.inv(perspective(near=.05, far=30000., aspect=W/H))
        for case in ("homogeneous_cloud", "homogeneous_clear", "mixed_plane", "silhouette_stripes"):
            if case.startswith("homogeneous"):
                scene_data = np.ones((H, W), np.float32)
            else:
                distances = np.full((H, W), 1000., np.float32)
                if case == "silhouette_stripes":
                    for column in range(37, W - 12, 43): distances[:, column:column+3] = 85.
                    distances[140:180] = 120.
                scene_data = depth_for(distances, .05, 30000.)
            stexture = gl.texture(scene_data)
            scenes = gl.draw(scene_program, CW, CH, {"SceneDepth": stexture},
                             {"InverseProjection": inv, "HasFar": 0, "HasDh": 0})[..., 0]
            metadata = np.full((CH, CW, 4), [20., 14000., 0., 1.], np.float32); metadata[..., 1] = scenes
            values = rng.random((CH, CW, 4), dtype=np.float32); values[..., :3] *= values[..., 3:4]
            if case == "homogeneous_clear": metadata[..., 3] = 2.; values.fill(0.)
            ctex, _ = half_colour(gl, values); mtex = gl.texture(metadata)
            tex = {"SceneDepth": stexture, "FarDepth": stexture, "Cloud": ctex, "Metadata": mtex,
                   "Noise": noise, "Shape": shape, "DhDepth": stexture, "Classification": summary.texture}
            uni = {**common, "Camera": (0., 450., 0.), "InverseProjection": inv,
                   "Resolution": (float(CW), float(CH))}
            for program in (old, current, classifier): configure(program, tex, uni)
            def draw_pair(candidate):
                if candidate:
                    summary.bind(); gl.glUseProgram(classifier); gl.glDrawArrays(4, 0, 3)
                target.bind(); gl.glUseProgram(current if candidate else old); gl.glDrawArrays(4, 0, 3)
            def elapsed(candidate, repeats=3):
                gl.glFinish(); start = time.perf_counter()
                for _ in range(repeats): draw_pair(candidate)
                gl.glFinish()
                return (time.perf_counter() - start) * 1000 / repeats
            for _ in range(4): elapsed(False, 2); elapsed(True, 2)
            samples = []
            for _ in range(17):
                a, b, c = elapsed(False), elapsed(True), elapsed(False)
                samples.append([a, b, c, b / ((a + c) / 2.)])
            timing.append({"case": case, "baseline_bracket_ms": statistics.median((a+c)/2 for a,b,c,r in samples),
                           "classifier_plus_composite_ms": statistics.median(b for a,b,c,r in samples),
                           "paired_ratio_median": statistics.median(r for a,b,c,r in samples),
                           "ratio_iqr": np.quantile([r for a,b,c,r in samples], [.25,.75]).tolist(),
                           "samples": samples})
            print(json.dumps({k: v for k, v in timing[-1].items() if k != "samples"}), flush=True)
            for handle in (ctex, mtex, stexture): gl.glDeleteTextures(1, C.byref(C.c_uint(handle)))
        target.close(); summary.close()
    return {"kind": "native_OpenGL_cloud_classification", "renderer": gl.renderer, "version": gl.version,
            "baseline": str(baseline), "candidate_fixture": str(folder),
            "tests": tests, "image_comparisons": comparisons,
            "logical_call_witnesses": counts, "software_timing": timing,
            "formats": "Classification RG32F/NEAREST; Cloud RGBA16F/LINEAR; Metadata RGBA32F/NEAREST",
            "source_sha256": {p.name: hashlib.sha256(p.read_bytes()).hexdigest()
                              for p in sorted(folder.iterdir()) if p.suffix in (".frag", ".vert", ".glsl")},
            "baseline_sha256": {p.name: hashlib.sha256(p.read_bytes()).hexdigest()
                                for p in sorted(baseline.iterdir()) if p.suffix in (".frag", ".vert", ".glsl")},
            "probe_sha256": hashlib.sha256(Path(__file__).read_bytes()).hexdigest(),
            "passed": sum(t["passed"] for t in tests), "failed": sum(not t["passed"] for t in tests),
            "limits": ["Synthetic native-GL execution, not Minecraft/Forge or the user's GPU.",
                       "Optional timings include classifier and compositor; software timings are regression hints, not FPS forecasts.",
                       "Native target allocation/deletion checks are separate from the Java renderer lifecycle tests.",
                       "Instrumented logical calls do not describe physical DRAM traffic."]}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=ROOT)
    parser.add_argument("--baseline-shaders", type=Path, required=True)
    parser.add_argument("--candidate-shaders", type=Path,
                        help="Archived experimental shader fixture; defaults to fixtures/cloud_classification_r2")
    parser.add_argument("--timings", action="store_true")
    parser.add_argument("--report", type=Path)
    args = parser.parse_args()
    report = execute(args.root.resolve(), args.baseline_shaders.resolve(), args.timings,
                     args.candidate_shaders.resolve() if args.candidate_shaders else None)
    if args.report:
        args.report.parent.mkdir(parents=True, exist_ok=True)
        args.report.write_text(json.dumps(report, indent=2) + "\n")
    print(json.dumps({"passed": report["passed"], "failed": report["failed"], "renderer": report["renderer"],
                      "failed_tests": [t for t in report["tests"] if not t["passed"]],
                      "max_image_error": max(t["max_component_error"] for t in report["image_comparisons"])}))
    return int(report["failed"] != 0)


if __name__ == "__main__":
    raise SystemExit(main())
