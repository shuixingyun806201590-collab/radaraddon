"""Assemble approved director passes, including pickups from separate worlds.

python -B tools/director/v3/mix_v4.py edit.json output_directory [--check]
An edit specifies bgm, optional beats (default beats.json beside bgm), cuts and
optional screenshots. A cut specifies dir, beat (the IN point, "start" first),
optional camId, first, count, and optional kickTick in the source take. Instead
of naming beats, supply frames for each cut. All positions are zero based.
"""
import argparse
import hashlib
import json
import math
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import wave

import numpy as np
from PIL import Image

import beat_grid
from mix_v3 import FPS, TOTAL, SPF, FADE, KICKS, executable, endpoint, measure, read, require

EDITION = "v4"
FILM = "final_cut_38s_v4.mp4"
RATE = FPS * SPF


def digest(path):
    with path.open("rb") as fh:
        return hashlib.file_digest(fh, "sha256").hexdigest()


def segments(base):
    root = base.parent.parent
    approval = root / "approved.txt"
    lines = approval.read_text(encoding="utf8").splitlines()
    require(6 <= len(lines) <= 17 and lines[:2] == ["NATIVE_V3_PASS", base.name],
            f"Wrong take approval {approval}")
    gate = root / "gate.txt"
    files = [root / "takes" / (base.name + ".json"), root.parents[2] / "field.tsv", gate]
    batches = [root / f"batch{i}.json" for i in range(1, len(lines) - 4)]
    for path, expected in zip(files + batches, lines[2:], strict=True):
        require(digest(path) == expected, f"Changed source evidence {path}")
    require(gate.read_text(encoding="utf8").strip().splitlines()[-1:] == ["PASS"],
            f"Missing native event gate {gate}")
    result = {}
    for i, batch in enumerate(batches, 1):
        path = base / f"pass_{i}.json"
        plan, data = read(batch), read(path)
        require(plan["takeId"] == data["takeId"] == base.name and data["complete"] is True
                and data["fps"] == FPS and not data["missingModels"] and not plan["output"]["subtitles"]
                and (data["width"], data["height"]) == (1920, 1080), f"Incomplete export {path}")
        missing = data["unavailableSounds"]
        if missing:
            print(f"{path} unavailableSounds={missing}. No replacements.", file=sys.stderr)
        proof = dict(takeId=base.name, passId=i, passSha256=digest(path), approvedSha256=digest(approval),
                     takeSha256=lines[2], gateSha256=lines[4], unavailableSounds=missing)
        for j, (src, shot) in enumerate(zip(data["segments"], plan["timeline"], strict=True), 1):
            ticks = src["endTick"] - src["startTick"]
            require(all(src[key] == shot[key] for key in ("camId", "startTick", "endTick"))
                    and ticks > 0 and src["frameCount"] == (ticks * FPS + 19) // 20,
                    f"Shot does not match approved batch {path} #{j}")
            require(re.fullmatch(rf"run_\d+/shot_{j:03d}/%06d\.png", src["frames"]),
                    f"Unexpected director path {src['frames']}")
            folder = (base / src["frames"]).resolve().parent
            require(folder.is_relative_to(base) and folder not in result, f"Ambiguous source {folder}")
            if "audio" in src:
                require(plan["output"]["audio"] and (base / src["audio"]).resolve() == folder / "audio.wav",
                        f"Unexpected game sound source {folder}")
            result[folder] = dict(src, **proof)
    return result


def schedule(rows, grid):
    points = [{"id": "start", "frame": 0, "sample": 0, "errorMs": 0}, *grid["cuts"], *grid["secondary"]]
    by_id = {p["id"]: p for p in points}
    by_frame = {p["frame"]: p for p in points}
    require(1 <= len(rows) <= len(points), "Empty or excessive cut list")
    at, cuts = 0, []
    for index, row in enumerate(rows):
        mark = by_frame.get(at)
        require(mark and row.get("beat", mark["id"]) == mark["id"], f"Off-grid cut #{index+1} at {at}")
        if "frames" in row:
            length = row["frames"]
        elif index + 1 == len(rows):
            length = TOTAL - at
        else:
            nxt = rows[index + 1].get("beat")
            require(nxt in by_id, f"Missing or unknown next beat {nxt}")
            length = by_id[nxt]["frame"] - at
        require(type(length) is int and length > 0, f"Nonpositive or invalid length at {at}")
        cuts.append(dict(start=at, frames=length, beat=mark["id"], sample=mark["sample"],
                         errorMs=mark["errorMs"]))
        at += length
    require(at == TOTAL and cuts[-1]["frames"] > FADE and
            set(grid["voiceFrames"]) <= {s["start"] for s in cuts}, "Duration, ending or voice cuts missing")
    return cuts


def audio_info(folder, src, first, count):
    if "audio" not in src:
        return dict(sound=False)
    path = folder / "audio.wav"
    with wave.open(str(path), "rb") as wav:
        require(wav.getframerate() == RATE and wav.getnchannels() == 1 and wav.getsampwidth() == 2
                and wav.getnframes() == (src["endTick"] - src["startTick"]) * RATE // 20,
                f"Invalid game audio {path}")
        wav.setpos(first * SPF)
        samples = np.frombuffer(wav.readframes(count * SPF), "<i2").astype(float) / 32768
        require(len(samples) == min(count * SPF, wav.getnframes() - first * SPF), f"Short track {path}")
    rms = 10 * math.log10(max(1e-12, np.mean(samples**2)))
    # Limit already loud close passes, without lifting distant or silent microphones.
    return dict(sound=bool(np.any(samples)), audioSha256=digest(path), sourceRmsDb=round(rms, 2),
                gainDb=round(min(-10, -22 - rms), 2))


def preflight(edit):
    bgm = Path(edit["bgm"]).resolve(strict=True)
    grid = beat_grid.build(bgm)
    proof = read(Path(edit.get("beats", bgm.with_name("beats.json"))))
    require(all(proof.get(k) == v for k, v in grid.items()), "Beat grid disagrees with master")
    cuts = schedule(edit["cuts"], grid)
    sources, stills = {}, {10, TOTAL - FADE - 1}
    for row, cut in zip(edit["cuts"], cuts):
        folder = Path(row["dir"]).resolve(strict=True)
        base = folder.parents[1]
        if base not in sources:
            sources[base] = segments(base)
        require(folder in sources[base], f"Shot not in a completed pass {folder}")
        src = sources[base][folder]
        cam, length = src["camId"], cut["frames"]
        require(row.get("camId", cam) == cam, f"Camera mismatch {cam}")
        first = row.get("first", 0)
        count = row.get("count", src["frameCount"] - first)
        require(type(first) is type(count) is int and 0 <= first < first + count <= src["frameCount"]
                and (1/3 if cam == "bridge" else .5) <= count / length <= 2,
                f"Invalid source range or speed {cam}: {first}+{count} for {length} frames")
        last = first + count - 1
        for f in range(first, last + 1):
            require((folder / f"{f:06d}.png").is_file(), f"Missing frame {folder} #{f}")
        luma = {str(f): endpoint(folder / f"{f:06d}.png") for f in sorted({0, first, last, src["frameCount"] - 1})}
        kick = row.get("kickTick", KICKS.get(cam) if base.name.endswith("_wing_line") else None)
        pulse = None
        if kick is not None:
            source_frame = (kick - src["startTick"]) * FPS / 20 - first
            if 0 <= source_frame < count:
                pulse = min(length - 1, round(source_frame * length / count))
                stills.add(cut["start"] + pulse)
            else:
                require("kickTick" not in row, f"Kick outside trim {cam}")
        if "framing" in row:
            framing = row["framing"]
            require(isinstance(framing, list) and len(framing) == 7 and
                    all(type(v) is int for v in framing), "Invalid framing data")
            width, y, left, y2, right, begin, end = framing
            height = width * 9 // 16
            require(pulse is None and width % 32 == 0 and 800 <= width <= 1920 and
                    0 <= min(y,y2) <= max(y,y2) <= 1080-height and
                    0 <= min(left,right) <= max(left,right) <= 1920-width
                    and 0 <= begin < end < length, f"Invalid framing {cam}")
            cut["framing"] = framing
        cut.update(dir=str(folder), first=first, count=count, speed=count/length, sourceLuma=luma,
                   eventTicks=row.get("eventTicks", []),
                   kickFrame=pulse, **audio_info(folder, src, first, count),
                   **{k: v for k, v in src.items() if k not in ("frames", "audio")})
        stills.add(cut["start"] + length // 2)
    accents = {r["id"]: r for r in grid["cuts"]}
    require(any(accents["slow_fire"]["frame"] <= c["start"] < accents["cookoff"]["frame"]
                and .80 <= c["speed"] <= .85 for c in cuts), "Missing 0.80–0.85x firing shot")
    stills.update(grid["voiceFrames"])
    stills.update(edit.get("screenshots", []))
    require(len(stills) <= 96 and all(type(i) is int and 0 <= i < TOTAL for i in stills), "Invalid stills")
    return bgm, cuts, sorted(stills), accents


def encode(common, work, cut, index):
    folder = Path(cut["dir"])
    first, count, length = (cut[k] for k in ("first", "count", "frames"))
    cmd = common + ["-threads", "2", "-f", "image2", "-framerate", str(FPS), "-start_number", str(first),
                    "-start_number_range", "1", "-c:v", "png", "-i", str(folder / "%06d.png")]
    if cut["sound"]:
        cmd += ["-f", "wav", "-i", str(folder / "audio.wav")]
        sound = f"atrim=start_sample={first*SPF}:end_sample={(first+count)*SPF},asetpts=N/SR/TB"
        speed = count / length
        if speed < .5:
            sound += ",atempo=0.5"
            speed *= 2
        if speed != 1:
            sound += f",atempo={speed:.12f}"
        sound += f",volume={cut['gainDb']}dB,pan=stereo|c0=c0|c1=c0"
    else:
        cmd += ["-f", "lavfi", "-i", f"anullsrc=r={RATE}:cl=stereo"]
        sound = "anull"
    # Each shot owns its source-time slice. Fade 6 ms at its edges to suppress
    # clicks across takes. Never borrow a sound or shift the next shot's clock.
    total = length * SPF
    sound += (f",apad,atrim=end_sample={total},asetpts=N/SR/TB,afade=t=in:ns=288,"
              f"afade=t=out:ss={total-288}:ns=288")
    picture = (f"trim=end_frame={count},tpad=stop_mode=clone:stop=2,settb=1/90000,"
               f"setpts=round(N*3000*{length}/{count}),fps={FPS}:round=near,trim=end_frame={length}")
    k = cut["kickFrame"]
    if "framing" in cut:
        width, y, left, y2, right, begin, end = cut["framing"]
        fraction = f"clip((n-{begin})/{end-begin},0,1)"
        x = f"{left}+({right-left})*(0.5-0.5*cos(PI*{fraction}))"
        top = f"{y}+({y2-y})*(0.5-0.5*cos(PI*{fraction}))"
        picture += (f",crop={width}:{width*9//16}:x='{x}':y='{top}':exact=1,"
                    "scale=1920:1080:flags=lanczos")
    if k is not None:
        pulse = f"between(n,{k},{k+8})*(1-(n-{k})/9)"
        picture += (f",crop=1888:1062:x='16+5*{pulse}*cos(2.33*(n-{k}))':"
                    f"y='9+4*{pulse}*cos(1.89*(n-{k}))':exact=1,scale=1920:1080:flags=lanczos")
    picture += ",setsar=1,format=yuv420p"
    if cut["start"] + length == TOTAL:
        # Last fully lit frame immediately precedes the 24 attenuated frames.
        picture += f",fade=t=out:s={length-FADE-1}:n={FADE}"
    name = f"part{index:02d}.mkv"
    subprocess.run(cmd + ["-map", "0:v:0", "-map", "1:a:0", "-sn", "-dn", "-map_metadata", "-1",
                          "-vf", picture, "-af", sound, "-r", str(FPS), "-c:v", "libx264", "-preset", "veryfast",
                          "-crf", "16", "-bf", "0", "-threads", "4", "-c:a", "pcm_s16le", name], cwd=work, check=True)
    return f"file '{name}'\nduration {length/FPS:.9f}\n"


def mux(common, work, bgm, start, restore):
    duck = f"clip((t-{start}+.12)/.12,0,1)*clip(({restore}-t)/.41,0,1)"
    pcm = f"atrim=end_sample={TOTAL*SPF},asetpts=N/SR/TB,asetnsamples=n=240:p=0"
    graph = (f"[0:a]{pcm},volume='pow(10,4*{duck}/20)':eval=frame[game];"
             f"[1:a]{pcm},volume='pow(10,-3.6*{duck}/20)':eval=frame[music];"
             "[game][music]amix=inputs=2:duration=longest:normalize=0:dropout_transition=0,"
             "alimiter=limit=0.79:level=false:latency=true,"
             f"afade=t=out:ss={(TOTAL-FADE)*SPF}:ns={FADE*SPF},"
             f"apad,atrim=end_sample={TOTAL*SPF},asetpts=N/SR/TB[final]")
    subprocess.run(common + ["-f", "concat", "-safe", "1", "-i", "parts.txt", "-i", str(bgm),
                             "-filter_complex", graph, "-map", "0:v:0", "-map", "[final]", "-sn", "-dn",
                             "-map_metadata", "-1", "-map_chapters", "-1", "-c:v", "copy",
                             "-bsf:v", "setts=pts=N*1000:dts=N*1000:duration=1000:time_base=1/30000",
                             "-video_track_timescale", "30000", "-c:a", "aac", "-b:a", "256k",
                             "-movflags", "+faststart", FILM], cwd=work, check=True)


def check_sync(common, bgm, movie, cuts):
    # The native mono track is equal in both channels. Their difference isolates
    # the supplied stereo master, even while the guns are firing.
    def side(path):
        raw = subprocess.check_output(common + ["-i", str(path), "-map", "0:a:0",
                                               "-af", "pan=mono|c0=c0-c1", "-f", "f32le", "pipe:1"])
        return np.frombuffer(raw, "<f4")
    master, output = side(bgm), side(movie)
    require(len(master) == TOTAL*SPF and 0 <= len(output)-len(master) < 1024, "Unexpected AAC duration")
    for cut in cuts[1:]:
        t = cut["sample"]
        a = master[t-9600:t+9600]
        b = output[t-9600:t+9600]
        corr = float((a*b).sum() / math.sqrt((a*a).sum() * (b*b).sum()))
        require(corr > .90, f"Audio drift near {cut['beat']}: {corr:.3f}")
        cut["masterCorrelation"] = round(corr, 5)


def check_cut(cut, decoded):
    # Verify the actual picture at the scheduled IN, independently of mux timestamps.
    i = cut["start"]
    with Image.open(Path(cut["dir"]) / f"{cut['first']:06d}.png") as source:
        if "framing" in cut:
            width, y, x, *_ = cut["framing"]
            source = source.crop((x, y, x+width, y+width*9//16))
        if cut["kickFrame"] is not None:
            x, y = (21, 13) if cut["kickFrame"] == 0 else (16, 9)
            source = source.crop((x, y, x+1888, y+1062))
        reference = np.asarray(source.convert("L").resize((160, 90), Image.Resampling.BOX), float)
    error = float(np.mean(np.abs(decoded[i] - reference)))
    require(error < 4, f"Wrong picture at frame {i} ({cut['camId']}, mean luma error {error:.2f})")
    cut["firstFrameMAE"] = round(error, 3)
    if i:
        cut["previousFrameMAE"] = round(float(np.mean(np.abs(decoded[i-1] - reference))), 3)


def review(common, work, bgm, cuts, stills, duck):
    check_sync(common, bgm, work / FILM, cuts)
    command = common + ["-threads", "2", "-i", FILM, "-map", "0:v:0", "-an", "-fps_mode", "passthrough"]
    raw = subprocess.check_output(command + ["-vf", "scale=160:90:flags=area,format=gray",
                                             "-f", "rawvideo", "pipe:1"], cwd=work)
    size = 160 * 90
    require(len(raw) == size * TOTAL, f"Unexpected output frame count {len(raw) / size}")
    readings = [measure(Image.frombytes("L", (160, 90), raw[i:i+size]).histogram())
                for i in range(0, len(raw), size)]
    black = [i for i, row in enumerate(readings) if row["black"]]
    require(black and black[0] >= TOTAL - FADE and black == list(range(black[0], TOTAL)),
            f"Unexpected black frames {black}")
    decoded = np.frombuffer(raw, np.uint8).reshape(TOTAL, 90, 160)
    for cut in cuts:
        check_cut(cut, decoded)
        a = cut["start"]
        cut["outputLuma"] = [readings[i]["luma"] for i in (a, a + cut["frames"] - 1)]
    folder = work / "stills"
    folder.mkdir()
    select = "+".join(f"eq(n,{n})" for n in stills)
    subprocess.run(command + ["-vf", f"select='{select}'", "-threads", "2", "stills/shot_%04d.png"],
                   check=True, cwd=work)
    for index, n in enumerate(stills, 1):
        (folder / f"shot_{index:04d}.png").rename(folder / f"{EDITION}_{n:04d}.png")
    report = dict(file=FILM, sha256=digest(work / FILM), frames=TOTAL, fps=FPS, seconds=TOTAL/FPS,
                  cuts=cuts, blackFrames=black, fadeFrames=FADE, stills=stills, duckDB=-3.6,
                  duckStart=duck[0], duckRestore=duck[1], bgmPcmSha256=beat_grid.PCM)
    (work / f"review_{EDITION}.json").write_text(json.dumps(report, indent=2, ensure_ascii=False), encoding="utf8")


def main():
    global FILM, EDITION
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("edit", type=Path)
    parser.add_argument("outdir", type=Path)
    parser.add_argument("--check", action="store_true", help="Validate sources and timing without exporting")
    args = parser.parse_args()
    edit = read(args.edit)
    EDITION = edit.get("edition","v4")
    require(EDITION in ("v4","v5"),"Unknown film edition")
    FILM = f"final_cut_38s_{EDITION}.mp4"
    bgm, cuts, stills, accents = preflight(edit)
    duck = (accents["slow_fire"]["seconds"], accents["call_1"]["seconds"])
    for c in cuts:
        print(c["start"], c["beat"], c["camId"], c["frames"], f"{c['speed']:.3f}x",
              "native" if c["sound"] else "BGM only", c["errorMs"], "ms")
    print(f"{len(cuts)} shots, {TOTAL} frames, {sum(c['sound'] for c in cuts)} native tracks", flush=True)
    if args.check:
        return
    out = args.outdir.resolve()
    out.mkdir(parents=True, exist_ok=True)
    outputs = [f"review_{EDITION}.json", "stills", FILM]
    require(not any((out / name).exists() for name in outputs), "Output already exists")
    common = [executable(), "-hide_banner", "-loglevel", "error", "-nostdin", "-xerror", "-n",
              "-filter_threads", "2", "-filter_complex_threads", "2"]
    with tempfile.TemporaryDirectory(prefix=f"edit-{EDITION}-", dir=out) as tmp:
        work = Path(tmp)
        parts = []
        for index, cut in enumerate(cuts):
            print(f"Cut {index+1}/{len(cuts)} {cut['camId']}", flush=True)
            parts.append(encode(common, work, cut, index))
        (work / "parts.txt").write_text("".join(parts), encoding="ascii")
        mux(common, work, bgm, *duck)
        review(common, work, bgm, cuts, stills, duck)
        for name in outputs:
            (work / name).rename(out / name)
    print(out / FILM)


if __name__ == "__main__":
    main()
