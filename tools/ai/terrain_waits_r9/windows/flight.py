"""Run three paired trials on the original R8 isolated Windows flight bench (Python 3.11+)."""
import argparse
import csv
import contextlib
import hashlib
import json
import os
from datetime import datetime
from pathlib import Path
import re
import subprocess
import sys
import uuid
import zipfile
import tomllib

HERE = Path(__file__).resolve().parent
R8 = json.loads((HERE / "r8-settings.json").read_text(encoding="utf8"))
LAUNCH = "9efe3cbdb51950b73f6f0581202c8dfdfbc98b9f2efdf47a72edfc0daad705cc"
WORKER = "9bc2d1a8dd0cef942bfa80fb54027911ec37e55d3c0cdd9990271e7b41d3c93a"
STOCK = "e29c5d6a47ce40ec174f96104ac3639605de30e3811b39907de7070feb230cc2"
EMPTY = "4f93a2bff13b2fbc8be99cd0eb0f7c9665529cccfe6156be25c20aa021918e96"
AGENT = "cc7ba8f9d4e9d54d5a0e42149dbd686141d5ba43d8e14635b12561305a80b0e2"
BOOT = "cca6d56a16d8312a294448848f570b4ec0ab10f4f8f1421b331458ae35f8b0e2"
JFR_READER = "ed44e69ea81576fb31cc0f9e23b396bcd9ae3e7d92f625a9bdba111b6d456aec"
DH_CLASS = "com/seibel/distanthorizons/core/render/RenderBufferHandler.class"
ORDER = ("A1", "B1", "B2", "A2", "A3", "B3")


def verify(test, msg):
    if not test:
        raise ValueError(msg)


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def source(path, expected):
    text = path.read_text(encoding="utf-8-sig").rstrip("\n") + "\n"
    verify(hashlib.sha256(text.encode()).hexdigest() == expected, f"R8 script mismatch: {path}")
    return text


def replace_once(text, anchor, updated):
    verify(text.count(anchor) == 1, f"Unexpected R8 script around {anchor!r}")
    return text.replace(anchor, updated)


def make_scripts(bench, agent, mode):
    launcher = bench / "dh-ab-1205/launch.py"
    worker = bench / "route_run_dh_ab.py"
    launch = source(launcher, LAUNCH)
    text = source(worker, WORKER)
    if agent is not None:
        anchor = "    (run/'jvm.txt').write_text("
        addition = (
            f"    jvm.append({('-javaagent:'+str(agent)+'='+mode)!r})\n"
            "    jvm.append('-Dradar.worldgen.ap2.receipt='+str(run/'r9-ap2-receipt.txt'))\n"
        )
        text = replace_once(text, anchor, addition + anchor)
    stamp = uuid.uuid4().hex
    entry = launcher.with_name(f"launch_r9_{stamp}.py")
    runner = worker.with_name(f"route_r9_{stamp}.py")
    launch = replace_once(launch, "'route_run_dh_ab.py'", repr(runner.name))
    for p, s in ((entry, launch), (runner, text)):
        compile(s, str(p), "exec")
    return ((entry, launch), (runner, text))


def receipt(text, mode):
    match = re.fullmatch(r"\[R9-AP2\] mode=(\w+) shapeMask=(\d+/31) matched=(\d+) complete=(\d+) "
                         r"freshlyAllocated=(\d+) reused=(\d+) reentrantFallback=(\d+) exceptional=(\d+)", text.strip())
    verify(match is not None, "Missing or malformed AP2 receipt")
    seen, shapes, eligible, complete, fresh, reused, nested, exceptional = match.groups()
    verify(seen == mode and shapes == "31/31" and int(eligible) > 0, "AP2 runtime mode/shape/hit mismatch")
    verify(int(exceptional) == 0, "AP2 exceptions during this flight; review separately")
    if mode == "observe":
        verify(int(complete) == int(fresh) == int(reused) == 0, "Observation changed the calculation")
    else:
        verify(int(complete) > 0 and int(reused) > 0, "No completed reuse")
    return text.strip()


def flat(data, prefix=""):
    result = {}
    for k, value in data.items():
        name = prefix + k
        if isinstance(value, dict):
            result.update(flat(value, name + "."))
        else:
            result[name] = value
    return result


def verify_candidate(original, candidate):
    if digest(candidate) == EMPTY:
        return
    target = "com/seibel/distanthorizons/coreapi/DependencyInjection/ApiEventInjector.class"
    with zipfile.ZipFile(original) as stock, zipfile.ZipFile(candidate) as modified:
        names = stock.namelist()
        verify(modified.namelist() == names and len(set(names)) == len(names), "DH archive layout mismatch")
        for name in names:
            if name == target:
                expected = "5913f02272d6a1393edef7df456495360f1647e5a84dd25d17561db4e1b4bc47"
                verify(hashlib.sha256(modified.read(name)).hexdigest() == expected, "Unexpected DH dispatcher")
            else:
                verify(stock.read(name) == modified.read(name), f"Unexpected changed DH entry {name}")


def terrain_counts(path):
    phases = {}
    landing = []
    with path.open(encoding="utf-8-sig", newline="") as stream:
        for row in csv.DictReader(stream):
            phase = phases.setdefault(row["phase"], {})
            if row["phase"] == "landing":
                landing.append(row)
            for label in ("frontMissing3","landingMissing3","full13Missing","border14PaddingMissing"):
                missing = int(row[label])
                values = phase.setdefault(label, {"sampleTicks":0,"ticksWithMissing":0,"missingSum":0,"peak":None})
                if missing < 0:
                    continue
                values["sampleTicks"] += 1
                values["ticksWithMissing"] += int(missing > 0)
                values["missingSum"] += missing
                values["peak"] = max(values["peak"] or 0, missing)
    verify({"high1","high2","approach","landing"}.issubset(phases), "Incomplete chunk coverage phases")
    # Same start and valid-sample rule as R8 setup/compare.py.
    stable = next((int(row["nano"]) for row in landing if row["stopped"] == "1"), None)
    recovery = {"stableOnSurfaceObserved":stable is not None}
    for col in ("full13Missing", "border14PaddingMissing"):
        valid = [(int(r["nano"]),int(r[col])) for r in landing if int(r[col]) >= 0]
        after = [(t,gap) for t,gap in valid if stable is not None and t >= stable]
        first = next((t for t,gap in after if gap == 0), None)
        if stable is None:
            status = "noStableTouchdown"
        elif not after:
            status = "noValidSampleAfterTouchdown"
        elif first is None:
            status = "neverCompleteDuringCapture"
        elif after[-1][1] != 0:
            status = "missingAgainAtEnd"
        else:
            status = "completeAtLastValidSample"
        recovery[col] = {"status":status,"validLandingSamples":len(valid),"validAfterStable":len(after),
                         "lastValidLandingGap":valid[-1][1] if valid else None,
                         "lastGapAfterStable":after[-1][1] if after else None,
                         "firstCompleteAfterStableSeconds":(first-stable)/1e9 if first is not None else None}
    return {"phases":phases,"landingRecovery":recovery}


def wait_overlaps(events_path, windows_path):
    waits = []
    stalls = []
    with events_path.open(encoding="utf-8-sig", newline="") as stream:
        for row in csv.DictReader(stream, delimiter="\t"):
            kind, thread = row["kind"], row["thread"]
            render_wait = thread == "Render thread" and kind in {
                "jdk.ThreadPark", "jdk.JavaMonitorWait", "jdk.JavaMonitorEnter", "jdk.ThreadSleep"}
            if not render_wait and kind != "jdk.ZAllocationStall":
                continue
            duration = float(row["durationMs"])
            start = row["startUtc"]
            stamp = re.fullmatch(r"([0-9T:-]+)(?:\.(\d{1,9}))?Z", start)
            verify(stamp is not None, f"Unexpected R8 JFR UTC stamp {start}")
            epoch_sec = int(datetime.fromisoformat(stamp[1]+"+00:00").timestamp())
            start_ns = epoch_sec*1_000_000_000 + int((stamp[2] or "").ljust(9,"0"))
            event = {"kind":kind, "thread":thread, "startEpochNanos":start_ns, "durationMs":duration,
                     "stack":row["stack"], "startPhase":int(row["phase"])}
            (waits if render_wait else stalls).append(event)
    def overlaps(events, frame):
        hits = []
        for event in events:
            t = event["startEpochNanos"]
            end = t+round(event["durationMs"]*1_000_000)
            overlap = min(end,frame["utcEnd"]*1_000_000) - max(t,frame["utcBegin"]*1_000_000)
            if overlap > 0:
                hits.append(dict(event,overlapMs=overlap/1_000_000))
        return hits
    frames = []
    for frame in json.loads(windows_path.read_text(encoding="utf8")):
        if frame["ms"] > 50:
            frames.append({"row":frame["row"], "phase":frame["phase"], "ms":frame["ms"],
                           "renderWaits":overlaps(waits,frame),"allocationStalls":overlaps(stalls,frame)})
    return {"minEventDurationMs":10,"measuredRenderWaitCount":len(waits),"measuredZAllocationStallCount":len(stalls),
            "measuredRenderWaitMs":round(sum(e["durationMs"] for e in waits),4),
            "measuredZAllocationStallThreadMs":round(sum(e["durationMs"] for e in stalls),4),
            "longFrames":frames}


def verify_flight(run, selected, mode, agent, original_settings, *, probe_sha=None):
    probe_sha = probe_sha or R8["probe"]
    settings = json.loads((run / "settings.json").read_text(encoding="utf8"))
    expected = dict(R8, probe=probe_sha, dhJarSha256=digest(selected), dhFilename=selected.name)
    verify(all(settings.get(k) == v for k, v in expected.items()), "R8 setting mismatch: " +
           ", ".join(k for k in expected if settings.get(k) != expected[k]))
    actual = flat(tomllib.loads((run / "game/config/DistantHorizons.toml").read_text(encoding="utf-8-sig")))
    for k,v in original_settings.items():
        if k not in {"server.serverId", "_version"}:
            verify(actual.get(k) == v, f"Effective DH setting changed: {k}")
    verify((run / "session.txt").read_text().splitlines()[0] == "result=END", "Incomplete flight")
    verify(all((run / f).is_file() and (run / f).stat().st_size for f in
               ("whole-frame.jfr","whole-frame.csv","whole-scopes.csv","chunk-client.csv","chunk-server.csv")), "Incomplete flight captures")
    mods = run / "game/mods"
    verify(digest(mods / selected.name) == expected["dhJarSha256"], "Staged DH hash mismatch")
    verify(digest(mods/"early-warning-0.1.6.9.jar") == R8["jarSha256"], "Staged EW mismatch")
    verify(digest(mods/"hse-bench-probe.jar") == probe_sha, "Staged route probe mismatch")
    peers = {}
    for jar in mods.glob("*.jar"):
        if jar.name == selected.name:
            continue
        with zipfile.ZipFile(jar) as archive:
            verify(DH_CLASS not in archive.NameToInfo, f"Duplicate DH mod: {jar}")
        peers[jar.name] = digest(jar)
    verify(len(peers)+1 == R8["modCount"], "Staged mod count differs")
    log = (run / "game/logs/latest.log").read_text(encoding="utf8", errors="replace")
    verify(re.search(r"Distant Horizons, Version:\s*2\.4\.5-b(?![\w.-])", log), "DH load unconfirmed")
    jvm = (run / "jvm.txt").read_text(encoding="utf8").splitlines()
    evidence = run / "r9-ap2-receipt.txt"
    flags = [s for s in jvm if "r9-ap2-" in s.lower() or s.startswith("-Dradar.worldgen.ap2.")]
    expected_flags = [] if agent is None else [f"-javaagent:{agent}={mode}", f"-Dradar.worldgen.ap2.receipt={evidence}"]
    verify(flags == expected_flags, "Unexpected AP2 flags")
    counters = receipt(evidence.read_text(), mode) if agent else None
    verify(agent is not None or not evidence.exists(), "Unexpected AP2 receipt in DH-only arm")
    return {"run": str(run), "dhSha256": expected["dhJarSha256"], "ap2": counters, "peers": peers,
            "jvmWithoutTrialFlags": [s.replace(str(run), "<run>") for s in jvm if s not in flags]}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("experiment", choices=("ap2","dh"))
    for key in ("bench", "ew", "out"):
        parser.add_argument("--"+key, type=Path, required=True)
    parser.add_argument("--agent-dir", type=Path)
    parser.add_argument("--dh-candidate", type=Path)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    bench, ew = args.bench.resolve(strict=True), args.ew.resolve(strict=True)
    verify((args.experiment == "ap2" and args.agent_dir and not args.dh_candidate) or
           (args.experiment == "dh" and args.dh_candidate and not args.agent_dir), "Choose inputs for exactly one experiment")
    dh = bench / "dh-ab-1205/DistantHorizons-2.4.5-b-1.20.1-fabric-forge.jar"
    verify(digest(dh) == STOCK and digest(ew) == R8["jarSha256"] and
           digest(bench/"wholeframe/whole-route-probe.jar") == R8["probe"], "Baseline EW, DH or probe mismatch")
    agent = None
    if args.experiment == "ap2":
        folder = args.agent_dir.resolve(strict=True)
        agent = folder / "r9-ap2-agent.jar"
        verify(digest(agent) == AGENT and digest(folder/"r9-ap2-bootstrap.jar") == BOOT, "Agent hash mismatch")
    else:
        args.dh_candidate = args.dh_candidate.resolve(strict=True)
        verify(args.dh_candidate.name == dh.name, "Keep the same DH filename in a separate folder")
        verify_candidate(dh, args.dh_candidate)
    jvm = json.loads((bench.parent / "isolated-launch.json").read_text(encoding="utf-8-sig"))["jvm"]
    checks = jvm + [os.environ.get(k, "") for k in ("JDK_JAVA_OPTIONS","_JAVA_OPTIONS","JAVA_TOOL_OPTIONS")]
    verify(not any(re.search(r'r9-ap2-|radar\.worldgen\.ap2\.', s, re.I) for s in checks), "AP2 already present in launch environment")
    reader = bench / "dh-ab-1205/DhAbJfr.java"
    source(reader, JFR_READER)
    original = json.loads((bench / "dh-ab-1205/config-migration-diff.json").read_text(encoding="utf-8-sig"))["old"]
    sources = {arm: make_scripts(bench, agent, mode) for arm,mode in (("A","observe"),("B","reuse"))}
    if args.check:
        print("Inputs and isolated launch entries verified; no game started.")
        return
    verify(os.name == "nt", "Original Windows wholeframe bench required")
    out = args.out.resolve()
    out.mkdir(parents=True, exist_ok=False)
    reference = None
    records = {}
    for label in ORDER:
        which = label[0]
        selected = args.dh_candidate if which == "B" and args.experiment == "dh" else dh
        mode = "observe" if which == "A" else "reuse"
        env = dict(os.environ,DH_AB_JAR=str(selected),DH_AB_SHA=digest(selected),DH_AB_VERSION="2.4.5-b")
        scripts = sources[which]
        with contextlib.ExitStack() as cleanup:
            for path, content in scripts:
                with path.open("x",encoding="utf8") as stream:
                    cleanup.callback(path.unlink, missing_ok=True)
                    stream.write(content)
            transcript = out/(label+".log")
            with transcript.open("xb") as stream:
                print("Starting",label, flush=True)
                rc = subprocess.run([sys.executable,"-X","utf8",str(scripts[0][0]),str(ew)], cwd=bench,env=env,
                                    stdout=stream,stderr=subprocess.STDOUT).returncode
        verify(rc == 0, f"{label} exited {rc}; see {transcript}")
        dirs = [Path(s.strip()) for s in transcript.read_text(encoding="utf-8-sig").splitlines()]
        runs = [p for p in dirs if p.is_absolute() and p.parent == bench/"runs" and p.is_dir()]
        verify(len(runs) == 1, f"Expected one isolated game under {bench/'runs'}")
        run = runs[0]
        rec = verify_flight(run, selected, mode, agent, original)
        fixed = (rec["peers"],rec["jvmWithoutTrialFlags"])
        verify(reference is None or fixed == reference, f"{label}: other mods or JVM flags changed")
        reference = fixed
        for name in ("render_retest_analysis.py", "render_retest_compare.py"):
            with (out/(label+"-"+name+".log")).open("xb") as stream:
                subprocess.run([sys.executable,"-X","utf8",str(bench/"colour-r4"/name),str(run)], stdout=stream,
                               stderr=subprocess.STDOUT, check=True)
        rec["flight"] = json.loads((run/"retest-summary.json").read_text(encoding="utf8"))["flight"]
        rec["terrain"] = terrain_counts(run / "chunk-client.csv")
        java = json.loads((run/"settings.json").read_text(encoding="utf8"))["javaExe"]
        with (out/(label+"-jfr.log")).open("xb") as stream:
            subprocess.run([java,str(reader),str(run)],stdout=stream,stderr=subprocess.STDOUT,check=True)
        rec["waits"] = wait_overlaps(run/"dh-waits.tsv", run/"slow-segments.json")
        records[label] = {"flight": rec["flight"], "terrain": rec["terrain"], "waits":rec["waits"]}
        (out/(label+".json")).write_text(json.dumps(rec,indent=2),encoding="utf8")
        print(label,rec["flight"], flush=True)
    paired = [{"A": records[f"A{i}"], "B": records[f"B{i}"]} for i in range(1,4)]
    (out/"paired.json").write_text(json.dumps(paired,indent=2),encoding="utf8")


if __name__ == "__main__":
    main()
