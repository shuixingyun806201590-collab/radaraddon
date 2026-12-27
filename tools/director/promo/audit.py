"""Read-only audit of a director promo. Produces report.json and per-frame measurements."""
import argparse
import csv
import hashlib
import json
import math
from pathlib import Path
import re
import subprocess
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import assemble_cut as cut
from assemble_promo import merge_manifests
from validate_director_plan import read_json, require, validate, duration

TOTAL = 1134
FPS = 30
FADE = TOTAL - 24


def ff(*args):
    r = subprocess.run([cut.executable(), "-hide_banner", "-nostdin", "-nostats", "-xerror",
                        "-filter_threads", "1", "-threads", "2", *args, "-f", "null", "-"],
                       capture_output=True, encoding="utf-8", errors="replace")
    require(r.returncode == 0, r.stderr[-800:])
    return r.stderr


def read_stats(log):
    data = re.findall(r"\bn:\s*(\d+)\s+pts:\s*(-?\d+)\s+pts_time:\s*(\S+).*?\bs:(\d+x\d+)"
                      r".*?mean:\[(\d+).*?stdev:\[([\d.]+)", log)
    pblack = {int(n): int(p) for n, p in re.findall(r"\bframe:(\d+)\s+pblack:(\d+)", log)}
    require(data and len(data) == len(pblack), "FFmpeg frame statistics incomplete")
    rows = []
    for i, (n, pts, t, size, y, sd) in enumerate(data):
        require(i == int(n), "unknown frame index")
        rows.append(dict(n=i, pts=int(pts), sec=float(t), size=size, Y=int(y),
                         sigmaY=float(sd), black_pct=pblack[i]))
    return rows


def video(src, name, csvout, png=False):
    args = ["-framerate", "30", "-start_number", "0", "-start_number_range", "1"] if png else []
    log = ff(*args, "-i", src, "-map", "0:v:0", "-an", "-vf",
             "format=yuv420p,blackframe=amount=0:threshold=25,showinfo")
    rows = read_stats(log)
    csvout.writerows(dict(source=name, **row) for row in rows)
    return rows, log.partition("Stream mapping:")[0]


def brief(rows):
    return dict(count=len(rows), firstY=rows[0]["Y"], minY=min(r["Y"] for r in rows),
                lastY=rows[-1]["Y"], maxBlackPct=max(r["black_pct"] for r in rows),
                nearBlack=[r["n"] for r in rows if r["black_pct"] >= 98 or r["Y"] <= 20],
                flat=[r["n"] for r in rows if r["sigmaY"] < 1])


def soundtrack(src):
    log = ff("-i", src, "-map", "0:a:0", "-vn", "-af", "loudnorm=I=-14:TP=-2:LRA=11:print_format=json")
    summary = json.loads(re.findall(r'\{\s*"input_i"\s*:[^{}]+\}', log)[-1])
    return {name: float(summary["input_" + k]) for name, k in
            (("integrated_LUFS", "i"), ("peak_dBTP", "tp"), ("range_LU", "lra"))}


def audit(plan_file, movie, dest):
    plan = read_json(plan_file)
    validate(plan)
    folder = plan_file.parent / "exports" / plan["takeId"]
    paths = sorted(p for p in folder.glob("manifest_*.json")
                   if re.fullmatch(r"manifest_[0-9]+\.json", p.name))
    manifest, folder = merge_manifests(plan, paths)
    inputs = cut.sources(plan, manifest, folder)
    errors = []
    def check(test, reason):
        if not test:
            errors.append(reason)

    dest.mkdir(parents=True, exist_ok=True)
    report = dict(take=plan["takeId"], movie=movie.name, sha256=hashlib.sha256(movie.read_bytes()).hexdigest(),
                  rule="Y is mean limited-range luma. Near black = mean Y <=20 or >=98% pixels Y<25. Flat = SD Y<1. Frame numbers start at 0; PNG indices local to each camera.",
                  errors=errors, manifestCount=len(paths), missingModels=manifest.get("missingModels", 0),
                  unavailableSounds=manifest.get("unavailableSounds", 0), segments=[])
    with (dest / "frames.csv").open("w", encoding="utf-8", newline="") as f:
        writer = csv.DictWriter(f, ["source", "n", "pts", "sec", "size", "Y", "sigmaY", "black_pct"])
        writer.writeheader()
        rows, header = video(movie, "final", writer)
        streams = re.findall(r"^\s*Stream #0:[^\n]+", header, re.M)
        report["streams"] = [x.strip() for x in streams]
        check(len(streams) == 2 and "Video: h264" in header and "Audio: aac" in header
              and "48000 Hz, stereo" in header and "30 fps" in header, "stream layout")
        check(all(r["size"] == "1920x1080" for r in rows), "video size")
        length = re.search(r"Duration:\s+(\d+:\d+:\d+\.\d+)", header).group(1)
        report["duration"] = length
        check(length == "00:00:37.80", "container duration")
        report["decodedFrames"] = len(rows)
        check(len(rows) == TOTAL, "frame count")
        require(len(rows) >= TOTAL, "truncated video")
        err = max(abs(r["sec"] - r["n"] / FPS) for r in rows)
        report["maxPtsErrorMs"] = round(err * 1000, 3)
        check(err < .0001 and all(b["pts"] - a["pts"] == 1000 for a, b in zip(rows, rows[1:])), "timestamps")
        pre = report["beforeFade"] = brief(rows[:FADE])
        check(not pre["nearBlack"] and not pre["flat"], "black/flat before fade")
        report["seconds14to15_including_end"] = brief(rows[420:451])
        fade = report["outroY"] = [r["Y"] for r in rows[FADE:]]
        check(fade[-1] == 16 and fade[0] > fade[-1] + 15
              and all(b <= a + 3 for a, b in zip(fade, fade[1:])), "outro fade")
        total = 0
        start = 0
        elapsed = 0.
        for clip, segment, (pattern, wav) in zip(plan["timeline"], manifest["segments"], inputs):
            name = clip["camId"]
            frames, _ = video(pattern, name, writer, png=True)
            elapsed += duration(clip)
            end = round(elapsed * FPS)
            s = brief(frames)
            check(s["count"] == segment["frameCount"], name + " count")
            check(not s["nearBlack"] and not s["flat"], name + " source black/flat")
            total += s["count"]
            report["segments"].append(dict(camId=name, outputFramesInclusive=[start, end-1],
                                           source=s, final=brief(rows[start:end]), gameAudio=wav is not None))
            print(name, "PNG count, first/min/last Y", len(frames), s["firstY"], s["minY"], s["lastY"], flush=True)
            start = end
        report["sourceFrames"] = total
        check(start == TOTAL, "timeline duration")
        for path in paths:
            for seg in read_json(path)["segments"]:
                if seg["camId"] != "preroll":
                    continue
                pattern = cut.local_file(folder, seg["frames"], "%06d.png")
                warmup = video(pattern, "preroll", writer, png=True)[0]
                report["excludedPreroll"] = stats = brief(warmup)
                check(len(warmup) == seg["frameCount"] and not stats["nearBlack"]
                      and not stats["flat"], "preroll count/black/flat")

    audio = report["audio"] = soundtrack(movie)
    check(all(math.isfinite(v) for v in audio.values()) and audio["peak_dBTP"] < 0, "audio peak or silence")
    report["passed"] = not errors
    path = dest / "report.json"
    path.write_text(json.dumps(report, indent=2, ensure_ascii=False), encoding="utf-8")
    print(path, "errors", errors, "14-15", report["seconds14to15_including_end"], "fade", fade, "audio", audio)
    return int(bool(errors))


if __name__ == "__main__":
    p = argparse.ArgumentParser()
    p.add_argument("plan", type=Path)
    p.add_argument("movie", type=Path)
    p.add_argument("dest", type=Path)
    opts = p.parse_args()
    sys.exit(audit(opts.plan, opts.movie, opts.dest))
