"""K1 radar-kernel golden scenarios. Compiles the real sensor sources. Does not read seal keys."""
import argparse
import hashlib
import json
import os
import shutil
import subprocess
import sys
import tempfile
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SENSOR = ROOT / "src/main/java/com/yourname/radaraddon/sensor"
SEAL = ROOT / "src/main/java/com/yourname/radaraddon/seal/SealLoad.java"
HARNESS = Path(__file__).resolve().parent / "radar_k1" / "RadarK1Golden.java"
DEFAULT_GOLDEN = ROOT / "tools/ai/golden/radar_k1.json"
REL = 1e-6
ABS = 1e-9
MUTATIONS = {
    "M1": ("RadarKernelWork.java", "4.0e10", "4.04e10", "S1"),
    "M2": ("PropagationChannel.java", "18.0", "18.18", "S2"),
    "M3": ("RadarKernelWork.java", "25.0", "25.25", "S3"),
    "M4": ("PropagationChannel.java", "200.0", "202.0", "S4"),
    "M5": ("PropagationChannelWork.java", "dist < 0.05", "dist < 0.04", "S5"),
    "M6": ("RadarKernelWork.java", "3.0e6", "3.03e6", "S6"),
    "M7": ("RadarKernelWork.java", "budget - rays", "budget", "S7"),
    "M8": ("RadarKernelWork.java", "toT * 0.002", "toT * 0.0025", "S8"),
    "M9": ("EchoRingCache.java", "ghz < 8.0", "ghz < 8.5", "S9"),
}


def jdk_tools(jdk):
    jdk = jdk or os.environ.get("JAVA_HOME")
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        raise SystemExit("No javac found; supply --jdk pointing to JDK 17 or newer")
    java = str(Path(javac).with_name("java" + suffix))
    return javac, java


def copy_sources(dest):
    sensor = dest / "com/yourname/radaraddon/sensor"
    seal = dest / "com/yourname/radaraddon/seal"
    sensor.mkdir(parents=True)
    seal.mkdir(parents=True)
    files = []
    for src in sorted(SENSOR.glob("*.java")):
        target = sensor / src.name
        shutil.copyfile(src, target)
        files.append(target)
    seal_target = seal / "SealLoad.java"
    shutil.copyfile(SEAL, seal_target)
    files.append(seal_target)
    # SensorCore calls debug.TickOccupancyProbe (919181ea); it and DebugProbe are plain JDK code, so compile the real files.
    debug = dest / "com/yourname/radaraddon/debug"
    debug.mkdir(parents=True)
    for name in ("TickOccupancyProbe.java", "DebugProbe.java"):
        probe = debug / name
        shutil.copyfile(SEAL.parent.parent / "debug" / name, probe)
        files.append(probe)
    return files


def apply_mutation(dest, name):
    file_name, old, new, _scene = MUTATIONS[name]
    path = dest / "com/yourname/radaraddon/sensor" / file_name
    if file_name == "PropagationChannel.java":
        path = dest / "com/yourname/radaraddon/sensor" / file_name
    text = path.read_text(encoding="utf-8")
    count = text.count(old)
    if count != 1:
        raise SystemExit("突变失效 " + name + " count=" + str(count))
    path.write_text(text.replace(old, new, 1), encoding="utf-8")


def compile_and_run(javac, java, mutate):
    work = Path(tempfile.mkdtemp(prefix="radar-k1-"))
    try:
        sources = copy_sources(work)
        if mutate:
            apply_mutation(work, mutate)
        started = time.perf_counter()
        subprocess.run(
            [javac, "--release", "17", "-encoding", "UTF-8", "-d", str(work), *map(str, sources), str(HARNESS)],
            check=True,
        )
        compile_s = time.perf_counter() - started
        started = time.perf_counter()
        proc = subprocess.run(
            [java, "-cp", str(work), "com.yourname.radaraddon.sensor.RadarK1Golden"],
            check=True,
            capture_output=True,
        )
        run_s = time.perf_counter() - started
        return proc.stdout, proc.stderr.decode("utf-8", "replace"), compile_s, run_s
    finally:
        shutil.rmtree(work, ignore_errors=True)


def parse_doc(raw):
    return json.loads(raw.decode("utf-8"))


def is_number(v):
    return isinstance(v, (int, float)) and not isinstance(v, bool)


def close(new, old):
    if isinstance(old, float) or isinstance(new, float):
        if not is_number(old) or not is_number(new):
            return False
        return abs(float(new) - float(old)) <= max(ABS, REL * abs(float(old)))
    return new == old


def diff_docs(new, old):
    diffs = []
    scenes = [k for k in old if k != "meta"]
    if [k for k in new if k != "meta"] != scenes:
        diffs.append(("meta", "", "scenes", str(scenes), str([k for k in new if k != "meta"])))
        return diffs
    for scene in scenes:
        a = old[scene]
        b = new.get(scene)
        if not isinstance(a, list) or not isinstance(b, list) or len(a) != len(b):
            diffs.append((scene, "", "len", str(len(a) if isinstance(a, list) else None), str(len(b) if isinstance(b, list) else None)))
            continue
        for i, (left, right) in enumerate(zip(a, b)):
            name = left.get("case", str(i)) if isinstance(left, dict) else str(i)
            if not isinstance(left, dict) or not isinstance(right, dict):
                diffs.append((scene, name, "type", str(type(left)), str(type(right))))
                continue
            if list(left) != list(right) or left.get("case") != right.get("case"):
                diffs.append((scene, name, "fields", ",".join(left), ",".join(right)))
                continue
            for key, old_v in left.items():
                new_v = right[key]
                if not close(new_v, old_v):
                    diffs.append((scene, name, key, json.dumps(old_v), json.dumps(new_v)))
    return diffs


def count_cases(doc):
    return sum(len(v) for k, v in doc.items() if k != "meta" and isinstance(v, list))


def assert_recorded(doc):
    notes = []
    bands = {"L": [], "S": [], "X": []}
    for row in doc["S1"]:
        case = row["case"]
        if case.startswith("L/R="):
            bands["L"].append(row)
        elif case.startswith("S/R="):
            bands["S"].append(row)
        elif case.startswith("X/prf=1000/R="):
            bands["X"].append(row)
    problems = []
    for name, rows in bands.items():
        if not rows or not any(r["present"] for r in rows) or not any(not r["present"] for r in rows):
            last = rows[-1] if rows else {}
            problems.append(
                "S1 " + name + " did not record both sides of disappearance"
                + " last=" + str(last.get("case")) + " present=" + str(last.get("present"))
                + " snr=" + str(last.get("snr")) + " pd=" + str(last.get("pd"))
                + " pass=" + str(last.get("pass"))
            )
            continue
        snr = [r["snr"] for r in rows if r["present"] and is_number(r["snr"])]
        pd = [r["pd"] for r in rows if r["present"] and is_number(r["pd"])]
        if not any(1 < v < 64 for v in snr) or not any(0.3 < v < 0.9 for v in pd):
            problems.append("S1 " + name + " has no mid-range SNR/Pd point")
    for band in ("L", "S", "X"):
        mp = {}
        for row in doc["S3"]:
            case = row["case"]
            if case.startswith(band + "/sea=2/R1"):
                if not is_number(row["R1"]) or row["R1"] <= 0:
                    raise SystemExit("S3 " + band + " R1 is not positive")
            if "/sea=2/k=" in case and case.startswith(band + "/"):
                key = case.split("/k=")[1]
                if key in ("1", "1.0", "2", "2.0"):
                    mp[float(key)] = row["mp"]
        if 1.0 not in mp or 2.0 not in mp or not (mp[1.0] < mp[2.0]):
            raise SystemExit("S3 " + band + " R1 mp is not below 2*R1 mp")
    notes.append("assert S3 ok")
    floor = False
    for row in doc["S4"]:
        for key in ("rain", "fog", "lightning"):
            if is_number(row.get(key)) and abs(row[key] - 0.04) <= 1e-4:
                floor = True
    if not floor:
        raise SystemExit("S4 did not record the 0.04 floor")
    notes.append("assert S4 ok")
    folded = 0
    for r in (300, 370, 380, 386, 500, 745, 755, 760, 1200):
        low = find(doc["S6"], "X/a=", "/R=" + str(r) + "/prf=8000")
        high = find(doc["S6"], "X/a=", "/R=" + str(r) + "/prf=40000")
        for row in (low, high):
            if row["present"] and is_number(row["snr"]) and row["snr"] >= 64:
                raise SystemExit("S6 SNR saturated at " + row["case"])
        if low["present"] and high["present"] and is_number(low["maxRange"]) and is_number(high["maxRange"]):
            if low["maxRange"] + 1 < high["maxRange"] * 0.5 or low["maxRange"] + 20 < r * 0.5:
                folded += 1
        elif low["present"] != high["present"]:
            folded += 1
    if folded < 3:
        raise SystemExit("S6 folded ranges " + str(folded))
    notes.append("assert S6 ok")
    if problems:
        for note in notes:
            print(note)
        raise SystemExit("\n".join(problems))
    notes.insert(0, "assert S1 ok")
    return notes


def find(rows, prefix, suffix):
    for row in rows:
        case = row["case"]
        if case.startswith(prefix) and case.endswith(suffix):
            return row
    raise SystemExit("missing case " + prefix + "…" + suffix)


def print_diff(diffs):
    for scene, case, field, old, new in diffs:
        print(f"{scene}\t{case}\t{field}\t{old}\t{new}")


def record(path, raw, allow):
    if path.exists():
        if not allow:
            print("拒写：黄金表已存在，没有 --allow")
            return 1
        diffs = diff_docs(parse_doc(raw), json.loads(path.read_text(encoding="utf-8")))
        outside = sorted({d[0] for d in diffs if d[0] not in allow and d[0] != "meta"})
        if outside or any(d[0] == "meta" for d in diffs):
            print("拒写：差异超出 --allow：" + ",".join(outside or ["meta"]))
            print_diff(diffs[:30])
            return 1
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(raw)
    print("recorded " + str(path))
    return 0


def once(args, mutate):
    javac, java = jdk_tools(args.jdk)
    raw, err, compile_s, run_s = compile_and_run(javac, java, mutate)
    sys.stderr.write(err)
    if "S0 ok" not in err:
        raise SystemExit("S0 line missing")
    return raw, compile_s, run_s


def finish(doc, compile_s, run_s):
    print("S0 ok")
    for note in assert_recorded(doc):
        print(note)
    scenes = len([k for k in doc if k != "meta"])
    print(f"PASS {count_cases(doc)} cases, {scenes} scenarios, compile {compile_s:.3f} s, run {run_s:.3f} s")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jdk")
    parser.add_argument("--record", action="store_true")
    parser.add_argument("--allow", default="")
    parser.add_argument("--golden")
    parser.add_argument("--diff", action="store_true")
    parser.add_argument("--mutate", default="")
    args = parser.parse_args()
    golden = Path(args.golden) if args.golden else DEFAULT_GOLDEN
    allow = {s.strip() for s in args.allow.split(",") if s.strip()}
    if args.mutate == "all":
        failed = []
        for name, spec in MUTATIONS.items():
            raw, _c, _r = once(args, name)
            if not golden.exists():
                raise SystemExit("黄金表不存在")
            diffs = diff_docs(parse_doc(raw), json.loads(golden.read_text(encoding="utf-8")))
            scenes = sorted({d[0] for d in diffs})
            print(name + " fails " + (",".join(scenes) if scenes else "nothing"))
            if spec[3] not in scenes:
                failed.append(name)
        if failed:
            raise SystemExit("突变没有打到目标场景: " + ",".join(failed))
        print("mutate 9/9")
        return
    mutate = args.mutate or None
    if mutate and mutate not in MUTATIONS:
        raise SystemExit("未知突变 " + mutate)
    raw, compile_s, run_s = once(args, mutate)
    if args.record:
        raise SystemExit(record(golden, raw, allow if golden.exists() else allow))
    if not golden.exists():
        raise SystemExit("黄金表不存在，用 --record")
    diffs = diff_docs(parse_doc(raw), json.loads(golden.read_text(encoding="utf-8")))
    if args.diff:
        print_diff(diffs)
        return
    if diffs:
        print_diff(diffs[:40])
        raise SystemExit("FAIL " + str(len(diffs)) + " fields")
    if mutate:
        raise SystemExit("突变后仍然与黄金表相同")
    print("sha256", hashlib.sha256(raw).hexdigest())
    print(f"compile {compile_s:.3f} s, run {run_s:.3f} s", file=sys.stderr)
    finish(parse_doc(raw), compile_s, run_s)


if __name__ == "__main__":
    main()
