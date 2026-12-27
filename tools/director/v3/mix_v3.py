"""Cut approved /director outputs. Usage: python -B mix_v3.py edit.json outdir.

edit.json: {"bgm": "D:/.../bgm.wav", "cuts": [{"dir": "D:/.../shot_001",
"first": 0, "count": 120, "frames": 120}, ...], "screenshots": [780, ...]}.
All frame numbers are zero based. Supply the 37.8 s loudnorm master, never an FX stem.
"""
import argparse
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import wave

from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from assemble_cut import executable

FPS, TOTAL, SPF, FADE = 30, 1134, 1600, 24
BEATS = {255, 450, 615, 765, 900, 960, 1035}
DEFAULT_STILLS = (10, 125, 178, 214, 270, 304, 380, 426, 472, 498, 510, 555, 606,
                  681, 686, 719, 728, 736, 747, 764, 783, 810, 819, 822, 832,
                  849, 878, 902, 967, 1001, 1021, 1040, 1082)
FILM = "final_cut_38s_v3.mp4"
# Source camera tick, no drawing or additional layers. Four original contact / firing instants.
KICKS = {"strike": 642, "break": 1945, "salvo": 2600, "wreck": 2606}


def require(value, msg):
    if not value:
        raise ValueError(msg)


def read(path):
    return json.loads(path.read_text(encoding="utf-8-sig"))


def measure(histogram):
    n = sum(histogram)
    bright = sum(histogram[14:])
    mean = sum(i * size for i, size in enumerate(histogram)) / n
    return {"luma": round(mean, 3), "black": bright * 100 < n and mean < 8}


def endpoint(path):
    with Image.open(path) as img:
        require(img.format == "PNG", f"Expected a director PNG {path}")
        values = measure(img.convert("L").histogram())
    require(not values["black"], f"Black source frame {path}")
    return values["luma"]


def segments(base):
    # Export permission is checked by V3 before frame zero. Keep its decisions attached to the edit.
    gate = (base.parent.parent / "gate.txt").read_text(encoding="utf8").splitlines()
    require(gate and gate[-1] == "PASS", f"No passing native event audit for {base}")
    result = {}
    for path in sorted(base.glob("pass_*.json")):
        data = read(path)
        require(data["complete"] and data["fps"] == FPS and data["takeId"] == base.name,
                f"Incomplete export {path}")
        if data.get("unavailableSounds") or data.get("missingModels"):
            print(f"Review {path.name}: missingModels={data.get('missingModels')} "
                  f"unavailableSounds={data.get('unavailableSounds')}", file=sys.stderr)
        for row in data["segments"]:
            pattern = (base / row["frames"]).resolve()
            require(pattern.is_relative_to(base) and pattern.name == "%06d.png", "Invalid PNG pattern")
            if "audio" in row:
                require((base / row["audio"]).resolve() == pattern.parent / "audio.wav", "Unexpected sound source")
            result[pattern.parent] = row
    return result


def preflight(edit):
    bgm = Path(edit["bgm"]).resolve(strict=True)
    with wave.open(str(bgm), "rb") as wav:
        require(wav.getframerate() == 48000 and wav.getnchannels() == 2 and wav.getnframes() >= SPF * TOTAL,
                "Expected the normalized stereo 48 kHz BGM master")
    pos, starts, cuts, sources = 0, set(), [], {}
    for row in edit["cuts"]:
        folder = Path(row["dir"]).resolve(strict=True)
        base = folder.parents[1]
        if base not in sources:
            sources[base] = segments(base)
        require(folder in sources[base], f"Shot not listed in completed export passes {folder}")
        src = sources[base][folder]
        first, count, frames = row.get("first", 0), row["count"], row["frames"]
        require(all(type(n) is int for n in (first, count, frames)) and first >= 0 and frames > 0 and
                0 < count <= src["frameCount"] - first and .5 <= count / frames <= 2,
                f"Invalid cut bounds {row}")
        last = first + count - 1
        for frame in range(first, last + 1):
            require((folder / f"{frame:06d}.png").is_file(), f"Missing frame {frame} in {folder}")
        check = {str(f): endpoint(folder / f"{f:06d}.png") for f in sorted({0, first, last, src["frameCount"] - 1})}
        sound = "audio" in src
        if sound:
            with wave.open(str(folder / "audio.wav"), "rb") as wav:
                require(wav.getframerate() == 48000 and wav.getnchannels() == 1 and wav.getsampwidth() == 2
                        and wav.getnframes() == (src["endTick"] - src["startTick"]) * 2400,
                        f"Invalid director audio in {folder}")
        if pos == 765:
            require(.8 <= count / frames <= .85 and sound, "Need a 0.80–0.85x cannon cut with native game audio")
        starts.add(pos)
        kick=KICKS.get(src["camId"])
        pulse=None if kick is None else round(((kick-src["startTick"])*FPS/20-first)*frames/count)
        cuts.append(dict(dir=str(folder), camId=src["camId"], first=first, count=count, frames=frames,
                         start=pos, sound=sound, sourceLuma=check, kickFrame=pulse))
        pos += frames
    require(pos == TOTAL and starts >= BEATS and cuts[-1]["frames"] > FADE, "Wrong cut points or duration")
    stills = sorted(set(DEFAULT_STILLS).union(edit.get("screenshots", [])))
    require(len(stills) <= 64 and all(type(n) is int and 0 <= n < TOTAL for n in stills), "Invalid screenshots")
    return bgm, cuts, stills


def encode(common, work, cut, index):
    directory = Path(cut["dir"])
    pos, first, n, length = (cut[key] for key in ("start", "first", "count", "frames"))
    cmd = common + ["-threads", "2", "-f", "image2", "-framerate", str(FPS), "-start_number", str(first),
                    "-start_number_range", "1", "-c:v", "png", "-i", str(directory / "%06d.png")]
    # Non-integral tick to frame conversion can leave at most half a frame of missing PCM.
    if cut["sound"]:
        cmd += ["-f", "wav", "-i", str(directory / "audio.wav")]
        sound = f"atrim=start_sample={first*SPF}:end_sample={(first+n)*SPF},asetpts=N/SR/TB"
        if n != length:
            sound += f",atempo={n/length:.12f}"
        sound += ",pan=stereo|c0=c0|c1=c0"
    else:
        # No game sound was emitted. Keep the BGM clock continuous without adding effects.
        cmd += ["-f", "lavfi", "-i", "anullsrc=r=48000:cl=stereo"]
        sound = "anull"
    edge = min(240, length * SPF // 4)
    sound += (f",apad,atrim=end_sample={length*SPF},asetpts=N/SR/TB,afade=t=in:ns={edge},"
              f"afade=t=out:ss={length*SPF-edge}:ns={edge}")
    # Retiming only selects or repeats original frames. No optical flow or blended intermediates.
    # Give fps two source frames of look-ahead at EOF. Do not reset timestamps
    # after fps: FFmpeg 7 otherwise discards the frame rate and may assume 25 Hz.
    camera=""
    if cut["kickFrame"] is not None:
        k=cut["kickFrame"]
        # A 0.3s decaying translation within the actual source frame, using a 1.7% overscan.
        elapsed=f"(n-{k})"
        weight=f"between(n,{k},{k+8})*(1-{elapsed}/9)"
        camera=(f"crop=1888:1062:x='16+5*{weight}*cos(2.33*{elapsed})':"
                f"y='9+4*{weight}*cos(1.89*{elapsed})':exact=1,")
    picture = (f"trim=end_frame={n},tpad=stop_mode=clone:stop=2,settb=1/90000,"
               f"setpts=round(N*3000*{length}/{n}),fps={FPS}:round=near,trim=end_frame={length},"
               f"{camera}"
               "scale=1920:1080:force_original_aspect_ratio=decrease:force_divisible_by=2:flags=lanczos,"
               "pad=1920:1080:(ow-iw)/2:(oh-ih)/2,setsar=1,format=yuv420p")
    if pos + length == TOTAL:
        picture += f",fade=t=out:s={length-FADE-1}:n={FADE}"
    name = f"part{index:02d}.mkv"
    subprocess.run(cmd + ["-map", "0:v:0", "-map", "1:a:0", "-sn", "-dn", "-map_metadata", "-1",
                          "-vf", picture, "-af", sound, "-r", str(FPS), "-c:v", "libx264", "-preset", "veryfast", "-crf", "16",
                          "-bf", "0", "-threads", "4", "-c:a", "pcm_s16le", name], cwd=work, check=True)
    return f"file '{name}'\nduration {length/FPS:.9f}\n"


def mux(common, work, bgm):
    # Refresh gain every 5 ms. Duck by 3.6 dB, restore it on the 30.0 s downbeat.
    duck = "clip((t-25.38)/0.12,0,1)*clip((30-t)/0.5,0,1)"
    pcm = f"atrim=end_sample={TOTAL*SPF},asetpts=N/SR/TB,asetnsamples=n=240:p=0"
    graph = (f"[0:a]{pcm},volume='pow(10,(-10+4*{duck})/20)':eval=frame[game];"
             f"[1:a]{pcm},volume='pow(10,-3.6*{duck}/20)':eval=frame[music];"
             "[game][music]amix=inputs=2:duration=longest:normalize=0:dropout_transition=0,"
             "alimiter=limit=0.79:level=false:latency=true,afade=t=out:st=37:d=0.8,"
             f"apad,atrim=end_sample={TOTAL*SPF},asetpts=N/SR/TB[final]")
    subprocess.run(common + ["-f", "concat", "-safe", "1", "-i", "parts.txt", "-i", str(bgm),
                             "-filter_complex", graph, "-map", "0:v:0", "-map", "[final]", "-sn", "-dn",
                             "-map_metadata", "-1", "-map_chapters", "-1", "-c:v", "copy",
                             "-bsf:v", "setts=pts=N*1000:dts=N*1000:duration=1000:time_base=1/30000",
                             "-video_track_timescale", "30000", "-c:a", "aac", "-b:a", "256k",
                             "-movflags", "+faststart", FILM], cwd=work, check=True)


def review(common, work, cuts, stills):
    frame = 160 * 90
    command = common + ["-threads", "2", "-i", FILM, "-map", "0:v:0", "-an", "-fps_mode", "passthrough"]
    raw = subprocess.check_output(command + ["-vf", "scale=160:90:flags=area,format=gray",
                                            "-f", "rawvideo", "pipe:1"], cwd=work)
    require(len(raw) == frame * TOTAL, f"Unexpected output frame count {len(raw) / frame}")
    readings = [measure(Image.frombytes("L", (160, 90), raw[i:i+frame]).histogram())
                for i in range(0, len(raw), frame)]
    black = [i for i, row in enumerate(readings) if row["black"]]
    require(black and min(black) >= TOTAL - FADE and black[-1] == TOTAL - 1, f"Unexpected black frames {black}")
    for cut in cuts:
        a = cut["start"]
        cut["outputLuma"] = [readings[i]["luma"] for i in (a, a + cut["frames"] - 1)]
    folder = work / "stills"
    folder.mkdir()
    select = "+".join(f"eq(n,{n})" for n in stills)
    subprocess.run(command + ["-vf", f"select='{select}'", "-threads", "2", "stills/shot_%04d.png"],
                   check=True, cwd=work)
    for index, n in enumerate(stills, 1):
        (folder / f"shot_{index:04d}.png").rename(folder / f"v3_{n:04d}.png")
    report = dict(file=FILM, frames=TOTAL, fps=FPS, seconds=TOTAL/FPS, cuts=cuts,
                  blackFrames=black, fadeFrames=FADE, stills=stills, duckDB=-3.6)
    (work / "review_v3.json").write_text(json.dumps(report, indent=2, ensure_ascii=False), encoding="utf8")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("edit", type=Path)
    parser.add_argument("outdir", type=Path)
    parser.add_argument("--check", action="store_true", help="Check manifests, source endpoints and timing only")
    args = parser.parse_args()
    bgm, cuts, stills = preflight(read(args.edit))
    print(f"{len(cuts)} cuts, {TOTAL} frames, {sum(c['sound'] for c in cuts)} game audio tracks", flush=True)
    if args.check:
        return
    out = args.outdir.resolve()
    out.mkdir(parents=True, exist_ok=True)
    outputs = ["review_v3.json", "stills", FILM]
    require(not any((out / name).exists() for name in outputs), "Output already exists")
    common = [executable(), "-hide_banner", "-loglevel", "error", "-nostdin", "-xerror", "-n",
              "-filter_threads", "2", "-filter_complex_threads", "2"]
    with tempfile.TemporaryDirectory(prefix="edit-v3-", dir=out) as tmp:
        work = Path(tmp)
        parts = []
        for index, cut in enumerate(cuts):
            print(f"Cut {index+1}/{len(cuts)} {cut['camId']}", flush=True)
            parts.append(encode(common, work, cut, index))
        (work / "parts.txt").write_text("".join(parts), encoding="ascii")
        mux(common, work, bgm)
        review(common, work, cuts, stills)
        for name in outputs:
            (work / name).rename(out / name)
    print(out / FILM)


if __name__ == "__main__":
    main()
