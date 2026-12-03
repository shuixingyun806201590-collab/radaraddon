#!/usr/bin/env python3
"""Run actual OpenGL regression probes for terrain/cloud ownership boundaries.

This is an isolated shader test, not a Forge/game or user-world verification.
Use --report to keep machine-readable measurements. All inputs are synthetic.
"""
from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path
import sys

import numpy as np

from gl_harness import GL, depth_for, function, perspective, read_shader


def execute(root):
    shaders = root / "src/main/resources/assets/radaraddon/shaders"
    gl = GL()
    vertex = (shaders / "cloud/cumulus.vert").read_text()
    sources = {name: read_shader(shaders / f"cloud/{name}.frag")
               for name in ("cumulus", "resolve", "composite")}
    results = []
    programs = {}
    for name, source in sources.items():
        programs[name] = gl.program(vertex, source, name)
        results.append({"name": f"compile_link_{name}", "passed": True})
    gl.program((shaders / "core/far_mesh.vsh").read_text(),
               (shaders / "core/far_mesh.fsh").read_text(), "far_mesh")
    results.append({"name": "compile_link_far_mesh", "passed": True})

    # A 1-pixel foreground silhouette falls between the low-resolution sample rays.
    # All fog here is in front of both the 400-block foreground and 14 km background;
    # deleting it just because no low-resolution terrain depth agrees is incorrect.
    w, h, cw, ch = 64, 32, 32, 16
    projection = perspective(aspect=w/h)
    inverse = np.linalg.inv(projection)
    noise_data = np.empty((4, 4, 4, 4), np.float32)
    noise_data[...] = [.4, .95, .5, .5]  # Humid, calm: nonzero low fog; below ordinary cloud base.
    noise = gl.texture3d(noise_data)
    shape = gl.texture3d(np.zeros_like(noise_data))
    volume_uniforms = {"InverseView": np.eye(4), "Camera": (0., 64., 0.),
                       "Sun": (0., 1., 0.), "CloudLight": (.95, .98, 1.), "SkyLight": (.6, .65, .7),
                       "SeaLevel": 63., "Time": 0., "Frame": 0., "SunSamples": 5}
    scene = np.ones((h, w), np.float32)
    scene[:, w//2] = depth_for(400, .05, 1024)
    color = np.empty((ch, cw, 4), np.float32)
    color[...] = [.36, .39, .42, .6]
    metadata = np.empty_like(color)
    metadata[...] = [60, 14000, 0, 1]
    output = gl.draw(programs["composite"], w, h,
        {"SceneDepth": scene, "FarDepth": np.ones_like(scene), "DhDepth": np.ones_like(scene),
         "Cloud": gl.texture(color, linear=True), "Metadata": metadata, "Noise": noise, "Shape": shape},
        {"InverseProjection": inverse, "Resolution": (float(cw), float(ch)),
         "HasFar": 0, "HasDh": 0, "FarPlanes": (.05, 100000.), "DhPlanes": (7.5, 12000.),
         **volume_uniforms})
    mid = output[8:24, w//2, 3]
    background = output[8:24, w//2+4, 3]
    results.append({"name": "foreground_fog_survives_unsampled_silhouette",
                    "passed": bool(np.min(mid) > .01), "silhouette_min_alpha": float(np.min(mid)),
                    "background_min_alpha": float(np.min(background)),
                    "finite": bool(np.all(np.isfinite(output)))})

    # Independently run the unchanged complete production marcher at the full-res
    # camera rays: every silhouette pixel really does have low fog in front of it.
    # Resolution/SampleOffset choose the same ray centres despite 2x2 interleaving.
    reference, reference_meta = gl.draw(programs["cumulus"], w, h,
        {"SceneDepth": scene, "FarDepth": np.ones_like(scene), "DhDepth": np.ones_like(scene),
         "Noise": noise, "Shape": shape},
        {"InverseProjection": inverse, "Resolution": (float(w*2), float(h*2)),
         "SampleOffset": (.5, .5), "HasFar": 0, "HasDh": 0,
         "FarPlanes": (.05, 100000.), "DhPlanes": (7.5, 12000.), **volume_uniforms}, outputs=2)
    ref_edge = reference[8:24, w//2, 3]
    results.append({"name": "physical_low_fog_exists_before_edge_occluder",
                    "passed": bool(np.min(ref_edge) > .01), "exact_trace_min_alpha": float(np.min(ref_edge)),
                    "exact_trace_max_alpha": float(np.max(ref_edge)),
                    "finite": bool(np.all(np.isfinite(reference)) and np.all(np.isfinite(reference_meta)))})

    # Same failure one stage earlier: the half-res pixel is unselected in the
    # current 2x2 phase; none of the nine fresh rays hit its terrain silhouette.
    fresh = np.empty((ch//2, cw//2, 4), np.float32)
    fresh[...] = [.36, .39, .42, .6]
    fresh_meta = np.empty((ch//2, cw//2, 2), np.float32)
    fresh_meta[...] = [60, 14000]
    half_scene = np.ones((ch, cw), np.float32)
    half_scene[:, cw//2] = depth_for(400, .05, 1024)
    resolved, resolved_meta = gl.draw(programs["resolve"], cw, ch,
        {"SceneDepth": half_scene, "FarDepth": np.ones_like(half_scene), "DhDepth": np.ones_like(half_scene),
         "Fresh": fresh, "FreshMeta": fresh_meta, "History": color, "HistoryMeta": metadata},
        {"InverseProjection": inverse, "InverseView": np.eye(4), "PreviousViewProjection": projection,
         "PreviousInverseViewProjection": inverse, "CurrentViewProjection": projection,
         "Resolution": (float(cw), float(ch)), "SampleOffset": (1., 1.), "CameraDelta": (0., 0., 0.),
         "WindDelta": 0., "HasFar": 0, "HasDh": 0, "HistoryValid": 0,
         "FarPlanes": (.05, 100000.), "DhPlanes": (7.5, 12000.)}, outputs=2)
    # Unsupported reconstruction must signal invalid data. Otherwise the final
    # pass treats manufactured transparent pixels as reliable measurements.
    invalid = resolved_meta[4:12, cw//2, 3]
    results.append({"name": "unsupported_resolve_is_not_published_as_valid",
                    "passed": bool(np.max(invalid) < .5),
                    "unsupported_max_validity": float(np.max(invalid)),
                    "unsupported_min_alpha": float(np.min(resolved[4:12, cw//2, 3])),
                    "finite": bool(np.all(np.isfinite(resolved)) and np.all(np.isfinite(resolved_meta)))})

    common = {"InverseProjection": inverse, "Resolution": (float(cw), float(ch)),
              "HasFar": 0, "HasDh": 0, "FarPlanes": (1., 80000.), "DhPlanes": (7.5, 12000.),
              **volume_uniforms}
    clear_scene = np.ones((h, w), np.float32)
    common_textures = {"SceneDepth": clear_scene, "FarDepth": clear_scene, "DhDepth": clear_scene,
                       "Cloud": gl.texture(color, linear=True), "Metadata": metadata, "Noise": noise, "Shape": shape}
    sky = gl.draw(programs["composite"], w, h, common_textures, common)
    distant = gl.draw(programs["composite"], w, h,
        {**common_textures, "FarDepth": np.full_like(clear_scene, depth_for(20000., 1., 80000.))},
        {**common, "HasFar": 1})
    delta = float(np.max(np.abs(distant - sky)))
    results.append({"name": "terrain_beyond_cloud_reach_matches_sky",
                    "passed": delta < 1e-5, "max_component_delta": delta})

    near = gl.draw(programs["composite"], w, h,
        {**common_textures, "SceneDepth": np.full_like(clear_scene, depth_for(.06, .05, 1024.))}, common)
    results.append({"name": "near_surface_still_stops_background_fog",
                    "passed": bool(np.max(near[..., 3]) < .001),
                    "max_alpha": float(np.max(near[..., 3])), "finite": bool(np.all(np.isfinite(near)))})

    clear = gl.draw(programs["composite"], w, h,
        {**common_textures, "Cloud": gl.texture(np.zeros_like(color), linear=True)}, common)
    results.append({"name": "valid_empty_fog_remains_empty",
                    "passed": bool(np.max(np.abs(clear)) == 0.),
                    "max_component": float(np.max(np.abs(clear)))})

    # Unsupported low-res data may happen to agree with the current terrain depth.
    # Validity must stop the final pass from accepting those fabricated zeros.
    bad_metadata = metadata.copy()
    bad_metadata[..., 3] = 0.
    repaired = gl.draw(programs["composite"], w, h,
        {**common_textures, "Cloud": gl.texture(np.zeros_like(color), linear=True), "Metadata": bad_metadata}, common)
    bad_region = repaired[8:24, 24:40, 3]
    results.append({"name": "invalid_black_samples_trigger_exact_reconstruction",
                    "passed": bool(np.min(bad_region) > .01),
                    "min_alpha": float(np.min(bad_region)), "finite": bool(np.all(np.isfinite(repaired)))})

    if "vec4 traceCloud(" in sources["cumulus"]:
        # Independent full-resolution entry point into the unchanged volume physics.
        # The compositor fallback must return the same result for the same exact ray.
        direct_prefix = sources["cumulus"].split("void main()", 1)[0]
        direct_source = direct_prefix + """
void main() {
    float mean, scene;
    cloud = traceCloud(uv, floor(gl_FragCoord.xy), 0.0, mean, scene);
    metadata = REFERENCE_METADATA;
}
"""
        direct_source = direct_source.replace("REFERENCE_METADATA", "vec4(mean, scene, 0.0, 1.0)"
                                              if "out vec4 metadata;" in direct_prefix else "vec2(mean, scene)")
        direct_program = gl.program(vertex, direct_source, "exact-ray reference")
        exact, _ = gl.draw(direct_program, w, h,
            {"SceneDepth": clear_scene, "FarDepth": clear_scene, "DhDepth": clear_scene,
             "Noise": noise, "Shape": shape}, common, outputs=2)
        equality_error = float(np.max(np.abs(exact - repaired)))
        results.append({"name": "fallback_equals_exact_original_volume_integral",
                        "passed": equality_error < 2e-6, "max_component_error": equality_error})

        # Exercise all four real trace -> resolve -> composite phases. The strip is
        # two display pixels wide: one low-res pixel sees it but alternate trace
        # phases do not. History is carried exactly as by the renderer.
        phase_scene = clear_scene.copy()
        phase_scene[:, w//2:w//2+2] = depth_for(400., .05, 1024.)
        previous_color, previous_meta = np.zeros_like(color), np.zeros_like(metadata)
        phase_minima, phase_finite = [], True
        for frame_index, phase in enumerate((0, 3, 1, 2)):
            offset = (float(phase & 1), float(phase >> 1))
            traced, traced_meta = gl.draw(programs["cumulus"], cw//2, ch//2,
                {"SceneDepth": phase_scene, "FarDepth": clear_scene, "DhDepth": clear_scene,
                 "Noise": noise, "Shape": shape},
                {**common, "SampleOffset": offset, "Frame": float(frame_index)}, outputs=2)
            reconstructed, reconstructed_meta = gl.draw(programs["resolve"], cw, ch,
                {"SceneDepth": phase_scene, "FarDepth": clear_scene, "DhDepth": clear_scene,
                 "Fresh": traced, "FreshMeta": traced_meta[..., :2],
                 "History": previous_color, "HistoryMeta": previous_meta},
                {**common, "SampleOffset": offset, "HistoryValid": int(phase != 0),
                 "InverseView": np.eye(4), "PreviousViewProjection": projection,
                 "PreviousInverseViewProjection": inverse, "CurrentViewProjection": projection,
                 "CameraDelta": (0., 0., 0.), "WindDelta": 0.}, outputs=2)
            finished = gl.draw(programs["composite"], w, h,
                # Match CumulusRenderer.COLORS: the display filter is GL_LINEAR.
                {**common_textures, "SceneDepth": phase_scene, "Cloud": gl.texture(reconstructed, linear=True),
                 "Metadata": reconstructed_meta}, common)
            phase_minima.append(float(np.min(finished[8:24, w//2:w//2+2, 3])))
            phase_finite &= bool(np.all(np.isfinite(finished)))
            previous_color, previous_meta = reconstructed, reconstructed_meta
        results.append({"name": "all_four_interleave_phases_preserve_edge_fog",
                        "passed": min(phase_minima) > .01 and phase_finite,
                        "phase_min_alpha": phase_minima, "finite": phase_finite})

    # A valid silhouette is insufficient if another pixel became NaN/Inf.
    # Make whole-target finite checks affect the process result as well as JSON.
    for result in results:
        result["passed"] = bool(result["passed"] and result.get("finite", True))
    fingerprints = {str(p.relative_to(root)): hashlib.sha256(p.read_bytes()).hexdigest()
                    for p in sorted(shaders.rglob("*")) if p.is_file() and
                    (p.parent.name == "cloud" or p.name in ("far_mesh.vsh", "far_mesh.fsh"))}
    return {"kind": "isolated_synthetic_OpenGL_regression", "renderer": gl.renderer,
            "version": gl.version, "production_root": str(root), "tests": results,
            "source_sha256": fingerprints,
            "passed": sum(t["passed"] for t in results),
            "failed": sum(not t["passed"] for t in results)}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[3])
    parser.add_argument("--report", type=Path)
    parser.add_argument("--expect-baseline-failure", action="store_true")
    args = parser.parse_args()
    report = execute(args.root.resolve())
    text = json.dumps(report, indent=2)
    print(text)
    if args.report:
        args.report.parent.mkdir(parents=True, exist_ok=True)
        args.report.write_text(text + "\n")
    if args.expect_baseline_failure:
        expected = {"foreground_fog_survives_unsampled_silhouette",
                    "unsupported_resolve_is_not_published_as_valid",
                    "invalid_black_samples_trigger_exact_reconstruction"}
        observed = {test["name"] for test in report["tests"] if not test["passed"]}
        return 0 if observed == expected else 1
    return 1 if report["failed"] else 0


if __name__ == "__main__":
    sys.exit(main())

