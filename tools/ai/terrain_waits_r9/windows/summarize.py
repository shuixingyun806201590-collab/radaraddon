"""Summarize the original machine's six timed DH flights and two visual flights."""
import argparse
import csv
import json
import math
import statistics
from pathlib import Path

LABELS = ("A1", "B1", "B2", "A2", "A3", "B3")
RAW = ("whole-frame.jfr", "whole-frame.csv", "whole-scopes.csv", "chunk-client.csv",
       "chunk-server.csv", "ticks.csv", "dh-waits.tsv", "dh-jfr.tsv", "slow-segments.json",
       "session.txt", "whole-summary.txt")


def read_json(path):
    return json.loads(path.read_text(encoding="utf-8-sig"))


def acceleration(path):
    """R8 compare.py defines acceleration as consecutive, same-phase rows in phases 3 and 7."""
    starts = {}
    with path.open(encoding="utf-8-sig", newline="") as f:
        for row in csv.DictReader(f):
            if row["marker"] == "runBegin":
                starts[int(row["row"])] = int(row["phase"]), int(row["nano"])
    times = []
    for index, (phase, start) in starts.items():
        following = starts.get(index + 1)
        if phase in (3, 7) and following and following[0] == phase:
            times.append((following[1] - start) / 1e6)
    if not times or min(times) <= 0:
        raise ValueError("Expected positive acceleration frame durations")
    times.sort()
    slowest = times[-math.ceil(len(times) * 0.01):]
    return {"frames": len(times), "low": 1000 / statistics.mean(slowest),
            "over50": sum(t > 50 for t in times), "maxMs": times[-1]}


def metrics(receipt, accel):
    flight, waits = receipt["flight"], receipt["waits"]
    frames = waits["longFrames"]
    if flight["over50"] != len(frames):
        raise ValueError("JFR overlap and whole-flight long-frame counts differ")
    flywheel = sum(any("flywheel" in e["stack"].lower() for e in f["renderWaits"]) for f in frames)
    stalls = sum(bool(f["allocationStalls"]) for f in frames)
    return {"flight": flight, "acceleration": accel, "terrain": receipt["terrain"],
            "renderWaitMs": waits["measuredRenderWaitMs"],
            "stallThreadMs": waits["measuredZAllocationStallThreadMs"],
            "longFramesWithFlywheelRenderWait": flywheel,
            "longFramesWithAllocationStall": stalls}


def directional(pairs, extract, *, higher):
    changes = [extract(b) - extract(a) for a, b in pairs]
    return {"improved": sum((d > 0 if higher else d < 0) for d in changes),
            "tied": changes.count(0), "worse": sum((d < 0 if higher else d > 0) for d in changes),
            "differencesBminusA": changes, "medianDifference": statistics.median(changes)}


def add_file(files, source, dest, *, compress):
    if not source.is_file() or source.stat().st_size == 0:
        raise ValueError(f"Missing evidence {source}")
    files.append({"source": str(source.resolve()), "path": dest, "gzip": compress})


def report(runs, directions, views, gl_errors):
    lines = ["# DH 普通飞行实机对照", "",
             "A 为原版 DH，B 为跳过无监听器事件派发的候选。六个性能航次以同序号配对；画面另跑两个航次。",
             "", "| 航次 | 全程 1% low | 加速段 1% low | >50 ms 帧 / 总帧 | 最长帧 ms | 含 Flywheel 等待的长帧 | 含分配等待的长帧 | 落地补齐 13 圈 s | 末次缺块 |",
             "|---|---:|---:|---:|---:|---:|---:|---:|---:|"]
    for label in ("A1","B1","A2","B2","A3","B3"):
        r = runs[label]
        f = r["flight"]
        g = r["terrain"]["landingRecovery"]["full13Missing"]
        recovery = g["firstCompleteAfterStableSeconds"]
        gap = g["lastGapAfterStable"]
        lines.append(f"| {label} | {f['low']:.2f} | {r['acceleration']['low']:.2f} | {f['over50']} / {f['frames']} | "
                     f"{f['maxMs']:.2f} | {r['longFramesWithFlywheelRenderWait']} | {r['longFramesWithAllocationStall']} | "
                     f"{'未观察到' if recovery is None else format(recovery, '.3f')} | {'缺采样' if gap is None else gap} |")
    lines.extend(["", "| 成对变化 | 改善 | 持平 | 变差 |", "|---|---:|---:|---:|"])
    for label, key in (("全程 1% low", "low"),("加速段 1% low","accelLow"),
                       ("超过 50 ms 帧数","over50"),("含分配等待的长帧数","stallFrames")):
        d = directions[key]
        lines.append(f"| {label} | {d['improved']} | {d['tied']} | {d['worse']} |")
    lines.extend(["", f"已保存 {len(views)} 对按航段及截图编号配对的原图。原图用于检查缺地形、海面和地平线。图像张数不用于判断画质。", "",
                  "等待事件沿用 R8 的 10 ms 采集门槛。同一长帧可包含多个线程同时等待。完整 JFR、逐帧和区块原始数据可用于逐项复核。",
                  "", "comparison.json 保留有效样本数、各航段前方缺块、13 圈与 14 圈恢复状态、各轮模组指纹以及原图索引。"])
    lines.extend(["", f"截图时记录到的非零 GL 错误数为 {len(gl_errors)}。画面复核状态为待检查。", "",
                  "| 截图 | 原版 | 候选 | 位置差（格） | 偏航差（度） | 俯仰差（度） |",
                  "|---|---|---|---:|---:|---:|"])
    for view in views:
        lines.append(f"| {view['name']}{'' if view['comparableDimensions'] else '（尺寸不同）'} | [A]({view['A']}) | [B]({view['B']}) | {view['positionDeltaBlocks']:.2f} | "
                     f"{view['yawDeltaDegrees']:.2f} | {view['pitchDeltaDegrees']:.2f} |")
    return "\n".join(lines) + "\n"


def main(root):
    files, runs, peers, dh_hashes = [], {}, None, {}
    seen_dirs = set()
    for label in LABELS:
        rec = read_json(root / "flight" / (label + ".json"))
        run = Path(rec["run"]).resolve(strict=True)
        if run in seen_dirs or rec["ap2"] is not None:
            raise ValueError(f"Repeated run or unintended AP2 input in {label}")
        seen_dirs.add(run)
        if peers is not None and peers != rec["peers"]:
            raise ValueError(f"Peer mods differ in {label}")
        peers = rec["peers"]
        arm = label[0]
        if dh_hashes.setdefault(arm, rec["dhSha256"]) != rec["dhSha256"]:
            raise ValueError(f"Inconsistent DH build in {label}")
        if (run / "session.txt").read_text().splitlines()[0] != "result=END":
            raise ValueError(f"Flight did not finish: {label}")
        runs[label] = metrics(rec, acceleration(run / "whole-frame.csv"))
        for name in RAW:
            add_file(files, run / name, f"raw/{label}/{name}", compress=name.endswith((".jfr",".csv",".tsv")))
    if len(set(dh_hashes.values())) != 2:
        raise ValueError("Expected distinct A and B builds")
    manifest = read_json(root / "visual/manifest.json")
    if not manifest["capturesComplete"] or not manifest["pairs"]:
        raise ValueError("Missing completed visual flights")
    for arm in ("A", "B"):
        visual_run = manifest["arms"][arm]
        if visual_run["dhSha256"] != dh_hashes[arm]:
            raise ValueError(f"Visual and timed DH builds differ for {arm}")
        # The visual flight uses its own pinned capture probe.
        for name in set(peers) | set(visual_run["peers"]):
            if name != "hse-bench-probe.jar" and peers.get(name) != visual_run["peers"].get(name):
                raise ValueError(f"Visual and timed mod differ in {arm}: {name}")
    views = []
    for pair in manifest["pairs"]:
        name = pair["name"]
        if Path(name).name != name or not name.lower().endswith(".png"):
            raise ValueError(f"Unexpected image name {name}")
        entry = {k: pair[k] for k in ("name","positionDeltaBlocks","yawDeltaDegrees","pitchDeltaDegrees","comparableDimensions")}
        for arm in ("A","B"):
            path = root / "visual" / pair["relative" + arm]
            dest = f"visual/{arm}v/{name}"
            add_file(files, path, dest, compress=False)
            entry[arm] = dest
        views.append(entry)
    pairs = [(runs[f"A{i}"], runs[f"B{i}"]) for i in range(1,4)]
    directions = {
        "low": directional(pairs, lambda r: r["flight"]["low"], higher=True),
        "accelLow": directional(pairs, lambda r: r["acceleration"]["low"], higher=True),
        "over50": directional(pairs, lambda r: r["flight"]["over50"], higher=False),
        "stallFrames": directional(pairs, lambda r: r["longFramesWithAllocationStall"], higher=False),
    }
    result = {"dhSha256": dh_hashes, "otherModsSha256": peers, "runs": runs,
              "pairedChanges": directions, "visualPairs": views,
              "visualGlErrors": manifest.get("glErrors"), "pixelReview": "pending"}
    (root / "comparison.json").write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    (root / "report.md").write_text(report(runs, directions, views, manifest["glErrors"]), encoding="utf-8")
    for name in ("report.md","comparison.json"):
        add_file(files, root / name, name, compress=False)
    (root / "evidence-files.json").write_text(json.dumps(files, ensure_ascii=False, indent=2), encoding="utf-8")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("result", type=Path)
    main(parser.parse_args().result.resolve(strict=True))
