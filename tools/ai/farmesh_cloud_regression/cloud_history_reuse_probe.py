#!/usr/bin/env python3
"""Reproduce a rejected R3 history experiment from its frozen archive.

Select --candidate array-cache or --candidate aggregate explicitly. Neither
candidate is production code. This entry point never treats the restored
production resolve shader as a candidate; it stages archived sources in a
temporary tree and executes that candidate's original, hash-checked probe.
Software GL timing is a screening result, not game FPS or target-GPU evidence.
"""
from __future__ import annotations

import argparse
import hashlib
import importlib.machinery
import importlib.util
import json
from pathlib import Path
import tempfile


HERE = Path(__file__).resolve().parent
ARCHIVE = HERE / "fixtures/cloud_history_r3"
RELATIVE = Path("src/main/resources/assets/radaraddon/shaders/cloud")
CANDIDATES = ("array-cache", "aggregate")


def checked_bytes(path, recorded):
    data = path.read_bytes()
    if (len(data) != recorded["bytes"]
            or hashlib.sha256(data).hexdigest() != recorded["sha256"]):
        raise ValueError(f"Archived experiment input differs from its recorded bytes: {path}")
    return data


def stage_candidate(baseline, candidate, destination):
    """Validate archived inputs and build a disposable source tree, without GL."""
    manifest = json.loads((ARCHIVE / "manifest.json").read_text())
    for name, recorded in manifest["harnesses"].items():
        checked_bytes(HERE / name, recorded)
    entry = manifest["candidates"][candidate]
    for name in (entry["shader"], entry["probe"], entry["report"]):
        checked_bytes(ARCHIVE / name, manifest["files"][name])
    folder = destination / RELATIVE
    folder.mkdir(parents=True)
    for name, recorded in manifest["baseline"]["files"].items():
        (folder / name).write_bytes(checked_bytes(baseline / RELATIVE / name, recorded))
    (folder / "resolve.frag").write_bytes(
        checked_bytes(ARCHIVE / entry["shader"], manifest["files"][entry["shader"]]))
    return manifest, entry


def load_probe(candidate, entry):
    path = ARCHIVE / entry["probe"]
    name = "archived_cloud_history_" + candidate.replace("-", "_")
    loader = importlib.machinery.SourceFileLoader(name, str(path))
    spec = importlib.util.spec_from_loader(name, loader)
    module = importlib.util.module_from_spec(spec)
    loader.exec_module(module)
    return module


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--candidate", choices=CANDIDATES, required=True,
                        help="Explicitly choose a rejected archived experiment.")
    parser.add_argument("--baseline", type=Path, required=True,
                        help="Source checkout matching the recorded c088 baseline bytes.")
    parser.add_argument("--report", type=Path)
    parser.add_argument("--timing", action="store_true")
    args = parser.parse_args()
    baseline = args.baseline.resolve(strict=True)
    with tempfile.TemporaryDirectory(prefix="radaraddon-rejected-history-") as temporary:
        root = Path(temporary)
        manifest, entry = stage_candidate(baseline, args.candidate, root)
        probe = load_probe(args.candidate, entry)
        result = probe.execute(root, baseline, args.timing)
    result["experiment"] = {
        "candidate": args.candidate,
        "status": entry["status"],
        "production_shader_tested": False,
        "baseline_commit": manifest["baseline"]["commit"],
        "archived_original_report": entry["report"],
        "original_assertions": entry["assertions"],
        "reason_withdrawn": entry["reason"],
    }
    if args.report:
        args.report.parent.mkdir(parents=True, exist_ok=True)
        args.report.write_text(json.dumps(result, indent=2) + "\n")
    print(json.dumps({key: result[key] for key in (
        "experiment", "passed", "assertions", "failed_checks", "negative_control", "timing"
    )}, indent=2))
    if not result["passed"]:
        raise SystemExit(1)


if __name__ == "__main__":
    main()
