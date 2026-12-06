#!/usr/bin/env python3
"""Native-GL equivalence and work witnesses for conservative cloud density gates.

Production density/body/lighting/trace functions execute unchanged in both shader
sets. Controlled textures cover maximum body density, patterned layers, low fog,
rain and impulses; they are not captured Minecraft assets or a GPU benchmark.
Instrumented derivatives report logical calls, not physical texture transactions.
"""
from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path
import re

import numpy as np

from gl_harness import GL, perspective, read_shader


ROOT = Path(__file__).resolve().parents[3]
SHADERS = Path("src/main/resources/assets/radaraddon/shaders/cloud")


def fragment(folder, operation, counters=False):
    source = ("#version 330 core\nin vec2 uv;out vec4 result;\n"
              "uniform sampler2D ProbePoints,ProbeWeather;\n"
              + read_shader(folder / "depth.glsl")
              + read_shader(folder / "volume.glsl"))
    if operation == "gate" and "bool cloudBodyCouldContribute(" not in source:
        # The old pipeline always enters a candidate body's patch path. Keeping
        # this control executable gives a named negative result, not a compile error.
        source += "\nbool cloudBodyCouldContribute(float h,float c,bool s){return true;}\n"
    if counters:
        source = source.replace("#version 330 core", "#version 330 core\n"
                                "int probeNoise=0,probeShape=0,probeImpulse=0,probeDensity=0;", 1)
        source = source.replace("textureLod(Shape,", "probeShapeRead(")
        source = source.replace("uniform sampler3D Noise, Shape;",
            "uniform sampler3D Noise, Shape;\n"
            "vec4 probeShapeRead(vec3 p,float lod){probeShape++;return textureLod(Shape,p,lod);}", 1)
        for name, count in (("smoothNoise", "probeNoise"), ("impulseAt", "probeImpulse"),
                            ("density", "probeDensity")):
            source, n = re.subn(r"((?:float|vec[234]) " + name + r"\([^{};]*\)\s*\{)",
                                r"\1\n" + count + "++;", source, count=1)
            if n != 1:
                raise AssertionError("Cannot instrument production " + name)
    body = "vec4 p=texelFetch(ProbePoints,ivec2(gl_FragCoord.xy),0);"
    if operation == "gate":
        body += ("bool storm=p.w>.5;float actual=cloudBody(vec3(0),vec3(8000,5000,8000),"
                 "p.x,p.y,p.z,storm,false);result=vec4(cloudBodyCouldContribute(p.x,p.y,storm)?1:0,actual,0,1);")
    else:
        variation = "weather.w," if "StormWeatherPhase" in source else ""
        body += ("vec4 weather=texelFetch(ProbeWeather,ivec2(gl_FragCoord.xy),0);"
                 f"float d=density(p.xyz,weather,{variation}p.w>.5);")
        if operation == "lighting":
            body += f"result=vec4(d>.002?cloudLighting(p.xyz,weather,{variation}d,1.0,512.0):vec3(0),d);"
        else:
            body += "result=vec4(d);"
    if counters:
        body += "result=vec4(probeNoise,probeShape,probeImpulse,probeDensity);"
    return source + "\nvoid main(){" + body + "}\n"


def pad_rows(values, width=256):
    values = np.asarray(values, np.float32).reshape(-1, 4)
    count = len(values)
    height = (count + width - 1) // width
    padded = np.empty((height * width, 4), np.float32)
    padded[:count] = values
    padded[count:] = values[-1]
    return padded.reshape(height, width, 4), count


def gate_inputs():
    rng = np.random.default_rng(20261203)
    rows = []
    covers = np.r_[0., .001, .0010001, np.linspace(.005, 1., 49)]
    heights = np.r_[np.linspace(0., 1., 257), .62, .65, .72, .88]
    for storm in (0., 1.):
        for h in heights:
            for cover in covers:
                for patch in (0., .25, .75, 1.):
                    rows.append((h, cover, patch, storm))
    # Both sides of the actual maximum-coverage zero-density boundary, at
    # each body's top and bottom. Nearby float values must take the old path.
    boundary_start = len(rows)
    def smooth(a, b, x):
        t = min(1., max(0., (x-a)/(b-a)))
        return t*t*(3-2*t)
    for storm in (0., 1.):
        for cover in covers[2:]:
            def occupied(h):
                coverage = cover * (.32 if storm else .34)
                if storm:
                    coverage **= 1. - .35*smooth(.65, .88, h)
                return smooth(0., .1, h) * (1.-smooth(.72 if storm else .62, 1., h)) > 1.-coverage
            for low, high, rising in ((0., .1, True), (.72 if storm else .62, 1., False)):
                for _ in range(55):
                    mid = (low+high)/2
                    if occupied(mid) == rising:
                        high = mid
                    else:
                        low = mid
                center = np.float32((low+high)/2)
                for direction in (-np.inf, np.inf):
                    h = center
                    for _ in range(32):
                        rows.append((h, cover, 1., storm))
                        h = np.nextafter(h, np.float32(direction), dtype=np.float32)
    boundary_end = len(rows)
    for _ in range(20000):
        rows.append((rng.random(), rng.random(), rng.uniform(-.1, 1.1), float(rng.integers(2))))
    padded, count = pad_rows(rows)
    return padded, count, slice(boundary_start, boundary_end)


def execute(root, baseline):
    gl = GL()
    folder = root / SHADERS
    captured = {str(p.relative_to(root)): hashlib.sha256(p.read_bytes()).hexdigest()
                for p in sorted(folder.glob("*")) if p.is_file()}
    versions = {"baseline": baseline, "candidate": folder}
    vertex = read_shader(folder / "cumulus.vert")
    tests, comparisons, witnesses = [], [], []

    def check(name, passed, **details):
        tests.append({"name": name, "passed": bool(passed), **details})

    programs = {}
    for version, path in versions.items():
        programs[version] = {}
        for operation in ("gate", "density", "lighting"):
            programs[version][operation] = gl.program(vertex, fragment(path, operation), version + " " + operation)
            if operation != "gate":
                programs[version][operation + "_calls"] = gl.program(vertex, fragment(path, operation, True),
                                                                       version + " " + operation + " calls")
        programs[version]["cumulus"] = gl.program(vertex, read_shader(path / "cumulus.frag"), version + " trace")
        check(version + "_production_functions_compile_link", True)

    rng = np.random.default_rng(932714)
    bright = gl.texture3d(np.full((4, 4, 4, 4), [1, 0, 0, 0], np.float32))
    noise_values = rng.random((32, 32, 32, 4), dtype=np.float32).astype(np.float16).astype(np.float32)
    noise = gl.texture3d(noise_values)
    shape_values = rng.integers(0, 256, (16, 16, 16, 4)).astype(np.float32) / 255.
    patterned = gl.texture3d(shape_values)
    common = {"SeaLevel": 63., "Sun": [0., 1., 0.], "SunSamples": 5,
              "CloudLight": [.95, .98, 1.], "SkyLight": [.6, .65, .7],
              "ImpulseCount": 0, "StormCount": 0, "RainEnabled": 1}
    args, count, boundary = gate_inputs()
    gate = gl.draw(programs["candidate"]["gate"], args.shape[1], args.shape[0],
                   {"ProbePoints": args, "Noise": noise, "Shape": bright}, common).reshape(-1, 4)[:count]
    rejected = gate[:, 0] < .5
    false_rejects = rejected & (gate[:, 1] != 0.)
    check("envelope_rejections_are_exactly_empty_at_maximum_shape", np.isfinite(gate).all() and not false_rejects.any(),
          inputs=count, rejected=int(rejected.sum()), false_rejections=int(false_rejects.sum()),
          maximum_rejected_density=float(gate[rejected, 1].max()) if rejected.any() else None)
    check("envelope_gate_rejects_empty_layers_without_rejecting_all", rejected.sum() > 10000 and
          ((~rejected) & (gate[:, 1] > .01)).sum() > 1000,
          rejected=int(rejected.sum()), retained_positive=int(((~rejected) & (gate[:, 1] > .01)).sum()))
    check("float_neighbours_of_both_layer_boundaries_retain_original_path",
          not rejected[boundary].any(), inputs=boundary.stop-boundary.start,
          rejected=int(rejected[boundary].sum()))

    n = 16384
    points = np.column_stack((rng.uniform(-14000, 14000, n), rng.uniform(-40, 4300, n),
                             rng.uniform(-14000, 14000, n), rng.integers(2, size=n))).astype(np.float32)
    weather = rng.random((n, 4), dtype=np.float32)
    t = np.clip((weather[:, 0] - .62) / .18, 0, 1)
    weather[:, 2] = t*t*(3-2*t)
    # Include actual layer and sea-relative edges in addition to broad random samples.
    heights = [-40., 0., 50.99999, 51., 51.00001, 120., 163., 180., 250., 251., 319.,
               320., 650., 1199., 2250., 2899., 2920., 2970., 3030., 3240., 3340., 4050.]
    for i, y in enumerate(heights):
        for j, w in enumerate(([.55, .3, 0., .5], [.9, .9, 1., .5], [.4, .95, 0., .1], [0, 0, 0, 0])):
            points[i*4+j] = [0, y, 0, 1]
            weather[i*4+j] = w
    points = points.reshape(64, 256, 4)
    weather = weather.reshape(64, 256, 4)

    def compare(name, operation, p, w, shape, uniforms=None, calls=False):
        textures = {"ProbePoints": p, "ProbeWeather": w, "Noise": noise, "Shape": shape}
        uni = {**common, **(uniforms or {})}
        rendered = {v: gl.draw(programs[v][operation], p.shape[1], p.shape[0], textures, uni) for v in versions}
        error = float(np.max(np.abs(rendered["candidate"] - rendered["baseline"])))
        finite = all(np.isfinite(a).all() for a in rendered.values())
        check(name + "_production_equivalence", finite and error <= 3e-6,
              max_component_error=error, finite=bool(finite), pixels=int(p.shape[0]*p.shape[1]))
        comparisons.append({"name": name, "max_component_error": error,
                            "nonzero_pixels": int(np.count_nonzero(rendered["baseline"][..., 3]))})
        if calls:
            record = {"name": name, "scope": "instrumented logical calls, not hardware instructions or timing"}
            raw = {}
            for v in versions:
                data = gl.draw(programs[v][operation + "_calls"], p.shape[1], p.shape[0], textures, uni)
                raw[v] = data
                record[v] = {key: {"sum": int(data[..., j].sum()), "values": sorted(map(float, np.unique(data[..., j])))}
                             for j, key in enumerate(("noise_queries", "shape_queries", "impulse_queries", "density_queries"))}
            witnesses.append(record)
            return rendered, raw
        return rendered, None

    impulse_uniforms = {"ImpulseCount": 8}
    for i in range(8):
        impulse_uniforms[f"ImpulseCenterAge[{i}]"] = [float((i-4)*900), float(400+i*150), float((3-i)*700), float(i*8+.25)]
        impulse_uniforms[f"ImpulseRadiusStrength[{i}]"] = [float(1800+i*120), .75]
    # A frozen pre-dilation shader is an oracle for the unchanged layers. The
    # storm footprint probe compares the enlarged geometry at matched X/Z coordinates.
    same_storm_footprint = ("StormWeatherPhase" in (baseline / "volume.glsl").read_text()) == (
        "StormWeatherPhase" in (folder / "volume.glsl").read_text())
    random_weather = weather.copy()
    if not same_storm_footprint:
        random_weather[..., 2] = 0.
    for sea in (63., -40., 4000.):
        for label, shape in (("pattern", patterned), ("maximum", bright)):
            compare(f"density_{label}_sea_{int(sea)}", "density", points, random_weather, shape,
                    {"SeaLevel": sea, **impulse_uniforms}, calls=sea == 63.)
    compare("lighting_primary_and_five_shadow_samples", "lighting", points[:8], random_weather[:8], bright,
            impulse_uniforms, calls=True)

    point = lambda y: np.array([[[0., y, 0., 1.]]], np.float32)
    w = lambda value: np.array([[value]], np.float32)
    for name, y, wet in (("ordinary_lower_empty", 251., [.55, .3, 0., .5]),
                         ("ordinary_upper_empty", 1199., [.55, .3, 0., .5]),
                         ("storm_lower_empty", 231., [.9, .9, 1., .5])):
        result, calls = compare(name, "density", point(y), w(wet), bright, impulse_uniforms, calls=True)
        old, new = calls["baseline"][0, 0], calls["candidate"][0, 0]
        check(name + "_skips_two_patch_queries", old[0] == 2 and new[0] == 0,
              baseline=float(old[0]), candidate=float(new[0]))
        check(name + "_zero_density_skips_multiplicative_impulse", old[2] == 1 and new[2] == 0,
              baseline=float(old[2]), candidate=float(new[2]))
    result, calls = compare("storm_top_retains_overlapping_cirrus", "density", point(3029.),
                           w([.9, .9, 1., .5]), bright, calls=True)
    check("empty_storm_gate_does_not_remove_positive_cirrus", result["candidate"][0, 0, 0] > 0.,
          density=float(result["candidate"][0, 0, 0]))
    old, new = calls["baseline"][0, 0], calls["candidate"][0, 0]
    check("storm_top_skips_patch_but_keeps_other_layer_shape", old[0] == 2 and new[0] == 0 and new[1] > 0,
          baseline=old.tolist(), candidate=new.tolist())
    _, calls = compare("shadow_empty_layers", "lighting", point(650.), w([.55, .3, 0., .5]), bright,
                       impulse_uniforms, calls=True)
    old, new = calls["baseline"][0, 0], calls["candidate"][0, 0]
    check("shadow_loop_retains_all_five_density_queries", old[3] == 6 and new[3] == 6,
          baseline=float(old[3]), candidate=float(new[3]))
    check("shadow_loop_reduces_patch_queries_without_fewer_samples", new[0] < old[0],
          baseline=float(old[0]), candidate=float(new[0]))

    # Actual full integrators include all weather functions, rain, shadow samples,
    # ray steps, jitter and moments. The candidate changes no integration inputs.
    trace_cases = [("ordinary", 650., [.55, .3, .5, .5], 0),
                   ("storm", 1500., [.9, .9, .5, .5], 0),
                   ("stratus", 500., [.4, .95, .1, .5], 0),
                   ("cirrus", 3120., [.4, .9, .5, .5], 0),
                   ("low_fog", 80., [.4, .95, .5, .5], 0),
                   ("rain", 100., [.9, .9, .5, .5], 0),
                   ("impulses", 650., [.9, .9, .5, .5], 8)]
    clear = np.ones((16, 32), np.float32)
    inverse = np.linalg.inv(perspective(near=.05, far=30000, aspect=2))
    for name, y, weather_texel, impulses in trace_cases:
        field = gl.texture3d(np.full((4, 4, 4, 4), weather_texel, np.float32))
        tex = {"SceneDepth": clear, "FarDepth": clear, "DhDepth": clear, "Noise": field, "Shape": bright}
        uni = {**common, **(impulse_uniforms if impulses else {}), "InverseProjection": inverse,
               "InverseView": np.eye(4), "Camera": [0., y, 0.], "HasFar": 0, "HasDh": 0,
               "Resolution": [32., 16.], "FullResolution": 1, "Frame": 7., "SampleOffset": [1., 0.]}
        outputs = {v: gl.draw(programs[v]["cumulus"], 32, 16, tex, uni, outputs=2) for v in versions}
        ce = float(np.max(np.abs(outputs["baseline"][0] - outputs["candidate"][0])))
        me = float(np.max(np.abs(outputs["baseline"][1] - outputs["candidate"][1])))
        finite = all(np.isfinite(x).all() for out in outputs.values() for x in out)
        check("full_trace_" + name + "_unchanged", finite and ce <= 3e-6 and me <= .002,
              colour_error=ce, metadata_error=me, finite=bool(finite),
              max_alpha=float(outputs["baseline"][0][..., 3].max()))
        comparisons.append({"name": "full_trace_" + name, "max_component_error": ce, "max_metadata_error": me})

    # Negative control deliberately moves only the new predicate far enough to
    # delete a known dense ordinary body; A/B equality must catch this mutation.
    mutated = fragment(folder, "density").replace("return !(envelope + 0.0001 < 1.0 - maximumCoverage);", "return false;")
    if mutated == fragment(folder, "density"):
        check("negative_control_detects_overaggressive_layer_gate", False, reason="candidate gate absent")
    else:
        bad = gl.program(vertex, mutated, "negative overaggressive gate")
        tex = {"ProbePoints": point(650.), "ProbeWeather": w([.55, .3, 0., .5]), "Noise": noise, "Shape": bright}
        actual = gl.draw(programs["candidate"]["density"], 1, 1, tex, common)
        wrong = gl.draw(bad, 1, 1, tex, common)
        check("negative_control_detects_overaggressive_layer_gate", float(actual[0, 0, 0]) > .1 and
              float(np.max(np.abs(actual-wrong))) > .1, candidate=float(actual[0, 0, 0]), mutant=float(wrong[0, 0, 0]))

    after = {str(p.relative_to(root)): hashlib.sha256(p.read_bytes()).hexdigest()
             for p in sorted(folder.glob("*")) if p.is_file()}
    # Concurrent agents may change other cloud stages. This probe's production
    # dependencies are only these includes and cumulus entry, which must stay fixed.
    dependencies = ["volume.glsl", "depth.glsl", "disturbance.glsl", "storm_light.glsl", "cumulus.frag", "cumulus.vert"]
    check("tested_density_dependencies_unchanged_during_run",
          all(captured[str(SHADERS / name)] == after[str(SHADERS / name)] for name in dependencies))
    return {"kind": "native_production_cloud_density_equivalence", "renderer": gl.renderer,
            "gl_version": gl.version, "passed": sum(t["passed"] for t in tests),
            "failed": sum(not t["passed"] for t in tests), "tests": tests,
            "comparisons": comparisons, "logical_call_witnesses": witnesses,
            "randomized_density_field": "all layers" if same_storm_footprint else "nonstorm layers",
            "source_sha256": {str(SHADERS / name): captured[str(SHADERS / name)] for name in dependencies},
            "probe_sha256": hashlib.sha256(Path(__file__).read_bytes()).hexdigest(),
            "bound": "ordinary c<=.34*cover; storm c<=.32*cover and c^e<=1-e+e*c for c in[0,1], e in[.65,1]; .0001 envelope guard retains float boundary cases",
            "limits": ["Controlled textures, not captured game weather assets or artistic acceptance.",
                       "Software native GL correctness; not player GPU time, FPS or Forge integration.",
                       "Logical call counts do not prove compiled instructions or physical texture transactions."]}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=ROOT)
    parser.add_argument("--baseline-shaders", type=Path, required=True)
    parser.add_argument("--report", type=Path)
    args = parser.parse_args()
    report = execute(args.root.resolve(), args.baseline_shaders.resolve())
    if args.report:
        args.report.parent.mkdir(parents=True, exist_ok=True)
        args.report.write_text(json.dumps(report, indent=2) + "\n")
    print(json.dumps({"passed": report["passed"], "failed": report["failed"],
                      "failures": [t for t in report["tests"] if not t["passed"]],
                      "max_component_error": max(c["max_component_error"] for c in report["comparisons"]),
                      "renderer": report["renderer"]}, indent=2))
    return 1 if report["failed"] else 0


if __name__ == "__main__":
    raise SystemExit(main())
