#!/usr/bin/env python3
"""Real-GL near-region acceptance driven by actual production Java policy output.

near_flight_wiring_probe compiles the real motion class and actual Mesh routing
statements. Its emitted square and PRIME uniforms drive these complete shaders.
Vanilla coverage, including the outer 16..32 chunk range, uses the shared unit-6
atlas with legacy FarNearOrigin disabled. Historical bit-mask cases are separate.
An isolated near-object depth fixture checks actual PRIME + mesh depth testing.
"""
from pathlib import Path
import argparse
import ctypes as C
from functools import lru_cache
import hashlib
import json
import subprocess
import sys

import numpy as np

from coverage_gpu import atlas
from gl_harness import GL, depth_for
from mesh_probe import VERTEX, render_probe
from water_prime_probe import COMPOSITE, COVER, MESH, bind, native, programs


ROOT = Path(__file__).resolve().parents[3]


@lru_cache(maxsize=4)
def production_near_fixture(root):
    """Use the real near sampler's output; never silently substitute hand data."""
    script = Path(__file__).with_name("near_coverage_probe.py")
    result = subprocess.run([sys.executable, str(script), "--root", str(root)],
                            text=True, capture_output=True)
    if result.returncode:
        raise RuntimeError("Production near-coverage fixture failed:\n" + result.stdout + result.stderr)
    report = json.loads(result.stdout)
    rectangles = report["gpu_fixture_rectangles"]
    if report["failed"] or len(rectangles) % 3:
        raise AssertionError("Invalid production near-coverage fixture")
    cells = set()
    for i in range(0, len(rectangles), 3):
        x, z, width = rectangles[i:i + 3]
        if width < 16 or width % 16 or x % 16 or z % 16:
            raise AssertionError("Near-coverage fixture must have aligned world rectangles")
        for cz in range(z // 16, (z + width) // 16):
            for cx in range(x // 16, (x + width) // 16):
                cells.add((cx, cz))
    return report, tuple(sorted(cells))


def near_mask(cells=(), origin=(-256., -256.)):
    rows = [0] * 32
    for x, z in cells:
        rows[z] |= 1 << x
    rows = [n if n < 1 << 31 else n - (1 << 32) for n in rows]
    return {"FarNearOrigin": (*origin, 1.),
            **{f"FarNear{i}": tuple(rows[i * 4:i * 4 + 4]) for i in range(8)}}


def object_pipeline(gl, prime, mesh, *, target_distance, policy, object_depth=True,
                    loaded_half_override=None, square_override=None):
    """Use real depth test; only an entity-like centre pixel has scene geometry."""
    w = h = 9
    gl.glActiveTexture(0x84C0)
    fbo = C.c_uint()
    gl.glGenFramebuffers(1, C.byref(fbo))
    gl.glBindFramebuffer(0x8D40, fbo.value)
    color = gl.texture(np.zeros((h, w, 4), np.float32))
    gl.glFramebufferTexture2D(0x8D40, 0x8CE0, 0x0DE1, color, 0)
    attachments = (C.c_uint * 1)(0x8CE0)
    gl.glDrawBuffers(1, attachments)
    depth = C.c_uint()
    gl.glGenTextures(1, C.byref(depth))
    gl.glBindTexture(0x0DE1, depth.value)
    gl.glTexImage2D(0x0DE1, 0, 0x8CAC, w, h, 0, 0x1902, 0x1406, None)
    for key in (0x2800, 0x2801):
        gl.glTexParameteri(0x0DE1, key, 0x2600)
    gl.glFramebufferTexture2D(0x8D40, 0x8D00, 0x0DE1, depth.value, 0)
    if gl.glCheckFramebufferStatus(0x8D40) != 0x8CD5:
        raise AssertionError("Incomplete near-flight depth fixture")
    gl.glViewport(0, 0, w, h)
    gl.glDepthMask(1)
    gl.glColorMask(1, 1, 1, 1)
    gl.glClearDepth(1.)
    gl.glClearColor(0., 0., 0., 0.)
    gl.glClear(0x0100 | 0x4000)
    gl.glEnable(0x0B71)
    gl.glDepthFunc(0x0201)
    gl.glColorMask(0, 0, 0, 0)

    scene = np.ones((h, w), np.float32)
    if object_depth:
        scene[4, 4] = depth_for(100., .05, 1024.)
    mc = gl.texture(scene)
    dh = gl.texture(np.ones_like(scene))
    loaded_half = policy["loaded_half_ground"] if loaded_half_override is None else loaded_half_override
    square = tuple(map(float, policy["square"])) if square_override is None else square_override
    bind(gl, prime, {"Mc": mc, "Dh": dh}, {
        "FarScene": (.05, 1024., 0., 100000.), "FarBias": (1.5, .002, 0., .002),
        "FarProj": (1., 1., 1., 100000.), "FarYield": (1., 0., 0., float(loaded_half)),
        "FarUp": (0., 1., 0., 0.), "FarEmptyGap": 0., "FarDhYield": 0.,
    })
    gl.glDrawArrays(0x0004, 0, 3)
    gl.glFinish()
    primed = np.empty((h, w), np.float32)
    gl.glReadPixels(0, 0, w, h, 0x1902, 0x1406, primed.ctypes.data)

    flat = gl.texture(np.ones((2, 2, 4), np.float32))
    dark = gl.texture(np.zeros((2, 2, 4), np.float32))
    integer = gl.texture_int(np.zeros((2, 1, 4), np.int32))[1]
    bind(gl, mesh, {"Sampler0": flat, "Sampler1": dark, "Sampler2": flat, "DhDepth": dh,
                   "McDepth": mc, "MacroMap": flat, "FarDhCoverage": integer}, {
        "ProbeXZ": (8., 8.), "ProbeWater": 0.,
        "ProbeWindowDepth": float(depth_for(target_distance, 1., 100000.)),
        "FarPass": 1., "FarWaterDiag": 6., "FarVanillaSquare": square,
        "FarDh": (0., 0., 0., 0.), "FarDhCoverageLevels": 0,
        **near_mask(), "FarNearOrigin": (0., 0., 0.),
    })
    gl.glColorMask(1, 1, 1, 1)
    gl.glDepthFunc(0x0203)
    gl.glDrawArrays(0x0004, 0, 3)
    gl.glFinish()
    rgba = np.empty((h, w, 4), np.float32)
    gl.glReadBuffer(0x8CE0)
    gl.glReadPixels(0, 0, w, h, 0x1908, 0x1406, rgba.ctypes.data)
    gl.glDisable(0x0B71)
    error = gl.glGetError()
    if error:
        raise AssertionError(f"OpenGL error: 0x{error:x}")
    return primed, rgba


def execute(root, wiring=None):
    if wiring is None:
        from near_flight_wiring_probe import collect_wiring
        wiring = collect_wiring(root)
    policies = wiring["cases"]
    near_producer, near_world_cells = production_near_fixture(Path(root).resolve())
    sources = {name: (root / name).read_text() for name in (COMPOSITE, COVER, MESH)}
    gl = GL()
    for name, result, arguments in (
        ("glEnable", None, [C.c_uint]), ("glDepthFunc", None, [C.c_uint]),
        ("glDepthMask", None, [C.c_ubyte]), ("glColorMask", None, [C.c_ubyte] * 4),
        ("glClearDepth", None, [C.c_double]),
    ):
        native(gl, name, result, arguments)
    fragment = gl.program(VERTEX, sources[MESH], "actual near-flight FarMesh fragment")
    prime, mesh, _ = programs(gl, sources)
    tests = []
    historical = []

    def check(name, *, policy_name="fast_horizontal", cell=(0, 0), world_point=None,
              hidden=False, water=False, covered=(), coverage_source="none", levels=1, legacy=(),
              fallback=None, route="composite", from_near_producer=False):
        policy = policies[policy_name]
        camera_x, _, camera_z = policy["camera"]
        ccx, ccz = int(np.floor(camera_x / 16)), int(np.floor(camera_z / 16))
        occupied = tuple((x - ccx, z - ccz) for x, z in near_world_cells) if from_near_producer else covered
        minimum_x = min((-32, *(x for x, z in occupied)))
        minimum_z = min((-32, *(z for x, z in occupied)))
        maximum_x = max((31, *(x for x, z in occupied)))
        maximum_z = max((31, *(z for x, z in occupied)))
        cells = np.zeros((maximum_z - minimum_z + 1, maximum_x - minimum_x + 1), np.int32)
        for x, z in occupied:
            cells[z - minimum_z, x - minimum_x] = 1
        texture = atlas(gl, [{"minimum": (ccx + minimum_x, ccz + minimum_z), "shift": 0,
                             "channel": 1 if from_near_producer else 0, "cells": cells}])
        wx, wz = world_point if world_point is not None else ((ccx + cell[0]) * 16 + 1., (ccz + cell[1]) * 16 + 1.)
        pixel = render_probe(gl, fragment, (wx - camera_x, wz - camera_z), water=water,
            textures={"Unused4": np.zeros((1, 1), np.float32), "Unused5": np.zeros((1, 1), np.float32),
                      "FarDhCoverage": texture},
            uniforms={"FarVanillaSquare": tuple(map(float, policy["square"])),
                      "FarDhOwnershipRadius": 2048.,
                      "FarDhCoverageLevels": levels, "FarDhCoverageCameraCell": (ccx, ccz),
                      "FarDhCoverageCameraFraction": (camera_x - ccx * 16, camera_z - ccz * 16),
                      "FarPass": (2. if water else 1.) if route == "composite" else 0.,
                      "FarMode": 1. if route == "pack" else 0.,
                      **near_mask(legacy),
                      "FarNearOrigin": fallback if fallback is not None else ((-256., -256., 1.) if legacy else (0., 0., 0.))})
        expected = 0. if hidden else 1.
        result = {"name": name, "passed": bool(np.isfinite(pixel).all() and float(pixel[3]) == expected),
                  "expected_alpha": expected, "actual_alpha": float(pixel[3]), "policy_case": policy_name,
                  "coverage_fixture_source": coverage_source, "route": route,
                  "coverage_from_production_near_sampler": from_near_producer}
        (historical if legacy else tests).append(result)

    expected_exclusion = {
        "slow_initial": True, "configured_off": False, "fast_horizontal": False,
        "fast_vertical": False, "server_fast": False, "slow_hold": False,
        "stopped_after_hold": True, "fast_latch_after_server_stops": False,
        "next_frame_after_server_stops": True, "slow_latch_after_server_starts": True,
        "next_frame_after_server_starts": False, "world_reset": True, "camera_entity_reset": True,
    }
    for policy_name, hidden in expected_exclusion.items():
        for water in (False, True):
            material = "water" if water else "ground"
            check(policy_name + "_unknown_near_" + material, policy_name=policy_name, hidden=hidden, water=water)
    for policy_name in ("slow_initial", "fast_horizontal"):
        for cell, location in (((0, 0), "inside_16"), ((24, 0), "outer_24"),
                               ((-31, 0), "outer_negative_31"), ((32, 0), "outer_positive_32")):
            check(policy_name + "_actual_vanilla_atlas_" + location + "_hides_old_hill", policy_name=policy_name,
                  cell=cell, from_near_producer=True, coverage_source="vanilla_ground", hidden=True)
        check(policy_name + "_actual_DH_atlas_hides_old_hill", policy_name=policy_name,
              covered=((0, 0),), coverage_source="DH_ground", hidden=True)
    check("fast_actual_vanilla_atlas_does_not_claim_missing_neighbor", cell=(1, 0),
          from_near_producer=True, coverage_source="vanilla_ground")
    check("actual_near_sampler_unloaded_column_remains_unowned", cell=(2, 0), policy_name="configured_off",
          from_near_producer=True, coverage_source="vanilla_ground")
    check("fast_actual_DH_atlas_does_not_claim_missing_neighbor", cell=(1, 0),
          covered=((0, 0),), coverage_source="DH_ground")
    check("unavailable_capture_is_distinct_from_valid_empty_atlas", levels=-1, hidden=True)
    check("fast_negative_owned_atlas_column_still_hidden", world_point=(-.001, -.001),
          covered=((-1, -1),), coverage_source="atlas_boundary_fixture", hidden=True)
    check("fast_negative_atlas_column_upper_boundary_is_unowned", world_point=(0., -.001),
          covered=((-1, -1),), coverage_source="atlas_boundary_fixture")
    check("fast_outer_32_atlas_last_interior_is_hidden", world_point=(511.999, 1.),
          covered=((31, 0),), coverage_source="atlas_boundary_fixture", hidden=True)
    check("fast_fixture_extent_at_32_is_unowned", world_point=(512., 1.),
          covered=((31, 0),), coverage_source="atlas_boundary_fixture")
    check("slow_square_last_interior_point_stays_hidden", world_point=(511.999, 1.), policy_name="slow_initial", hidden=True)
    check("slow_square_half_open_outer_boundary_stays_visible", world_point=(512., 1.), policy_name="slow_initial")

    # A failed near lookup has bounded uncertainty. Use the real configured-off
    # policy (identical with old/new routing) to isolate negative-z fallback from
    # the optional nominal-radius rule. Rectangle: [-32,32) x [-48,16).
    fallback = (-32., -48., -64.)
    for route in ("composite", "legacy", "pack"):
        for water in (False, True):
            material = "water" if water else "ground"
            common = {"policy_name": "configured_off", "water": water,
                      "fallback": fallback, "route": route, "coverage_source": "near_lookup_failure"}
            check("near_failure_" + route + "_" + material + "_inside_held",
                  world_point=(-16., -16.), hidden=True, **common)
            check("near_failure_" + route + "_" + material + "_outside_kept",
                  world_point=(64., 0.), **common)
            check("near_failure_" + route + "_" + material + "_valid_DH_outside_still_owns",
                  world_point=(65., 1.), covered=((4, 0),), hidden=True,
                  **{**common, "coverage_source": "near_lookup_failure_plus_valid_DH"})
            check("near_failure_" + route + "_" + material + "_DH_missing_neighbor_still_draws",
                  world_point=(81., 1.), covered=((4, 0),),
                  **{**common, "coverage_source": "near_lookup_failure_plus_valid_DH"})
    for water in (False, True):
        material = "water" if water else "ground"
        common = {"policy_name": "configured_off", "water": water, "fallback": fallback,
                  "coverage_source": "near_lookup_failure"}
        for label, point, hidden in (
            ("negative_minimum_inclusive", (-32., -48.), True),
            ("negative_x_minimum_minus_epsilon", (-32.001, -16.), False),
            ("negative_z_minimum_minus_epsilon", (-16., -48.001), False),
            ("last_interior_corner", (31.999, 15.999), True),
            ("x_maximum_exclusive", (32., 0.), False),
            ("z_maximum_exclusive", (0., 16.), False),
        ):
            check("near_failure_" + material + "_" + label, world_point=point, hidden=hidden, **common)
        check("near_failure_" + material + "_no_DH_inside_held", world_point=(-16., -16.),
              levels=0, hidden=True, **common)
        check("near_failure_" + material + "_no_DH_outside_kept", world_point=(64., 0.),
              levels=0, **common)

    # The live near collector now keeps FarNearOrigin disabled. These isolated
    # compatibility cases are not evidence of current vanilla collection.
    check("historical_bit_negative_column", policy_name="server_fast", world_point=(-.001, -.001),
          legacy=((15, 15),), hidden=True, levels=0, coverage_source="historical_legacy_bits")
    check("historical_bit_negative_boundary", policy_name="server_fast", world_point=(0., -.001),
          legacy=((15, 15),), levels=0, coverage_source="historical_legacy_bits")
    check("historical_bit31_last_row", policy_name="server_fast", world_point=(255.999, 255.999),
          legacy=((31, 31),), hidden=True, levels=0, coverage_source="historical_legacy_bits")
    check("historical_bit_outer_boundary", policy_name="server_fast", world_point=(256., 255.999),
          legacy=((31, 31),), levels=0, coverage_source="historical_legacy_bits")

    for name, target, object_present, center_alpha in (
        ("fast_sky_has_no_fabricated_column_owner", 200., False, 1.),
        ("fast_near_object_occludes_only_its_own_pixel", 200., True, 0.),
        ("fast_aircraft_pixel_does_not_erase_nearer_terrain", 50., True, 1.),
    ):
        primed, rgba = object_pipeline(gl, prime, mesh, target_distance=target,
                                      policy=policies["fast_horizontal"], object_depth=object_present)
        neighbors = np.delete(rgba[..., 3].reshape(-1), 40)
        passed = bool(np.isfinite(primed).all() and np.isfinite(rgba).all()
                      and float(rgba[4, 4, 3]) == center_alpha and np.all(neighbors == 1.) and np.all(primed > 0.))
        tests.append({"name": name, "passed": passed, "center_alpha": float(rgba[4, 4, 3]),
                      "minimum_neighbor_alpha": float(neighbors.min()), "center_primed_depth": float(primed[4, 4])})

    # Show why disabling only the square is insufficient; this is a diagnosis
    # control, not desired fast-mode behavior or a passing fix assertion.
    primed, rgba = object_pipeline(gl, prime, mesh, target_distance=50., policy=policies["fast_horizontal"],
                                  loaded_half_override=256., square_override=(256., 0., 0., 0.))
    diagnostic = {"name": "old_loaded_radius_zero_still_rejects_foreground_after_square_disabled",
                  "center_primed_depth": float(primed[4, 4]), "foreground_alpha": float(rgba[4, 4, 3])}
    return {"kind": "near_flight_actual_Java_to_real_GL_acceptance",
            "scope": "actual_motion_and_Mesh_routing_emit_uniforms_for_complete_production_shaders;_coverage_geometry_is_controlled_fixture",
            "baseline_mesh_routing": wiring["baseline_mesh_routing"],
            "java_wiring_checks": wiring["checks"], "java_wiring_failed_checks": wiring["failed_checks"],
            "java_source_sha256": wiring["source_sha256"],
            "near_coverage_producer": near_producer,
            "renderer": gl.renderer, "version": gl.version, "tests": tests, "old_route_control": diagnostic,
            "passed": sum(t["passed"] for t in tests), "failed": sum(not t["passed"] for t in tests),
            "historical_bit_contract": {"tests": historical, "passed": sum(t["passed"] for t in historical),
                                        "failed": sum(not t["passed"] for t in historical)},
            "source_sha256": {name: hashlib.sha256(text.encode()).hexdigest() for name, text in sources.items()}}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=ROOT)
    parser.add_argument("--report", type=Path)
    args = parser.parse_args()
    report = execute(args.root)
    text = json.dumps(report, indent=2)
    if args.report:
        args.report.write_text(text + "\n")
    print(text)
    return 1 if (report["failed"] or report["java_wiring_failed_checks"] or report["historical_bit_contract"]["failed"]) else 0


if __name__ == "__main__":
    raise SystemExit(main())
