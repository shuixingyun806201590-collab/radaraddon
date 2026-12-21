#!/usr/bin/env python3
"""Execute the production FarMesh fragment shader against a DH ownership atlas."""
from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path
import sys

import numpy as np

from gl_harness import GL
from mesh_probe import VERTEX, render_probe


def atlas(gl, levels):
    width = max(len(levels), *(len(level["cells"][0]) for level in levels), 1)
    height = 2 + sum(len(level["cells"]) for level in levels)
    data = np.zeros((height, width, 4), np.int32)
    row = 2
    for i, level in enumerate(levels):
        cells = np.asarray(level["cells"], dtype=np.int32)
        h, w = cells.shape
        data[0, i] = (*level["minimum"], level["shift"], row)
        data[1, i] = (w, h, 0, 0)
        data[row:row+h, :w, level.get("channel", 0)] = cells
        row += h
    return gl.texture_int(data)


def execute(root):
    fragment_file = root / "src/main/resources/assets/radaraddon/shaders/core/far_mesh.fsh"
    source = fragment_file.read_text()
    gl = GL()
    program = gl.program(VERTEX, source, "actual FarMesh coverage fragment")
    results = []
    local_atlas = atlas(gl, [{"minimum": (0, 0), "shift": 0, "cells": [[1, 0], [1, 1]]}])
    shadow = gl.texture_int(np.zeros((1, 1, 4), np.int32))

    def check(name, xz, hidden, *, water=False, camera=(0, 0), fraction=(0., 0.),
              texture=local_atlas, level_count=1, extra=None):
        pixel = render_probe(gl, program, xz, water=water,
            textures={"UnusedCoverageUnit4": np.zeros((1, 1), np.float32),
                      "UnusedCoverageUnit5": np.zeros((1, 1), np.float32), "FarDhCoverage": texture,
                      "FarObjectShadow": shadow},
            uniforms={"FarDhCoverageLevels": level_count, "FarDhOwnershipRadius": 1000000.,
                      "FarDhCoverageCameraCell": tuple(map(int, camera)),
                      "FarDhCoverageCameraFraction": tuple(map(float, fraction)), **(extra or {})})
        expected = 0.0 if hidden else 1.0
        results.append({"name": name, "passed": bool(np.isfinite(pixel).all() and abs(float(pixel[3])-expected) < 1e-6),
                        "expected_alpha": expected, "actual_alpha": float(pixel[3])})

    check("dh_column_hides_ground_even_with_sky_depth", (1., 1.), True)
    check("dh_column_hides_water_even_with_sky_depth", (1., 1.), True, water=True)
    check("missing_neighbor_remains_visible", (16., 1.), False)
    check("last_subpixel_inside_16_block_cell_is_hidden", (15.999, 1.), True)
    check("exact_16_block_boundary_uses_next_cell", (16., 1.), False)
    check("exact_32_block_extent_is_outside", (32., 17.), False)
    check("negative_epsilon_is_not_truncated_into_positive_cell", (-.001, 1.), False)
    check("ground_legacy_path_obeys_same_ownership", (1., 1.), True, extra={"FarPass": 0.})
    check("ground_shaderpack_path_obeys_same_ownership", (1., 1.), True, extra={"FarMode": 1.})
    check("water_legacy_path_obeys_same_ownership", (1., 1.), True, water=True, extra={"FarPass": 0.})

    negative = atlas(gl, [{"minimum": (-2, -2), "shift": 0, "cells": [[1, 0], [0, 1]]}])
    check("negative_world_cell_is_hidden", (-.001, -.001), True, texture=negative)
    check("negative_world_minimum_is_inclusive", (-32., -32.), True, texture=negative)
    check("negative_world_minimum_minus_epsilon_is_outside", (-32.001, -32.), False, texture=negative)
    check("negative_world_maximum_is_exclusive", (0., -.001), False, texture=negative)
    # camera = (-0.25, -0.75) -> cells(-1,-1), positive fraction(15.75,15.25)
    check("negative_camera_fraction_keeps_same_world_column", (0., 0.), True,
          texture=negative, camera=(-1, -1), fraction=(15.75, 15.25))
    check("negative_camera_crossing_zero_reaches_unowned_column", (.25, .75), False,
          texture=negative, camera=(-1, -1), fraction=(15.75, 15.25))

    distant = atlas(gl, [{"minimum": (1875000, -1875001), "shift": 0, "cells": [[1, 0]]}])
    check("far_world_origin_preserves_fractional_position", (.001, .001), True,
          texture=distant, camera=(1875000, -1875001), fraction=(.125, 15.75))
    check("far_world_origin_preserves_16_block_boundary", (15.875, .001), False,
          texture=distant, camera=(1875000, -1875001), fraction=(.125, 15.75))

    lods = atlas(gl, [
        {"minimum": (-2, -2), "shift": 0, "cells": [[1, 0], [0, 0]]},
        {"minimum": (0, 0), "shift": 2, "cells": [[1, 0], [0, 0]]},
        {"minimum": (-4, -4), "shift": 1, "cells": [[0, 0, 0], [0, 1, 0], [0, 0, 0]]},
    ])
    check("coarse_lod_covers_last_base_cell", (63.999, 63.999), True, texture=lods, level_count=3)
    check("coarse_lod_boundary_preserves_missing_neighbor", (64., 1.), False, texture=lods, level_count=3)
    check("overlapping_lods_form_union", (-31., -31.), True, texture=lods, level_count=3)
    check("later_lod_can_own_a_fine_missing_cell", (-1., -1.), True, texture=lods, level_count=3)
    check("no_lod_owns_negative_gap", (-33., 1.), False, texture=lods, level_count=3)

    check("zero_levels_preserves_terrain", (1., 1.), False, level_count=0)
    check("zero_levels_preserves_water", (1., 1.), False, level_count=0, water=True)
    check("missing_active_dh_coverage_fails_closed_for_ground", (10000., 10000.), True, level_count=-1)
    check("missing_active_dh_coverage_fails_closed_for_water", (-10000., -10000.), True, level_count=-1, water=True)
    # The archived baseline contract covers only the original 27 ownership
    # probes. The later pass and distance checks exercise different rules.
    original_checks = len(results)
    # Mixed parts enter both composite passes. Exercise their early rejects
    # on an otherwise visible column, including the one-chunk overlap.
    for water in (False, True):
        for observed in (False, True):
            name = f"early_water{water}_observed{observed}"
            square = {"FarObject": float(observed), "FarVanillaSquare": (64., 32., -8., 1.)}
            check(name + "_other_pass", (82., -8.), True, water=water,
                  extra={**square, "FarPass": 1. if water else 2.})
            check(name + "_loaded", (79.99, -8.), True, water=water, extra=square)
            check(name + "_overlap", (80., -8.), False, water=water, extra=square)
            check(name + "_legacy", (79.99, -8.), False, water=water, extra={**square, "FarPass": 0.})
            backfill = {**square, "FarVanillaSquare": (64., 32., -8., 0.)}
            check(name + "_backfill", (79.99, -8.), False, water=water, extra=backfill)
            check(name + "_backfill_owned", (1., 1.), True, water=water, extra=backfill)

    # Same stored coverage, only the live DH option changes. Both land and water
    # must return outside the cap; vanilla proof must survive that same change.
    broad = atlas(gl, [{"minimum": (-128, -128), "shift": 8, "cells": [[1]]}])
    local = atlas(gl, [{"minimum": (-128, -128), "shift": 8, "cells": [[1]], "channel": 1}])
    for water in (False, True):
        for distance, hidden in ((1087.9, True), (1088., False), (1200., False)):
            check(f"radius68_{distance}_water{water}", (distance, 0.), hidden,
                  water=water, texture=broad, extra={"FarDhOwnershipRadius": 68.*16.})
        check(f"reduce_radius_releases_old_coverage_water{water}", (1200., 0.), False,
              water=water, texture=broad, extra={"FarDhOwnershipRadius": 32.*16.})
        check(f"increase_radius_claims_existing_coverage_water{water}", (1200., 0.), True,
              water=water, texture=broad, extra={"FarDhOwnershipRadius": 128.*16.})
        check(f"vanilla_proof_not_limited_by_dh_water{water}", (1200., 0.), True,
              water=water, texture=local, extra={"FarDhOwnershipRadius": 16.})
        check(f"unknown_radius_does_not_hide_water{water}", (1., 0.), False,
              water=water, texture=broad, extra={"FarDhOwnershipRadius": 0.})
    return {"kind": "isolated_production_fragment_DH_ownership_GPU_regression",
            "renderer": gl.renderer, "version": gl.version, "tests": results, "original_checks": original_checks,
            "source_sha256": hashlib.sha256(fragment_file.read_bytes()).hexdigest(),
            "passed": sum(x["passed"] for x in results), "failed": sum(not x["passed"] for x in results)}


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
        # The original shader has no DH world ownership: every would-be hidden
        # fragment remains visible, while the deliberately visible cases pass.
        original = report["tests"][:report["original_checks"]]
        expected = all(x["actual_alpha"] == 1.0 and
                       x["passed"] == (x["expected_alpha"] == 1.0) for x in original)
        return 0 if len(original) == 27 and sum(not x["passed"] for x in original) == 15 and expected else 1
    return 1 if report["failed"] else 0


if __name__ == "__main__":
    sys.exit(main())
