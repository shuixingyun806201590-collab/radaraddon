#!/usr/bin/env python3
"""Explicit reproduction of rejected R3 compositor candidates, not production CI.

Select --candidate a or b. The wrapper verifies the archived inputs and the fixed
c088 baseline, stages the selected shader in a temporary tree, and executes the
archived native-GL probe. It never replaces a production shader. Correctness and
source-operation counts do not establish a target-GPU or player-FPS improvement.
"""
from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path
import runpy
import shutil
import tempfile


HERE = Path(__file__).resolve().parent
ARCHIVE = HERE / "fixtures/cloud_composite_r3"
RELATIVE = Path("src/main/resources/assets/radaraddon/shaders/cloud")
BASE_COMMIT = "c088a4948d2b110c7bb6b8157166c9f70d392167"
BASE_COMPOSITE_SHA256 = "1930d2ffad639824a51cf89eaf906c17619fb1a85d513ce9703b735b0b701369"
CANDIDATES = {"a": "candidate-a.frag.txt", "b": "candidate-b.frag.txt"}


def sha256(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def verify_inputs(baseline):
    manifest = json.loads((ARCHIVE / "manifest.json").read_text())
    if manifest["baseline_commit"] != BASE_COMMIT:
        raise ValueError("Archive does not identify the required c088 baseline")
    baseline_hashes = manifest["baseline_source_sha256"]
    if baseline_hashes["composite.frag"] != BASE_COMPOSITE_SHA256:
        raise ValueError("Archive has a different baseline compositor hash")
    groups = ((baseline / RELATIVE, baseline_hashes),
              (ARCHIVE, manifest["archive_sha256"]),
              (HERE, manifest["harness_sha256"]))
    for folder, expected in groups:
        for name, digest in expected.items():
            path = folder / name
            if not path.is_file() or sha256(path) != digest:
                raise ValueError(f"Pinned input does not match SHA-256: {path}")
    return manifest


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--candidate", choices=tuple(CANDIDATES), required=True,
                        help="Explicitly choose a rejected archived candidate")
    parser.add_argument("--baseline", type=Path, required=True,
                        help="Unchanged source checkout of fixed c088a4948d2b")
    parser.add_argument("--report", type=Path)
    parser.add_argument("--timing", action="store_true")
    parser.add_argument("--compare-other", action="store_true",
                        help="Include the other archived candidate in the same --timing round")
    args = parser.parse_args()
    if args.compare_other and not args.timing:
        parser.error("--compare-other requires --timing")
    baseline = args.baseline.resolve()
    try:
        manifest = verify_inputs(baseline)
    except (ValueError, KeyError, OSError) as error:
        parser.error(str(error))
    archived_probe = ARCHIVE / manifest["probe_snapshot"]
    selected = ARCHIVE / CANDIDATES[args.candidate]
    other = ARCHIVE / CANDIDATES["b" if args.candidate == "a" else "a"]
    namespace = runpy.run_path(str(archived_probe), run_name="archived_composite_r3")
    with tempfile.TemporaryDirectory(prefix="cloud-composite-r3-rejected-") as scratch:
        candidate_root = Path(scratch)
        shader_folder = candidate_root / RELATIVE
        shader_folder.mkdir(parents=True)
        for name in manifest["baseline_source_sha256"]:
            shutil.copyfile(baseline / RELATIVE / name, shader_folder / name)
        shutil.copyfile(selected, shader_folder / "composite.frag")
        result = namespace["execute"](candidate_root, baseline, args.timing,
                                      other if args.compare_other else None)
    result["status"] = "rejected_not_production"
    result["archive_reproduction"] = {
        "candidate": args.candidate,
        "baseline_commit": BASE_COMMIT,
        "candidate_snapshot": str(selected),
        "other_snapshot": str(other) if args.compare_other else None,
        "entrypoint_sha256": sha256(Path(__file__)),
        "archive_manifest_sha256": sha256(ARCHIVE / "manifest.json"),
        "temporary_source_tree_removed": True,
        "production_source_written": False,
    }
    if args.report:
        args.report.parent.mkdir(parents=True, exist_ok=True)
        args.report.write_text(json.dumps(result, indent=2, allow_nan=False) + "\n")
    print(json.dumps({"status": result["status"], "candidate": args.candidate,
                      "passed": result["passed"], "failed": result["failed"],
                      "renderer": result["renderer"],
                      "max_component_error": max(c["max_component_error"] for c in result["cases"]),
                      "failures": [c for c in result["checks"] if not c["passed"]],
                      "timing": result["timing"]}, allow_nan=False))
    return int(result["failed"] != 0)


if __name__ == "__main__":
    raise SystemExit(main())
