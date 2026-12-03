#!/usr/bin/env python3
"""Native-GL equivalence checks for the optimized cloud display compositor.

The comparison executes both pinned production shader sets on identical inputs.
A separate CPU nine-tap estimator checks spatial reconstruction, including texture
edge clamping. Colour fixtures use the production RGBA16F + LINEAR combination;
metadata stays RGBA32F + NEAREST. Logical texture-call witnesses are instrumented
derivatives and are deliberately not reported as hardware transactions or FPS.
"""
from __future__ import annotations

import argparse
import ctypes as C
import hashlib
import json
from pathlib import Path
import re

import numpy as np

from gl_harness import GL, depth_for, perspective, read_shader


ROOT = Path(__file__).resolve().parents[3]


def half_colour(gl, value):
    value = np.ascontiguousarray(value, dtype=np.float16).astype(np.float32)
    texture = gl.texture(value, linear=True)
    height, width, _ = value.shape
    gl.glTexImage2D(0x0DE1, 0, 0x881A, width, height, 0, 0x1908, 0x1406, value.ctypes.data)
    return texture, value


def gaussian_reference(colour, metadata, width, height, scene=14000.):
    """Independent scalar 3x3 filter; return support separately from its colour."""
    ch, cw, _ = colour.shape
    output = np.zeros((height, width, 4), np.float64)
    support = np.zeros((height, width), np.float64)
    for y in range(height):
        for x in range(width):
            cx, cy = (x + .5) / width * cw - .5, (y + .5) / height * ch - .5
            ox, oy = int(np.floor(cx + .5)), int(np.floor(cy + .5))
            for ky in (-1, 0, 1):
                for kx in (-1, 0, 1):
                    tx, ty = np.clip(ox + kx, 0, cw - 1), np.clip(oy + ky, 0, ch - 1)
                    if metadata[ty, tx, 3] < .5:
                        continue
                    spatial = np.exp(-1.2 * ((ox + kx - cx) ** 2 + (oy + ky - cy) ** 2))
                    difference = abs(float(metadata[ty, tx, 1]) - scene) / max(1., scene * .012)
                    weight = spatial * np.exp(-min(difference, 40.))
                    output[y, x] += colour[ty, tx] * weight
                    support[y, x] += weight
            if support[y, x] > .00001:
                output[y, x] /= support[y, x]
    return output, support


def counter_derivative(source):
    """Count logical source calls while retaining production branch decisions."""
    source = source.replace("textureLod(Cloud,", "probeLinear(")
    source = source.replace("texelFetch(Cloud,", "probeNearest(")
    source = source.replace("texelFetch(Metadata,", "probeMetadata(")
    source = source.replace("#version 330 core", "#version 330 core\n"
                            "int probeColourCalls=0, probeDepthCalls=0, probeMetaCalls=0, probeTraceCalls=0;", 1)
    helpers = """
vec4 probeLinear(vec2 p,float lod){probeColourCalls++;return textureLod(Cloud,p,lod);}
vec4 probeNearest(ivec2 p,int lod){probeColourCalls++;return texelFetch(Cloud,p,lod);}
vec4 probeMetadata(ivec2 p,int lod){probeMetaCalls++;return texelFetch(Metadata,p,lod);}
"""
    source = source.replace("uniform sampler2D Cloud, Metadata;", "uniform sampler2D Cloud, Metadata;\n" + helpers, 1)
    source, n = re.subn(r"(float cloudDepthSample\([^{};]*\)\s*\{)", r"\1\nprobeDepthCalls++;", source, count=1)
    if n != 1:
        raise AssertionError("Unable to instrument production depth entry")
    trace_name = "traceCloudPrepared" if "vec4 traceCloudPrepared(" in source else "traceCloud"
    source, n = re.subn(r"(vec4 " + trace_name + r"\([^{};]*\)\s*\{)", r"\1\nprobeTraceCalls++;", source, count=1)
    if n != 1:
        raise AssertionError("Unable to instrument production trace entry")
    source = source.replace("void main()", "void productionMain()", 1)
    return source + "\nvoid main(){productionMain();result=vec4(probeColourCalls,probeDepthCalls,probeMetaCalls,probeTraceCalls);}\n"


def execute(root, baseline):
    gl = GL()
    folder = root / "src/main/resources/assets/radaraddon/shaders/cloud"
    fingerprint = lambda path: hashlib.sha256(path.read_bytes()).hexdigest()
    captured_candidate = {p.name: fingerprint(p) for p in sorted(folder.glob("*")) if p.is_file()}
    captured_baseline = {p.name: fingerprint(p) for p in sorted(baseline.glob("*")) if p.is_file()}
    sources = {"baseline": {name: read_shader(baseline / (name + ".frag"))
                            for name in ("cumulus", "resolve", "composite")},
               "candidate": {name: read_shader(folder / (name + ".frag"))
                             for name in ("cumulus", "resolve", "composite")}}
    vertex = (folder / "cumulus.vert").read_text()
    tests, comparisons, witnesses = [], [], []

    def check(name, passed, **details):
        tests.append({"name": name, "passed": bool(passed), **details})

    programs = {}
    counters = {}
    for version, items in sources.items():
        programs[version] = {}
        for name, source in items.items():
            programs[version][name] = gl.program(vertex, source, version + " " + name)
            check(version + "_compile_link_" + name, True)
        counters[version] = gl.program(vertex, counter_derivative(items["composite"]), version + " logical calls")

    noise = gl.texture3d(np.full((4, 4, 4, 4), [.4, .95, .5, .5], np.float32))
    shape = gl.texture3d(np.zeros((4, 4, 4, 4), np.float32))
    common = {"InverseView": np.eye(4), "Camera": (0., 64., 0.), "SeaLevel": 63.,
              "Sun": (0., 1., 0.), "CloudLight": (.95, .98, 1.), "SkyLight": (.6, .65, .7),
              "SunSamples": 5, "RainEnabled": 0, "ImpulseCount": 0, "StormCount": 0,
              "HasFar": 0, "HasDh": 0, "FarPlanes": (1., 80000.), "DhPlanes": (7.5, 12000.)}

    def inputs(colour, meta, width, height, *, scene=None, far=None, dh=None, uniforms=None):
        ch, cw, _ = colour.shape
        texture, quantized = half_colour(gl, colour)
        clear = np.ones((height, width), np.float32)
        tex = {"Cloud": texture, "Metadata": meta, "Noise": noise, "Shape": shape,
               "SceneDepth": clear if scene is None else scene,
               "FarDepth": clear if far is None else far,
               "DhDepth": clear if dh is None else dh}
        uni = {**common, "InverseProjection": np.linalg.inv(perspective(aspect=width / height)),
               "Resolution": (float(cw), float(ch)), **(uniforms or {})}
        return tex, uni, quantized

    def compare(name, colour, meta, width, height, *, tolerance=3e-6, oracle=False, witness=False, **kwargs):
        tex, uni, quantized = inputs(colour, meta, width, height, **kwargs)
        rendered = {version: gl.draw(programs[version]["composite"], width, height, tex, uni)
                    for version in programs}
        difference = np.abs(rendered["candidate"] - rendered["baseline"])
        finite = all(np.isfinite(v).all() for v in rendered.values())
        maximum = float(np.max(difference))
        check(name + "_pinned_shader_equivalence", finite and maximum <= tolerance,
              max_component_error=maximum, tolerance=tolerance, finite=bool(finite))
        comparison = {"name": name, "history_size": list(colour.shape[1::-1]), "display_size": [width, height],
                      "max_component_error": maximum, "mean_component_error": float(np.mean(difference)),
                      "alpha_min": float(rendered["candidate"][..., 3].min()),
                      "alpha_max": float(rendered["candidate"][..., 3].max())}
        if oracle:
            reference, support = gaussian_reference(quantized, meta, width, height)
            mask = support > .00001
            error = float(np.max(np.abs(rendered["candidate"][mask] - reference[mask]))) if mask.any() else 0.
            check(name + "_independent_nine_tap_reference", mask.any() and error <= tolerance,
                  supported_pixels=int(mask.sum()), max_component_error=error, tolerance=tolerance)
            comparison["oracle_max_error"] = error
            comparison["unsupported_pixels"] = int((~mask).sum())
        if witness:
            record = {"name": name, "scope": "instrumented logical source calls; not physical GPU transactions or timing"}
            for version, program in counters.items():
                values = gl.draw(program, width, height, tex, uni)
                record[version] = {key: sorted(float(v) for v in np.unique(values[..., i]))
                                   for i, key in enumerate(("colour_calls", "depth_calls", "metadata_calls", "trace_calls"))}
            witnesses.append(record)
        comparisons.append(comparison)
        return rendered, tex, uni

    rng = np.random.default_rng(20261203)
    for index, (cw, ch, width, height) in enumerate(((1, 1, 17, 11), (2, 3, 23, 17),
            (3, 2, 21, 19), (7, 5, 31, 23), (13, 8, 59, 37), (17, 11, 17, 11), (17, 11, 9, 7))):
        colour = rng.random((ch, cw, 4), dtype=np.float32)
        colour[..., :3] *= colour[..., 3:4]
        meta = np.full((ch, cw, 4), [60., 14000., 0., 1.], np.float32)
        compare(f"homogeneous_random_{index}", colour, meta, width, height, oracle=True, witness=index == 3)

    cw, ch, width, height = 13, 7, 47, 29
    y, x = np.mgrid[:ch, :cw]
    colour = np.zeros((ch, cw, 4), np.float32)
    colour[..., 0] = ((x + y) & 1)
    colour[..., 1] = ((x % 3) == 0)
    colour[..., 2] = ((y % 3) == 0)
    colour[..., 3] = 1.
    meta = np.full_like(colour, [60., 14000., 0., 1.])
    rendered, filter_tex, filter_uni = compare("high_contrast_checkerboard", colour, meta, width, height, oracle=True)
    # The production colour sampler is LINEAR. Prove this fixture can detect the
    # old test harness's accidental NEAREST input, which texelFetch used to hide.
    gl.glActiveTexture(0x84C0)
    gl.glBindTexture(0x0DE1, filter_tex["Cloud"])
    for parameter in (0x2801, 0x2800):
        gl.glTexParameteri(0x0DE1, parameter, 0x2600)
    nearest = {version: gl.draw(programs[version]["composite"], width, height, filter_tex, filter_uni)
               for version in programs}
    gl.glActiveTexture(0x84C0)
    gl.glBindTexture(0x0DE1, filter_tex["Cloud"])
    for parameter in (0x2801, 0x2800):
        gl.glTexParameteri(0x0DE1, parameter, 0x2601)
    wrong_filter_error = float(np.max(np.abs(nearest["candidate"] - rendered["baseline"])))
    baseline_filter_error = float(np.max(np.abs(nearest["baseline"] - rendered["baseline"])))
    check("negative_control_detects_nearest_sampler_mismatch",
          wrong_filter_error > .01 and baseline_filter_error < 3e-6,
          wrong_filter_error=wrong_filter_error, baseline_filter_error=baseline_filter_error)

    # Legacy validity 1 must remain ordinary data even for arbitrarily faint alpha.
    faint = np.full_like(colour, [2**-21, 2**-22, 2**-23, 2**-20])
    rendered, _, _ = compare("faint_legacy_colour_survives", faint, meta, width, height, oracle=True)
    check("faint_alpha_not_erased", np.min(rendered["candidate"][..., 3]) > 0.,
          min_alpha=float(np.min(rendered["candidate"][..., 3])))

    zero = np.zeros_like(colour)
    certified = meta.copy(); certified[..., 3] = 2.
    rendered, _, _ = compare("certified_empty_supported", zero, certified, width, height, oracle=True, witness=True)
    check("certified_empty_is_exact_zero", np.count_nonzero(rendered["candidate"]) == 0)
    mixed = meta.copy(); mixed[(x + y) % 3 == 0, 3] = 2.
    mixed[..., 1] -= (x % 3) * 60.
    mixed_colour = colour.copy(); mixed_colour[mixed[..., 3] == 2.] = 0.
    compare("mixed_certified_empty_keeps_normalization", mixed_colour, mixed, width, height,
            oracle=True, witness=True)
    invalid = mixed.copy(); invalid[(x + y) % 4 == 1, 3] = 0.
    compare("mixed_geometry_and_invalid_metadata", mixed_colour, invalid, width, height, oracle=True)

    # Neither exact-equal depths nor certified zeros bypass the original support
    # cutoff. Unsupported old near rays cannot certify newly revealed distant fog.
    for difference in (12., 12.4, 13., 40.):
        threshold = meta.copy(); threshold[..., 1] = 14000. - difference * 168.
        compare(f"homogeneous_weight_cutoff_{difference:g}", colour, threshold, width, height, witness=difference == 13.)
    revealed = certified.copy(); revealed[..., 1] = 400.
    rendered, _, _ = compare("certified_clear_old_surface_reveals_fog", zero, revealed, width, height, witness=True)
    check("old_clear_range_cannot_remove_new_fog", np.max(rendered["candidate"][..., 3]) > .01)

    invalid_all = meta.copy(); invalid_all[..., 3] = 0.
    rendered, exact_tex, exact_uni = compare("all_invalid_retraces_actual_volume", zero, invalid_all, 32, 16, witness=True)
    check("fallback_contains_physical_fog", np.max(rendered["candidate"][..., 3]) > .01)
    direct_source = "#version 330 core\nin vec2 uv;out vec4 result;\n" + read_shader(folder / "depth.glsl") + read_shader(folder / "volume.glsl")
    direct_source += "\nvoid main(){float mean,scene;result=traceCloud(uv,floor(gl_FragCoord.xy),0.,mean,scene);}\n"
    direct = gl.program(vertex, direct_source, "independent exact-ray entry")
    exact = gl.draw(direct, 32, 16, exact_tex, exact_uni)
    error = float(np.max(np.abs(exact - rendered["candidate"])))
    check("prepared_rescue_equals_direct_trace_entry", error <= 2e-6, max_component_error=error)

    scene = np.ones((height, width), np.float32)
    scene[:, width // 2] = depth_for(400., .05, 1024.)
    compare("one_display_pixel_silhouette_preserves_fog", colour, meta, width, height, scene=scene)
    for source in ("scene", "far", "dh"):
        kwargs = {source: np.full((height, width), depth_for(.06 if source == "scene" else 8.,
                    .05 if source == "scene" else (1. if source == "far" else 7.5),
                    1024. if source == "scene" else (80000. if source == "far" else 12000.)), np.float32)}
        kwargs["uniforms"] = {"HasFar": int(source == "far"), "HasDh": int(source == "dh")}
        clipped, _, _ = compare(source + "_surface_clips_rescue", zero, invalid_all, width, height, witness=True, **kwargs)
        if source == "scene":
            check("near_scene_surface_stops_background_fog", np.max(clipped["candidate"][..., 3]) < .001,
                  max_alpha=float(np.max(clipped["candidate"][..., 3])))
    far = np.full((height, width), depth_for(25., 1., 80000.), np.float32)
    dh = np.full((height, width), depth_for(400., 7.5, 12000.), np.float32)
    scene = np.full((height, width), depth_for(800., .05, 1024.), np.float32)
    compare("nearest_of_all_three_surfaces", zero, invalid_all, width, height, scene=scene, far=far, dh=dh,
            uniforms={"HasFar": 1, "HasDh": 1}, witness=True)
    compare("excluded_far_and_dh_markers", colour, meta, width, height,
            far=np.zeros_like(scene), dh=np.ones_like(scene), uniforms={"HasFar": 1, "HasDh": 1}, oracle=True)
    compare("terrain_beyond_cloud_reach", colour, meta, width, height,
            far=np.full_like(scene, depth_for(20000., 1., 80000.)), uniforms={"HasFar": 1}, oracle=True)

    # Read actual production producer outputs: exact-zero certification may not
    # classify a merely small selected measurement as zero.
    rh, rw = 8, 12
    projection = perspective(aspect=rw/rh)
    resolve_uni = {"InverseProjection": np.linalg.inv(projection), "InverseView": np.eye(4),
                   "PreviousViewProjection": projection, "PreviousInverseViewProjection": np.linalg.inv(projection),
                   "CurrentViewProjection": projection, "Resolution": (float(rw), float(rh)),
                   "SampleOffset": (0., 0.), "HasFar": 0, "HasDh": 0, "HistoryValid": 0,
                   "CameraDelta": (0., 0., 0.), "WindDelta": 0., "WeatherHistoryRetain": 1.}
    fresh_depth = np.full((rh//2, rw//2, 2), [60., 14000.], np.float32)
    for name, value, expected in (("exact_empty", [0., 0., 0., 0.], 2.),
                                 ("faint_alpha", [2**-21, 2**-22, 2**-23, 2**-20], 1.),
                                 ("zero_alpha_nonzero_rgb", [2**-20, 0., 0., 0.], 1.)):
        fresh_tex, quantized = half_colour(gl, np.full((rh//2, rw//2, 4), value, np.float32))
        tex = {"Fresh": fresh_tex, "FreshMeta": fresh_depth,
               "History": np.zeros((rh, rw, 4), np.float32), "HistoryMeta": np.zeros((rh, rw, 4), np.float32),
               "SceneDepth": np.ones((rh, rw), np.float32), "FarDepth": np.ones((rh, rw), np.float32),
               "DhDepth": np.ones((rh, rw), np.float32)}
        resolved, metadata = gl.draw(programs["candidate"]["resolve"], rw, rh, tex, resolve_uni, outputs=2)
        check("resolve_certification_" + name, np.all(metadata[::2, ::2, 3] == expected)
              and np.array_equal(resolved[::2, ::2], quantized),
              observed_validity=sorted(float(v) for v in np.unique(metadata[::2, ::2, 3])))

    # Full history recovery bypasses resolve, so its producer must itself publish
    # the certificate. Looking upward above every authored altitude layer proves
    # this fixture is exactly empty without relying on a low alpha threshold.
    upward = np.array([[1., 0., 0., 0.], [0., 0., -1., 0.], [0., 1., 0., 0.], [0., 0., 0., 1.]])
    clear_scene = np.ones((rh, rw), np.float32)
    clear_cloud, clear_meta = gl.draw(programs["candidate"]["cumulus"], rw, rh,
        {"SceneDepth": clear_scene, "FarDepth": clear_scene, "DhDepth": clear_scene, "Noise": noise, "Shape": shape},
        {**common, "InverseProjection": np.linalg.inv(projection), "InverseView": upward,
         "Camera": (0., 5000., 0.), "Resolution": (float(rw), float(rh)), "SampleOffset": (0., 0.),
         "FullResolution": 1, "Frame": 0.}, outputs=2)
    check("dense_recovery_certifies_exact_empty", np.count_nonzero(clear_cloud) == 0
          and np.all(clear_meta[..., 3] == 2.) and np.all(clear_meta[..., 2] == 0.),
          observed_validity=sorted(float(v) for v in np.unique(clear_meta[..., 3])))

    by_name = {v["name"]: v for v in witnesses}
    steady = by_name["homogeneous_random_3"]
    check("homogeneous_logical_colour_calls_nine_to_four", steady["baseline"]["colour_calls"] == [9.]
          and steady["candidate"]["colour_calls"] == [4.])
    empty = by_name["certified_empty_supported"]
    check("certified_empty_logical_colour_calls_nine_to_zero", empty["baseline"]["colour_calls"] == [9.]
          and empty["candidate"]["colour_calls"] == [0.])
    rescue = by_name["nearest_of_all_three_surfaces"]
    check("rescue_reuses_all_three_depth_reads", rescue["baseline"]["depth_calls"] == [6.]
          and rescue["candidate"]["depth_calls"] == [3.]
          and rescue["candidate"]["trace_calls"] == [1.])

    check("production_sources_unchanged_during_probe", captured_candidate ==
          {p.name: fingerprint(p) for p in sorted(folder.glob("*")) if p.is_file()})
    check("pinned_baseline_unchanged_during_probe", captured_baseline ==
          {p.name: fingerprint(p) for p in sorted(baseline.glob("*")) if p.is_file()})
    return {"kind": "native_OpenGL_cloud_composite_equivalence", "renderer": gl.renderer, "version": gl.version,
            "baseline_shader_directory": str(baseline), "production_root": str(root),
            "formats": "Cloud RGBA16F/LINEAR/CLAMP_TO_EDGE; metadata RGBA32F/NEAREST/CLAMP_TO_EDGE",
            "source_sha256": captured_candidate,
            "baseline_sha256": captured_baseline,
            "probe_sha256": fingerprint(Path(__file__)), "tests": tests, "image_comparisons": comparisons,
            "logical_call_witnesses": witnesses, "passed": sum(t["passed"] for t in tests),
            "failed": sum(not t["passed"] for t in tests),
            "limits": ["Native production shaders execute on Mesa with controlled textures, not a Minecraft game.",
                       "A/B image checks include independent numerical spatial filtering, but are not all-world visual acceptance.",
                       "Instrumented derivatives count logical source calls; compiler lowering and physical GPU transactions may differ.",
                       "No user-GPU frame time, Forge integration, deployment or FPS claim is made."]}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=ROOT)
    parser.add_argument("--baseline-shaders", type=Path, required=True,
                        help="Pinned baseline directory containing cloud GLSL and its includes; never defaults to current sources")
    parser.add_argument("--report", type=Path)
    args = parser.parse_args()
    report = execute(args.root.resolve(), args.baseline_shaders.resolve())
    if args.report:
        args.report.parent.mkdir(parents=True, exist_ok=True)
        args.report.write_text(json.dumps(report, indent=2) + "\n")
    print(json.dumps({"passed": report["passed"], "failed": report["failed"], "renderer": report["renderer"],
                      "failed_tests": [t for t in report["tests"] if not t["passed"]],
                      "max_image_error": max(t["max_component_error"] for t in report["image_comparisons"])}))
    return 1 if report["failed"] else 0


if __name__ == "__main__":
    raise SystemExit(main())
