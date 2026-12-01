"""Score geographically identical pairings. Run 'python score.py RUN [RUN ...] --out report.json'."""
import argparse
import bisect
import csv
import hashlib
import json
import math
import statistics
import sys
from collections import defaultdict
from pathlib import Path

import terrain

ROOT = Path(__file__).resolve().parent
BASE = ROOT.parent / "transition-flight/runs/20261129-225604-candidate-7b031"
PHASES = ["approach", "down1", "low1", "up1", "high1", "down2", "low2", "up2", "high2", "ended"]
FIXED = ("seed", "templateSha256", "planeSha256", "heapMB", "jfr", "viewDistance", "distant",
         "optionsSha256", "dhConfigSha256", "riderConfigSha256", "options")
CENTRES = [{(x, z) for x in (-1, 0) for z in range(bottom, top+1)}
           for bottom, top in [(-252, -218), (-416, -381)]]
COUNTERS = ("loads", "newChunks", "unloads", "clientLoads", "clientUnloads", "heldEver", "releasedEver",
            "heldViewEver", "releasedViewEver", "heldNow", "heldViewNow", "handedOut", "lookupsThisTick")


def read_json(p):
    return json.loads(p.read_text(encoding="utf8"))


def mm(val):
    return round(val, 4)


def read_rows(p):
    with p.open(encoding="utf-8-sig", newline="") as f:
        return list(csv.DictReader(f))


def sha(p):
    with p.open("rb") as f:
        return hashlib.file_digest(f, "sha256").hexdigest()


def threshold(values, cut, elapsed):
    count = sum(v > cut for v in values)
    return {"count": count, "fraction": mm(count/len(values)), "perMinute": mm(count*60_000/elapsed)}


def frames_summary(durations):
    if not durations:
        return {"n": 0}
    s = sorted(durations)
    total = sum(s)
    lowest = s[-math.ceil(.01*len(s)):]
    return dict(n=len(s), totalMs=mm(total), medianMs=mm(statistics.median(s)),
                p95Ms=mm(s[math.ceil(.95*len(s))-1]), worstMs=mm(s[-1]),
                fps1pctLow=mm(1000*len(lowest)/sum(lowest)),
                thresholdsMs={str(c): threshold(s,c,total) for c in (16.67,33.,50.)})


def tick_summary(work, gaps):
    if not work:
        return {"n": 0}
    return {"n": len(work), "workTotalMs": mm(sum(work)), "worstMs": mm(max(work)),
            "over50": sum(v>50 for v in work), "over200": sum(v>200 for v in work),
            "over500": sum(v>500 for v in work),
            "tpsIntervals":len(gaps),"elapsedGapMs":mm(sum(gaps)),
            "tps": mm(1000*len(gaps)/sum(gaps)) if gaps and sum(gaps)>0 else None}


def cells_for_segment(ticks, core, full, forced, regime):
    bycell = defaultdict(list)
    for r in ticks:
        key = (int(r["cx"]), int(r["cz"]))
        if key in core:
            bycell[key].append(r)
    rows = []
    for key, visits in bycell.items():
        first = visits[0]
        rows.append(dict(x=key[0], z=key[1], firstObservedWorldTick=int(first["worldTick"]),
                         preSavedFull=regime!="cold" and key in full, templateForceTicket=regime=="resident" and key in forced,
                         firstSampleFull=first["chunkLoaded"]=="1", firstSampleTicking=first["chunkTicking"]=="1",
                         becameFullLater=first["chunkLoaded"]=="0" and any(r["chunkLoaded"]=="1" for r in visits[1:]),
                         samples=len(visits), fullSamples=sum(r["chunkLoaded"]=="1" for r in visits),
                         tickingSamples=sum(r["chunkTicking"]=="1" for r in visits)))
    n = len(rows)
    total = sum(r["samples"] for r in rows)
    return dict(expectedTemplateCells=len(core), templateFullCells=(len(core&full) if regime!="cold" else 0),
                traversedDistinct=n, observedSamples=total, firstSampleFull=sum(r["firstSampleFull"] for r in rows),
                centresFirstFullFraction=mm(sum(r["firstSampleFull"] for r in rows)/n) if n else None,
                timeSampleFullFraction=mm(sum(r["fullSamples"] for r in rows)/total) if total else None,
                distinctFirstAbsentThenObservedFull=sum(r["becameFullLater"] for r in rows),cells=rows,
                beforeArrival={"measured": False, "reason":"ticks.csv only queries the current centre, after arrival"})


def cycle_evidence(ticks, frames, number, regime):
    group = {k:[r for r in ticks if r["phase"]==k+str(number)] for k in ("down","low","up","high")}
    checks = {}
    for p,rows in group.items():
        ff = [f for f in frames if f["phase"]==p+str(number)]
        checks[p+"SamplesMounted"] = bool(rows) and len(ff)>=2 and all(f["thirdPersonMounted"]=="1" for f in ff)
    downlow = group["down"]+group["low"]
    def ordered(rows, first, second):
        seen = False
        for row in rows:
            speed = float(row["actualMps"])
            if seen and second(speed): return True
            if first(speed): seen = True
        return False
    checks["downToLow"] = ordered(downlow,lambda x:x>150,lambda x:x<35)
    checks["lowReached"] = any(float(r["actualMps"])<30 and r["tooFast"]=="0" for r in group["low"])
    checks["upToHigh"] = ordered(group["up"],lambda x:x<35,lambda x:x>150)
    checks["highSustained"] = any(float(r["actualMps"])>150 and r["tooFast"]=="1" for r in group["high"])
    gates = [(a["tooFast"],b["tooFast"],int(b["worldTick"]),int(b["endNano"]))
             for a,b in zip(ticks,ticks[1:]) if b["phase"].endswith(str(number)) and a["tooFast"]!=b["tooFast"]]
    checks["gateRoundTrip"] = [(g[0],g[1]) for g in gates]==[("1","0"),("0","1")]
    cold = {k:sum(r["freshRegion"]=="1" and r["chunkLoaded"]=="0" and r["chunkTicking"]=="0" for r in v) for k,v in group.items()}
    if regime=="cold":
        checks["freshHigh"] = cold["high"]>0
    return {"checks":checks, "coldTicksByPhase":cold, "gateChanges":gates}


def visible_cells(snap):
    x0,z0 = snap["cameraChunkX"],snap["cameraChunkZ"]
    return {(x0+dx,z0+dz): bool(snap["drawable"] & (1<<((dx+1)+3*(dz+1))))
            for dz in (-1,0,1) for dx in (-1,0,1)}


def near_geometry(run,cycles):
    path = run/"client-timing.bin"
    if not path.is_file():
        return {"sampled":False,"reason":"no timing companion recording"}
    sys.path.insert(0,str(ROOT.parent/"client-timing-1130"))
    try:
        from analyze import load
        threads, _, snaps, partial = load(path)
    except (OSError,ValueError,EOFError) as e:
        return {"sampled":False,"reason":str(e)}
    finally:
        sys.path.pop(0)
    if not snaps:
        return {"sampled":False,"reason":"recording contains no near-field samples"}
    times = [ns for ns,_ in snaps]
    ret = {"sampled":True,"partialSnapshots":partial,
           "overflowEvents":sum(t["overflow"] for t in threads.values()),"gates":[]}
    for cycle in cycles:
        for before, after, tick, ns in cycle["gateChanges"]:
            lo = bisect.bisect_left(times,ns)
            hi = bisect.bisect_right(times,ns+5_000_000_000)
            if lo==hi:
                ret["gates"].append(dict(toFast=after=="1",worldTick=tick,samples=0))
                continue
            initial = visible_cells(snaps[lo][1])
            previous_ns = ns
            first_seen, last_seen = {}, {}
            fixed_loss = None
            fixed_ready = None
            moving_ready = None
            first_of_pair = None
            for stamp,snap in snaps[lo:hi]:
                cells = visible_cells(snap)
                elapsed_ms = mm((stamp-ns)/1e6)
                if set(cells)!=set(initial) and fixed_loss is None:fixed_loss=elapsed_ms
                if fixed_loss is None and all(cells.values()) and fixed_ready is None:fixed_ready=elapsed_ms
                for coord in initial.keys() & cells.keys():
                    if coord not in first_seen and cells[coord]:first_seen[coord]=elapsed_ms
                    last_seen[coord]=elapsed_ms
                if all(cells.values()):
                    if first_of_pair is not None and moving_ready is None:
                        moving_ready=dict(firstSampleMs=first_of_pair,confirmedMs=elapsed_ms)
                    first_of_pair = elapsed_ms
                else:
                    first_of_pair = None
                previous_ns = stamp
            ret["gates"].append(dict(toFast=after=="1",worldTick=tick,samples=hi-lo,
                lastObservationMs=mm((previous_ns-ns)/1e6),firstObservationMs=mm((snaps[lo][0]-ns)/1e6),
                initialDrawable=sum(initial.values()),initialFixed3x3ReadyMs=fixed_ready,
                initialFixed3x3CensoredAtMs=None if fixed_ready is not None else (fixed_loss if fixed_loss is not None else mm((previous_ns-ns)/1e6)),
                current3x3ReadyTwoSamples=moving_ready,
                initialCells=[dict(x=x,z=z,firstObservedDrawableMs=first_seen.get((x,z)),
                    lastObservableMs=last_seen[(x,z)]) for x,z in sorted(initial)]))
    return ret


def collect(run, reference, manifest, ref_sha):
    meta = read_json(run/"settings.json")
    regime = meta.get("regime","cold")
    session = dict(x.split("=",1) for x in (run/"session.txt").read_text(encoding="utf8").splitlines() if "=" in x)
    ticks,frames = read_rows(run/"ticks.csv"), read_rows(run/"frames.csv")
    checks = {k:meta.get(k)==reference[k] for k in FIXED}
    checks["13_256_10547MiB"] = (meta["viewDistance"],meta["distant"],meta["heapMB"])==(13,256,10547)
    checks["baselineMods"] = (run/"mods.txt").read_bytes()==(BASE/"mods.txt").read_bytes()
    checks["session"] = session["result"]=="END" and int(session["rows"])==len(ticks) and int(session["frames"])==len(frames)
    checks["continuousTicks"] = all(int(b["worldTick"])-int(a["worldTick"])==1 for a,b in zip(ticks,ticks[1:]))
    checks["increasingFrames"] = all(int(b["nano"])>int(a["nano"]) for a,b in zip(frames,frames[1:]))
    observed_phases = [r["phase"] for i,r in enumerate(ticks) if not i or ticks[i-1]["phase"]!=r["phase"]]
    checks["routeMarkers"] = observed_phases==PHASES
    checks["distancePhases"] = all(r["phase"]==expected_phase(float(r["north"])) for r in ticks)
    checks["freshApproach"] = int(session["approachFreshFastTicks"])>=10
    checks["recording"] = (run/"flight.jfr").is_file() and (run/"flight.jfr").stat().st_size>0
    probes = run/"game/mods"
    checks["probeHash"] = sha(probes/"hse-bench-probe.jar")==meta["probe"]
    checks["jarHash"] = sha(probes/"early-warning-0.1.6.9.jar")==meta["jarSha256"]
    companion = meta.get("companionSha")
    cp = probes/"transition-client-timing.jar"
    checks["companionHash"] = sha(cp)==companion if companion and cp.is_file() else (not companion and not cp.exists())
    checks["modCount"] = meta["modCount"]==reference["modCount"]+int(bool(companion))
    inputs = {s.replace("\\","/") for s in meta["seedInputFiles"]}
    regime_files = set(manifest["files"]) if regime in ("disk","resident") else set()
    if regime=="resident": regime_files.add("data/chunks.dat")
    checks["seedContents"] = inputs==({"level.dat"}|regime_files)
    if "regime" in meta:
        checks["terrainStaged"] = meta["terrainProvenance"]==("new seed "+meta["templateSha256"] if regime=="cold" else ref_sha+"/"+regime)
    full = set(map(tuple,manifest["full"]))
    forced = set(map(tuple,manifest["forced"]))
    cycles = [cycle_evidence(ticks,frames,i,regime) for i in (1,2)]
    cores = [cells_for_segment(ticks,c,full,forced,regime) for c in CENTRES]
    if regime=="cold":
        checks["measuredCold"] = int(session["measuredFreshUnloadedTicks"])>=20
    if regime in ("resident","disk"):
        checks["preSavedCoreFull"] = all(c["templateFullCells"]==c["expectedTemplateCells"] and c["traversedDistinct"]>0 for c in cores)
    if regime=="resident":
        checks["traversedResidentCore"] = all(c["observedSamples"] and c["firstSampleFull"]==c["traversedDistinct"] for c in cores)
    checks["knownRegime"] = regime in ("cold","disk","resident")
    data = defaultdict(list)
    ends = {}
    for a,b in zip(ticks,ticks[1:]):
        phase = a["phase"]
        if phase not in PHASES[1:-1]:continue
        fields = list("xyz")
        step = math.dist([float(a[k]) for k in fields], [float(b[k]) for k in fields])
        work = (int(a["endNano"])-int(a["startNano"]))/1e6
        if phase.startswith(("down","low")):
            data["brakeWork"].append(work)
            data["brakeSteps"].append(step)
        data["work"].append(work)
        data["steps"].append(step)
    for a,b in zip(ticks,ticks[1:]):
        if int(b["routeTick"])!=int(a["routeTick"])+1: continue
        if b["phase"].startswith(("down","low")):
            data["brakeGaps"].append((int(b["startNano"])-int(a["startNano"]))/1e6)
        if b["phase"] in PHASES[1:-1]:
            data["gaps"].append((int(b["startNano"])-int(a["startNano"]))/1e6)
    gate_nanos = [g[3] for cycle in cycles for g in cycle["gateChanges"] if g[0:2]==("0","1")]
    windows = [defaultdict(list) for _ in gate_nanos]
    for a,b in zip(frames,frames[1:]):
        ns, ns_end = int(a["nano"]),int(b["nano"])
        ms = (ns_end-ns)/1e6
        if a["phase"] in PHASES[1:-1]:
            data["frames"].append(ms)
            if a["phase"].startswith("up"):data["accelFrames"].append(ms)
        for w,gate in zip(windows,gate_nanos):
            if gate-1_000_000_000<=ns<gate+1_000_000_000:
                part = "pre" if ns<gate else "post"
                w[part].append(ms)
                data[part+"GateFrames"].append(ms)
                data["aroundGateFrames"].append(ms)
    for phase in PHASES[1:]:
        selected = [r for r in ticks if r["phase"]==phase]
        if not selected: continue
        tail = selected[-20:]
        work = [(int(r["endNano"])-int(r["startNano"]))/1e6 for r in tail]
        gaps = [(int(b["startNano"])-int(a["startNano"]))/1e6 for a,b in zip(tail,tail[1:])]
        ends[phase] = dict(worldTick=int(selected[-1]["worldTick"]),
                           counters={k:int(selected[-1][k]) for k in COUNTERS if k in selected[-1]},
                           last20Server=tick_summary(work,gaps), last20WorstSpacingMs=mm(max(gaps)) if gaps else None)
    report = dict(path=str(run), jar=meta["jarSha256"],role=meta["role"],regime=regime,
                  sparkBackground=meta.get("sparkBackgroundProfiler"),probe=meta["probe"],companion=companion,
                  checks=checks, cycles=cycles, centreResidency=cores, endingCounters=ends,
                  aroundGateByCycle=[{k:frames_summary(w[k]) for k in ("pre","post")} for w in windows])
    report["nearGeometry"]=near_geometry(run,cycles)
    report["qualified"] = all(checks.values()) and all(all(c["checks"].values()) for c in cycles)
    return report, data


def expected_phase(north):
    if north<3072: return "approach"
    if north>=8272: return "ended"
    cycle = 1 if north<5672 else 2
    d = (north-3072)%2600
    phase = "down" if d<440 else "low" if d<760 else "up" if d<1200 else "high"
    return phase+str(cycle)


def metrics(d):
    return {"downAndLowTick":tick_summary(d["brakeWork"],d["brakeGaps"]),
            "wholeTick":tick_summary(d["work"],d["gaps"]),
            "maxDownAndLowStepBlocks": mm(max(d["brakeSteps"])) if d["brakeSteps"] else None,
            "maxWholeStepBlocks":mm(max(d["steps"])) if d["steps"] else None,
            "wholeFrame":frames_summary(d["frames"]),"accelerationFrame":frames_summary(d["accelFrames"]),
            "beforeAccelGate":frames_summary(d["preGateFrames"]),"afterAccelGate":frames_summary(d["postGateFrames"]),
            "aroundAccelGate":frames_summary(d["aroundGateFrames"])}


def comparisons(groups,reports):
    by_path={r["path"]:r for r in reports}
    output=[]
    for c in groups:
        if c["role"]!="candidate" or c["sparkBackground"] is not True:continue
        baselines=[b for b in groups if b["role"]=="base" and
                   all(b[k]==c[k] for k in ("regime","sparkBackground","probe","companion"))]
        if not baselines:
            output.append(dict(regime=c["regime"],candidate=c["jar"],eligible=False,reason="no matched baseline"))
        for b in baselines:
            pairs=[]
            for side in (b,c):
                runs=[by_path[p] for p in side["runs"]]
                entries=[g for r in runs for g in r["nearGeometry"].get("gates",[]) if not g["toFast"]]
                sides=dict(nRuns=len(runs), qualified=sum(r["qualified"] for r in runs),
                           nBrakeGeometryGates=len(entries),
                           brakeGeometrySampledGates=sum(bool(g["samples"]) for g in entries),
                           incompleteOrOverflowGeometryRuns=sum(not r["nearGeometry"]["sampled"] or
                               r["nearGeometry"].get("partialSnapshots",0)>0 or r["nearGeometry"].get("overflowEvents",0)>0 for r in runs),
                           initial3x3CompleteMs=[g.get("initialFixed3x3ReadyMs") for g in entries],
                           current3x3CompleteMs=[v["confirmedMs"] if (v:=g.get("current3x3ReadyTwoSamples")) is not None else None for g in entries],
                           perRunBeforeAccel=[r["metrics"]["beforeAccelGate"] for r in runs],
                           perRunMaxBrakeTickMs=[r["metrics"]["downAndLowTick"]["worstMs"] for r in runs])
                pairs.append(sides)
            left=c["metrics"]["beforeAccelGate"]; right=b["metrics"]["beforeAccelGate"]
            sufficient=all(v["nRuns"]>=3 and v["qualified"]==v["nRuns"] for v in pairs)
            has_frames=left["n"]>0 and right["n"]>0
            if has_frames:
                nn=left["thresholdsMs"]["16.67"]["count"];nd=left["n"]
                bn=right["thresholdsMs"]["16.67"]["count"];bd=right["n"]
            rel = (nn*bd)/(bn*nd) if has_frames and bn else None
            passed=(rel is not None and rel<=.5 and c["metrics"]["downAndLowTick"]["worstMs"]<200)
            geometry_complete = all(v["brakeGeometrySampledGates"]==2*v["nRuns"] and
                                    v["incompleteOrOverflowGeometryRuns"]==0 for v in pairs)
            output.append(dict(regime=c["regime"],base=b["jar"],candidate=c["jar"],eligible=sufficient,
                           preAccelOver16_67FractionRatio=rel,
                           ratioUndefined=not has_frames or bn==0,
                           numericalGatesMet=passed if sufficient else None,
                           hasCompleteNearGeometryEvidence=geometry_complete,
                           baseDetails=pairs[0],candidateDetails=pairs[1]))
    return output


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("runs",nargs="+",type=Path)
    parser.add_argument("--out",type=Path,help="JSON output; default prints JSON to stdout")
    args = parser.parse_args()
    routes = [p.resolve() for p in args.runs]
    if len(routes)!=len(set(routes)):parser.error("each run directory may be included once")
    ref = read_json(BASE/"settings.json")
    manifest_path = terrain.reference/"manifest.json"
    manifest,ref_sha = read_json(manifest_path),sha(manifest_path)
    reports = []
    grouped = defaultdict(list)
    for path in routes:
        try:
            report, data = collect(path,ref,manifest,ref_sha)
            report["metrics"] = metrics(data)
            group = (report["role"],report["jar"],report["regime"],report["sparkBackground"],report["probe"],report["companion"])
            grouped[group].append((report,data))
        except (OSError,ValueError,KeyError) as e:
            report = {"path":str(path),"qualified":False,"readError":str(e)}
        reports.append(report)
    groups = []
    for key,rows in grouped.items():
        pool = defaultdict(list)
        for report,data in rows:
            for k,v in data.items():pool[k].extend(v)
        groups.append(dict(zip(("role","jar","regime","sparkBackground","probe","companion"),key),
                           nRuns=len(rows),qualifiedRuns=sum(r["qualified"] for r,d in rows),
                           runs=[r["path"] for r,d in rows], metrics=metrics(pool)))
    signatures = {(r["probe"],r["companion"],r["sparkBackground"]) for r in reports if "checks" in r}
    result = {"exactFixtureAcrossInputRuns":len(signatures)==1 and all(
        "checks" in r and all(r["checks"].get(k,False) for k in FIXED+("modCount","baselineMods","probeHash","companionHash")) for r in reports),
        "definitions":{
        "grouping":"same role, jar, regime, sampler, probe and companion; all readable runs retained, including failed qualifications",
        "frame":"real consecutive RenderTick START intervals, attributed by start; gate anchor is the first server tick END observing the changed gate",
        "low":"1000 divided by mean of longest ceil(1% of frame count) intervals in milliseconds",
        "tps":"1000 times count divided by summed start-to-start durations for consecutive route ticks, grouped by phase at interval end",
        "residency":"preSavedFull is staged disk metadata, firstSampleFull is centre getChunkNow at first sampled arrival; neither proves residency before arrival",
        "endCounters":"final snapshots of each geographic phase and work/spacing of its last 20 samples; held* are server gate queues, handedOut is tracked handouts; clientLoads is cumulative, not outstanding mesh work",
        "rates":"thresholds are strictly greater than the specified ms; perMinute is normalized by sum of selected frame intervals",
        "geometry":"within 5s of each gate END, camera-centred 3x3 columns' top nonempty sections require isBuilt plus HAS_BLOCK_GEOMETRY. Initial fixed area is censored once the camera leaves that original centre. Current/moving area requires two consecutive complete observations. Milestones are sampled delays, not exact upload times.",
        "performanceCriteria":"within each terrain regime: >=3 route-qualified full runs per role, same companion/probe, spark on; pooled fraction of frames >16.67 ms in the second preceding acceleration gate <=50% of baseline, and every candidate down+low tick <200 ms. Zero baseline slow frames makes ratio undefined. Track absolute data per run plus geometry and censoring; comparisons without qualified geometry cannot establish equivalent visual recovery.",
    },"groups":groups,"runs":reports,"comparisons":comparisons(groups,reports)}
    payload = json.dumps(result,ensure_ascii=False,indent=2)
    if args.out:args.out.write_text(payload+"\n",encoding="utf8")
    else:print(payload)
    return 0 if all(r["qualified"] for r in reports) else 2


if __name__=="__main__":
    sys.exit(main())
