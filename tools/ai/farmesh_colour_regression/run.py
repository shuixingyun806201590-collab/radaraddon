#!/usr/bin/env python3
"""Compile complete actual colour classes; compare exact outputs and real Java allocations.

This is an isolated CPU regression, not a Forge build, GPU test, game replay or FPS claim.
Supply a checkout of BASELINE_REF; no algorithm is extracted, rewritten, or substituted.
"""
from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path
import shutil
import statistics
import subprocess
import sys

from boundary_stubs import STUBS

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[2]
BASELINE_REF = "e52c57610489900b770c9147ffafee49d3c2769d"
BASELINE_COLOURS_SHA256 = "bc2b36149ddfb1010911104f155c0c0f086abb31f978380a6a4847fe8bb06a3b"
PACKAGE = "com/yourname/radaraddon/dhground/"
TARGET = PACKAGE + "client/DhGroundMeshColours.java"
SCRATCH = PACKAGE + "client/DhGroundColourScratch.java"
SOURCES = [TARGET] + [PACKAGE + name + ".java" for name in (
    "DhGroundTile", "DhGroundColours", "DhGroundMeshMath", "DhGroundFine", "DhGroundSplit",
    "client/DhGroundLook", "client/DhGroundPalette", "client/DhGroundAtlasSlots",
)]
MAIN = "com.yourname.radaraddon.dhground.client.ColourProbe"
JAVA_FLAGS = ["-Xms256m", "-Xmx256m", "-Xbatch", "-XX:-TieredCompilation", "-XX:CompileThreshold=100"]
ALLOCATION_BUDGET = 32768  # Fixed before running: old five-array payload alone is 33792 B.
MIN_SAVING = 25600  # Four eliminated temporary array payloads; headers are additional.
REPORT_CONTEXT: dict = {}  # Allows a failed gate to preserve all completed measurements.


def sha(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def run(command: list[str], log: Path) -> str:
    print("RUN", " ".join(command), flush=True)
    result = subprocess.run(command, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    log.write_text(result.stdout)
    print(result.stdout, end="", flush=True)
    if result.returncode:
        raise RuntimeError(f"exit {result.returncode}: {command}; see {log}")
    return result.stdout


def compile_sources(java: str, root: Path, destination: Path, source_target: bool) -> dict:
    source = destination / "src"
    classes = destination / "classes"
    if classes.exists():
        shutil.rmtree(classes)  # Generated classes only: no stale class can satisfy a rerun.
    source.mkdir(parents=True, exist_ok=True)
    classes.mkdir(parents=True, exist_ok=True)
    names = SOURCES + ([SCRATCH] if (root / "src/main/java" / SCRATCH).exists() else [])
    manifest = {}
    files = []
    for name in names:
        original = root / "src/main/java" / name
        data = original.read_bytes()
        target = source / name
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(data)
        assert target.read_bytes() == data, "complete source copy altered"
        files.append(str(target))
        manifest[str(Path("src/main/java") / name)] = sha(data)
    for name, body in STUBS.items():
        target = source / name
        assert name not in names, f"stub would shadow production source: {name}"
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(body)
        files.append(str(target))
    harness = source / PACKAGE / "client/ColourProbe.java"
    shutil.copyfile(HERE / "ColourProbe.java", harness)
    files.append(str(harness))
    compatibility = ["-source", "17", "-target", "17"] if source_target else ["--release", "17"]
    command = [java, "-m", "jdk.compiler/com.sun.tools.javac.Main", *compatibility, "-encoding", "UTF-8", "-d", str(classes)] + files
    run(command, destination / "compile.log")
    major = int.from_bytes((classes / TARGET.replace(".java", ".class")).read_bytes()[6:8], "big")
    assert major == 61, f"expected Java 17 class major 61, got {major}"
    return {"whole_production_source_sha256": manifest, "compiler_compatibility_flags": compatibility, "java17_classfile_major": major, "java17_api_checked": not source_target, "classes": str(classes)}


def parsed(output: str) -> list[dict]:
    return [json.loads(line) for line in output.splitlines() if line.startswith("{")]


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--baseline-root", type=Path, required=True)
    parser.add_argument("--candidate-root", type=Path, default=REPO)
    parser.add_argument("--work-dir", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--java", default=shutil.which("java") or "java")
    parser.add_argument("--compile-only", action="store_true")
    parser.add_argument("--source-target-17", action="store_true", help="Explicit fallback for JDKs missing ct.sym; language/bytecode 17 only, no Java 17 API verification")
    args = parser.parse_args()
    baseline, candidate = args.baseline_root.resolve(), args.candidate_root.resolve()
    args.work_dir.mkdir(parents=True, exist_ok=True)
    assert sha((baseline / "src/main/java" / TARGET).read_bytes()) == BASELINE_COLOURS_SHA256, "baseline differs from pinned e52c5761 source"
    for name in SOURCES[1:]:
        assert (baseline / "src/main/java" / name).read_bytes() == (candidate / "src/main/java" / name).read_bytes(), f"helper changed: {name}"
    report = {
        "baseline_ref": BASELINE_REF,
        "scope": "Actual complete production CPU colour classes, external API boundaries stubbed",
        "java_version": run([args.java, "-version"], args.work_dir / "java-version.log").strip(),
        "java_flags": JAVA_FLAGS,
        "boundary_stub_paths": sorted(STUBS),
        "test_source_sha256": {p.name: sha(p.read_bytes()) for p in (HERE / "run.py", HERE / "boundary_stubs.py", HERE / "ColourProbe.java")},
        "not_run": ["Full Forge/reobfuscated build", "GPU texture upload or rendering", "Player replay/FPS", "Global heap retention diagnosis"],
        "theoretical_payload": {"old_arrays_per_pixels": 33792, "new_output_array_per_pixels": 8192, "temporary_arrays_saved_per_pixels": 25600, "scratch_primitive_payload_per_calling_thread": 25600},
    }
    REPORT_CONTEXT.update(output=args.output, report=report)
    if args.source_target_17:
        report["not_run"].append("Java 17 API surface verification (--release 17 unavailable in the executor JDK)")
    compiled = {label: compile_sources(args.java, root, args.work_dir / label, args.source_target_17) for label, root in (("baseline", baseline), ("candidate", candidate))}
    report["compiled"] = compiled
    if not args.compile_only:
        functionals = {}
        for label in ("baseline", "candidate"):
            target = args.work_dir / f"{label}-outputs.bin"
            command = [args.java, *JAVA_FLAGS, "-cp", compiled[label]["classes"], MAIN, "functional", str(target)]
            functionals[label] = parsed(run(command, args.work_dir / f"{label}-functional.log"))[0]
        old = (args.work_dir / "baseline-outputs.bin").read_bytes()
        new = (args.work_dir / "candidate-outputs.bin").read_bytes()
        report["functional_completed_runs"] = functionals
        report["output_sha256"] = {"baseline": sha(old), "candidate": sha(new)}
        assert old == new, "complete integer outputs/depth raw bits/counters differ between baseline and candidate"
        report["functional"] = {"pass": True, "results": functionals, "exact_output_bytes": len(old), "exact_output_sha256": sha(old), "comparison": "all serial output ints, recovery output ints, depth raw doubles, and atomic depth counters; workers checked against serial full arrays"}
        measured = {"baseline": [], "candidate": []}
        report["allocation_measurements_completed"] = measured
        # Counterbalanced independent JVMs; three measured batches after fixed warm-up each profile.
        for position, label in enumerate(("baseline", "candidate", "candidate", "baseline")):
            command = [args.java, *JAVA_FLAGS, "-cp", compiled[label]["classes"], MAIN, "benchmark"]
            rows = parsed(run(command, args.work_dir / f"benchmark-{position}-{label}.log"))
            for row in rows:
                row["fork_position"] = position
            measured[label].extend(rows)
        summaries = {}
        for profile in ("land", "known_water", "unknown_water", "coarse_art"):
            rows = {label: [x for x in data if x["profile"] == profile] for label, data in measured.items()}
            assert all(len(r) == 6 for r in rows.values()), "missing measurement batches"
            old_alloc = statistics.median(x["bytes_per_call"] for x in rows["baseline"])
            new_alloc = statistics.median(x["bytes_per_call"] for x in rows["candidate"])
            # Both every batch and the paired medians must meet the predeclared acceptance.
            assert all(x["bytes_per_call"] > ALLOCATION_BUDGET for x in rows["baseline"]), f"old implementation unexpectedly passes new allocation budget: {profile}"
            assert all(x["bytes_per_call"] <= ALLOCATION_BUDGET for x in rows["candidate"]), f"candidate exceeds allocation budget: {profile}"
            assert old_alloc - new_alloc >= MIN_SAVING, f"insufficient actual allocation reduction: {profile}"
            summaries[profile] = {
                "baseline_bytes_per_call": old_alloc, "candidate_bytes_per_call": new_alloc,
                "actual_bytes_saved_per_call": old_alloc - new_alloc,
                "saved_percent": (old_alloc - new_alloc) / old_alloc * 100,
                "baseline_ns_per_call_median": statistics.median(x["nanos_per_call"] for x in rows["baseline"]),
                "candidate_ns_per_call_median": statistics.median(x["nanos_per_call"] for x in rows["candidate"]),
                "baseline_ns_per_call_range": [min(x["nanos_per_call"] for x in rows["baseline"]), max(x["nanos_per_call"] for x in rows["baseline"])],
                "candidate_ns_per_call_range": [min(x["nanos_per_call"] for x in rows["candidate"]), max(x["nanos_per_call"] for x in rows["candidate"])],
            }
        report["allocation"] = {"pass": True, "counter": "com.sun.management.ThreadMXBean.getThreadAllocatedBytes", "fixed_budget_bytes_per_call": ALLOCATION_BUDGET, "minimum_saving_bytes_per_call": MIN_SAVING, "warmup_calls_per_profile": 256, "measured_calls_per_batch": 256, "batches_per_fork": 3, "forks_per_version": 2, "summaries": summaries, "raw_measurements": measured}
        del report["allocation_measurements_completed"]
        del report["functional_completed_runs"]
        report["timing_caveat"] = "Full pixels CPU diagnostic in synthetic fixtures on this executor; no frame/FPS/GC-stall conclusion. Cold scratch initialization is excluded from steady-state measured batches; retained payload is per calling thread."
        report["pass"] = True
    args.output.write_text(json.dumps(report, indent=2) + "\n")
    print("REPORT", args.output, flush=True)
    print("PASS" if not args.compile_only else "COMPILED", flush=True)


if __name__ == "__main__":
    try:
        main()
    except Exception as error:
        if REPORT_CONTEXT:
            failure = REPORT_CONTEXT["report"]
            failure.update({"pass": False, "error": {"type": type(error).__name__, "message": str(error)}})
            REPORT_CONTEXT["output"].write_text(json.dumps(failure, indent=2) + "\n")
        raise
