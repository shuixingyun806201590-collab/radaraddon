"""Collect two visual-only flights with the original R8 Windows capture probe."""
import argparse
import csv
import json
import math
import os
from pathlib import Path
import shutil
import struct
import subprocess
import sys
import uuid
import zlib

import flight

VISUAL_LAUNCH = "e568e85dcbd96d4ebe18a96a5e671bb34a8463307f2114bcf52d2952ce0be8b6"
VISUAL_PROBE = "376fb55aa08c2eeea6cb1d61a0cae977d6317f82608f99cb444715bbb0c8bcbf"
NAMES = tuple(f"phase-{i}" for i in range(10)) + tuple(
    f"landing-{i}" for i in (1, 20, 60, 120, 240, 400, 600, 800, 950)
)


def check_png(path, width, height, *, startup=False):
    with path.open("rb") as source:
        flight.verify(source.read(8) == b"\x89PNG\r\n\x1a\n", f"Invalid PNG: {path}")
        first, image_data = True, False
        while True:
            head = source.read(8)
            flight.verify(len(head) == 8, f"Truncated PNG: {path}")
            length, kind = struct.unpack(">I4s", head)
            flight.verify(length <= path.stat().st_size - source.tell() - 4, f"Invalid PNG size: {path}")
            data = source.read(length)
            crc, = struct.unpack(">I", source.read(4))
            flight.verify(zlib.crc32(data, zlib.crc32(kind)) == crc, f"Bad PNG checksum: {path}")
            if first:
                flight.verify(kind == b"IHDR" and length == 13, f"Missing PNG dimensions: {path}")
                size = struct.unpack(">II", data[:8])
                # The original Windows probe captured phase 0 before its final window resize.
                allowed = {(width, height), (2560, 1575)} if startup else {(width, height)}
                flight.verify(size in allowed, f"Unexpected PNG dimensions {size} for {path}")
                first = False
            if kind == b"IDAT" and length:
                image_data = True
            if kind == b"IEND":
                flight.verify(image_data and length == 0 and not source.read(1), f"Incomplete PNG: {path}")
                return size


def camera_records(path):
    records = {}
    with path.open(encoding="utf-8-sig", newline="") as src:
        for name, *fields in csv.reader(src):
            flight.verify(name in NAMES and name not in records, f"Unexpected capture {name!r}")
            values = dict(field.split("=", 1) for field in fields)
            camera = [float(x) for x in values["camera"].split("/")]
            position = [float(x) for x in values["position"].split("/")]
            speed = float(values["speed"])
            flight.verify(len(camera) == 2 and len(position) == 3 and
                          all(math.isfinite(x) for x in [*camera, *position, speed]), f"Invalid camera row {name}")
            records[name] = dict(worldTick=int(values["worldTick"]), elapsedMs=int(values["elapsedMs"]),
                                 speed=speed, position=position, camera=camera, gl=int(values["gl"]),
                                 stable=values["stable"])
    flight.verify(set(records) == set(NAMES), "Expected ten flight phases and nine landing captures")
    return records


def publish_captures(run, side, out):
    cams = camera_records(run / "visual.csv")
    folder = out / (side + "v")
    folder.mkdir(parents=True)
    for name in ("session.txt", "settings.json", "visual.csv", "visual-dh.txt", "process-exit.json"):
        shutil.copyfile(run/name, folder/name)
    for name, meta in cams.items():
        src = run/(name+".png")
        dest = folder/src.name
        meta["dimensions"] = check_png(src, flight.R8["renderWidth"], flight.R8["renderHeight"], startup=name=="phase-0")
        shutil.copyfile(src, dest)
        meta.update(path=str(dest), relative=dest.relative_to(out).as_posix(), sha256=flight.digest(dest))
    return cams


def make_manifest(arms):
    pairs, errors = [], []
    for name in NAMES:
        a, b = (arms[side]["captures"][name] for side in ("A", "B"))
        for side, cam in (("A", a), ("B", b)):
            if cam["gl"]:
                errors.append({"side": side, "capture": name, "gl":cam["gl"]})
        same_size = a["dimensions"] == b["dimensions"]
        flight.verify(same_size or name == "phase-0", f"Visual pair has different PNG dimensions for {name}")
        delta = [(v-u+180) % 360 - 180 for u,v in zip(a["camera"], b["camera"])]
        pairs.append(dict(name=name+".png", A=a["path"], B=b["path"], relativeA=a["relative"],
                          relativeB=b["relative"], comparableDimensions=same_size, dimensionsA=a["dimensions"],
                          dimensionsB=b["dimensions"], positionDeltaBlocks=math.dist(a["position"], b["position"]),
                          yawDeltaDegrees=delta[0], pitchDeltaDegrees=delta[1]))
    return dict(capturesComplete=True, pixelReview="pending", glErrors=errors, arms=arms, pairs=pairs)


def visual_launcher(bench):
    dh_dir = bench / "dh-ab-1205"
    text = flight.source(dh_dir/"visual_launch.py", VISUAL_LAUNCH)
    flight.source(bench/"route_run_dh_ab.py", flight.WORKER)
    flight.verify(flight.digest(dh_dir/"visual-probe.jar") == VISUAL_PROBE, "Unexpected R8 visual probe")
    # Use the pinned visual.jar even if source timestamps changed when transferring the bench.
    line, = [s for s in text.splitlines(keepends=True) if s.startswith("if (v/'DhAbVisual.java').stat()")]
    text = flight.replace_once(text, line, "")
    compile(text, str(dh_dir/"visual_launch.py"), "exec")
    return dh_dir/f"r9_visual_{uuid.uuid4().hex}.py", text


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("bench","ew","stock","candidate","out"):
        parser.add_argument("--"+name, type=Path, required=True)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    bench, ew, stock, candidate = (p.resolve(strict=True) for p in (args.bench,args.ew,args.stock,args.candidate))
    flight.verify(stock.name == candidate.name and flight.digest(stock) == flight.STOCK and
                  flight.digest(ew) == flight.R8["jarSha256"], "Wrong DH baseline, EW or candidate name")
    flight.verify_candidate(stock,candidate)
    jvm = json.loads((bench.parent/"isolated-launch.json").read_text(encoding="utf-8-sig"))["jvm"]
    common_flags = jvm + [os.environ.get(k,"") for k in ("JDK_JAVA_OPTIONS","JAVA_TOOL_OPTIONS","_JAVA_OPTIONS")]
    flight.verify(not any("r9-ap2-" in s.lower() or "radar.worldgen.ap2." in s.lower() for s in common_flags),
                  "Unexpected AP2 trial flags in DH visual run")
    entry, source = visual_launcher(bench)
    config = json.loads((bench/"dh-ab-1205/config-migration-diff.json").read_text(encoding="utf-8-sig"))["old"]
    if args.check:
        print("Visual inputs and both pinned R8 entry points verified.")
        return
    flight.verify(os.name == "nt", "The original Windows flight bench is required")
    out = args.out.resolve()
    out.mkdir(parents=True, exist_ok=False)
    arms, reference = {}, None
    with entry.open("x", encoding="utf8") as f:
        f.write(source)
    try:
        for side, jar in (("A",stock),("B",candidate)):
            env = dict(os.environ,DH_AB_VERSION="2.4.5-b",DH_AB_JAR=str(jar),DH_AB_SHA=flight.digest(jar))
            log = out/(side+"-launch.log")
            with log.open("xb") as f:
                subprocess.run([sys.executable,"-X","utf8",str(entry),str(ew)],cwd=bench,env=env,
                               stdout=f,stderr=subprocess.STDOUT,check=True)
            runs = [Path(line) for line in log.read_text(encoding="utf-8-sig").splitlines()
                    if Path(line).is_absolute() and Path(line).parent == bench/"runs" and Path(line).is_dir()]
            flight.verify(len(runs) == 1 and str(runs[0]) != arms.get("A",{}).get("run"), "Unexpected visual run path")
            run = runs[0]
            rec = flight.verify_flight(run,jar,"",None,config,probe_sha=VISUAL_PROBE)
            same = rec["peers"],rec["jvmWithoutTrialFlags"]
            flight.verify(reference is None or same == reference, "Visual peers or JVM differ between A and B")
            reference = same
            rec["captures"] = publish_captures(run,side,out)
            arms[side] = rec
    finally:
        entry.unlink(missing_ok=True)
    data = make_manifest(arms)
    review = ["# 同航线画面对照", "", "A 使用官方 DH，B 使用候选。截图轮独立于性能计时。记录中的坐标和镜头角度取自截图附近的游戏帧。阶段 0 包含窗口启动调整，若两侧尺寸不同会单独标注。", "",
              "| 航段 | 官方 DH | 候选 DH | 位置差（格） | 偏航 / 俯仰差（度） |","|---|---|---|---:|---:|"]
    for pair in data["pairs"]:
        suffix = "" if pair["comparableDimensions"] else "（启动窗口尺寸不同）"
        review.append(f"| {pair['name']}{suffix} | [A]({pair['relativeA']}) | [B]({pair['relativeB']}) | {pair['positionDeltaBlocks']:.2f} | {pair['yawDeltaDegrees']:.2f} / {pair['pitchDeltaDegrees']:.2f} |")
    (out/"review.md").write_text("\n".join(review)+"\n", encoding="utf8")
    (out/"manifest.json").write_text(json.dumps(data,indent=2)+"\n",encoding="utf8")


if __name__ == "__main__":
    main()
