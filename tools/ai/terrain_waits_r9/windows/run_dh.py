"""Run the R9 DH-only comparison on the original Windows flight bench."""
import argparse
from datetime import datetime
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
from zipfile import ZipFile


PACKAGE = Path(__file__).resolve().parent
DEFAULT_BENCH = Path(r"D:\CodexBuilds\radar-bench-1129\weather-1203")
B3 = "20261205-191048-candidate-97c28"
EW_NAME = "early-warning-0.1.6.9.jar"  # R8 copied its candidate under this name inside game/mods.
EW_SHA = "af7c3f4194c990ff048ed765e36b42fdb659eda88c9a0854b87aade5d93b9af6"
DH_NAME = "DistantHorizons-2.4.5-b-1.20.1-fabric-forge.jar"
DH_SHA = "e29c5d6a47ce40ec174f96104ac3639605de30e3811b39907de7070feb230cc2"
TOOLS_SHA = "2e132ee23d7dd9a5cc0de9c545f63b9261d935b2440a55b69eae66396afac81c"
TARGET_SHA = "5913f02272d6a1393edef7df456495360f1647e5a84dd25d17561db4e1b4bc47"


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def find_ew(bench, explicit=None):
    if explicit is not None:
        if digest(explicit) != EW_SHA:
            raise ValueError(f"EW SHA-256 differs from R8 B3: {explicit}")
        return explicit.resolve()
    # Try the recorded B3 staged copy, the normal R8 build, then other runs with matching EW receipts.
    staged = bench / "runs" / B3 / "game" / "mods" / EW_NAME
    for path in (staged, bench / "terrain-r8-1205" / "early-warning-0.1.7.0.jar"):
        if path.is_file() and digest(path) == EW_SHA:
            return path.resolve()
    for record in sorted((bench / "runs").glob("*/settings.json"), reverse=True):
        try:
            settings = json.loads(record.read_text(encoding="utf-8-sig"))
        except (OSError, ValueError):
            continue
        jar = record.parent / "game" / "mods" / EW_NAME
        if isinstance(settings, dict) and settings.get("jarSha256") == EW_SHA and jar.is_file() and digest(jar) == EW_SHA:
            return jar.resolve()
    raise FileNotFoundError(f"R8 EW jar with SHA-256 {EW_SHA} not found under {bench}; supply --ew PATH")


def prepare(official, bundle, result_dir):
    if digest(official) != DH_SHA or digest(bundle) != TOOLS_SHA:
        raise ValueError("Official DH or the bundled R9 patch tool failed SHA-256 verification")
    dest = result_dir / "candidate" / DH_NAME
    dest.parent.mkdir()
    with tempfile.TemporaryDirectory(dir=result_dir, prefix="patch-") as work:
        with ZipFile(bundle) as archive:
            for name in ("prepare.py", "delta.json"):
                (Path(work) / name).write_bytes(archive.read(name))
        command = [sys.executable, "-X", "utf8", str(Path(work) / "prepare.py"), str(official), str(dest)]
        output = subprocess.check_output(command, text=True, encoding="utf-8")
    receipt = json.loads(output)
    if (receipt.get("inputSha256") != DH_SHA or receipt.get("classSha256") != TARGET_SHA
            or receipt.get("candidateSha256") != digest(dest)):
        raise ValueError("Patched DH output differs from its verified receipt")
    (result_dir / "prepare-receipt.json").write_text(output, encoding="utf-8")
    return dest


def run_trials(bench, ew, stock, candidate, output):
    python = [sys.executable, "-X", "utf8"]
    flight = [*python, str(PACKAGE / "flight.py"), "dh", "--bench", str(bench), "--ew", str(ew),
              "--dh-candidate", str(candidate), "--out", str(output / "flight")]
    visual = [*python, str(PACKAGE / "visual.py"), "--bench", str(bench), "--ew", str(ew),
              "--stock", str(stock), "--candidate", str(candidate), "--out", str(output / "visual")]
    for label, command in (("flight preflight", [*flight, "--check"]), ("visual preflight", [*visual, "--check"]),
                           ("six paired-arm flights", flight), ("two visual flights", visual),
                           ("comparison report", [*python, str(PACKAGE / "summarize.py"), str(output)])):
        print(f"Starting {label}", flush=True)
        subprocess.run(command, check=True)
    publish = [*python, str(PACKAGE / "publish_results.py"), str(output)]
    print(f"Finished measurements. Results: {output}", flush=True)
    print("Publishing the completed test evidence to GitHub", flush=True)
    result = subprocess.run(publish)
    if result.returncode:
        print("All measurements and the report were kept. To retry only publication:", file=sys.stderr)
        print(subprocess.list2cmdline(publish), file=sys.stderr)
        raise SystemExit(result.returncode)



def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--bench", type=Path, default=DEFAULT_BENCH, help="original weather-1203 bench")
    parser.add_argument("--ew", type=Path, help="exact EW jar used in R8 B3, if moved")
    parser.add_argument("--out", type=Path, help="a new result directory; defaults to a unique directory on the bench")
    parser.add_argument("--prepare", action="store_true", help="build and verify the isolated DH candidate, then exit")
    args = parser.parse_args()
    if sys.version_info < (3, 11):
        raise RuntimeError("Python 3.11 or newer is required")
    if not args.prepare and os.name != "nt":
        raise OSError("The original Windows flight bench is required for game runs")
    bench = args.bench.resolve(strict=True)
    stock = bench / "dh-ab-1205" / DH_NAME
    if not stock.is_file():
        raise FileNotFoundError(stock)
    if not args.prepare:
        ew = find_ew(bench, args.ew)
        for filename in ("flight.py", "visual.py", "summarize.py", "publish_results.py", "r8-settings.json"):
            if not (PACKAGE / filename).is_file():
                raise FileNotFoundError(PACKAGE / filename)
    if args.out:
        output = args.out.resolve()
        output.mkdir(parents=True, exist_ok=False)
    else:
        parent = bench / "terrain-waits-r9-results"
        parent.mkdir(exist_ok=True)
        output = Path(tempfile.mkdtemp(prefix=datetime.now().strftime("%Y%m%d-%H%M%S-"), dir=parent))
    print(f"Results: {output}", flush=True)
    candidate = prepare(stock, PACKAGE / "dh-empty-event-ab.zip", output)
    if args.prepare:
        print(f"Verified candidate: {candidate}")
        return
    (output / "inputs.json").write_text(json.dumps(dict(bench=str(bench), ew=str(ew), ewSha256=EW_SHA,
        officialDh=str(stock), officialDhSha256=DH_SHA, candidateDh=str(candidate),
        candidateDhSha256=digest(candidate)), indent=2) + "\n", encoding="utf-8")
    run_trials(bench, ew, stock, candidate, output)


if __name__ == "__main__":
    main()
