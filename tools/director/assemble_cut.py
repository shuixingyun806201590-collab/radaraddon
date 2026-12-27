"""Assemble sequential frame exports with native sound using Python + FFmpeg."""
import argparse
import os
import shutil
import subprocess
import sys
import tempfile
import wave
from pathlib import Path

from validate_director_plan import duration, number, read_json, require, validate


def executable(explicit=None):
    selected = explicit or os.environ.get("FFMPEG") or "ffmpeg"
    found = shutil.which(selected)
    if found:
        return str(Path(found).resolve())
    if os.name == "nt" and selected == "ffmpeg":
        # A local Python installation may already include a portable binary.
        binaries = Path(sys.executable).parent / "Lib/site-packages/imageio_ffmpeg/binaries"
        for binary in sorted(binaries.glob("ffmpeg-win-*.exe")):
            return str(binary.resolve())
    raise ValueError("未找到 ffmpeg，请用 --ffmpeg 指定可执行文件")


def local_file(folder, relative, suffix):
    require(isinstance(relative, str) and relative and ":" not in relative and
            not Path(relative).is_absolute() and ".." not in Path(relative).parts,
            "清单路径应为导出目录内的相对路径")
    path = (folder / relative).resolve()
    require(path.is_relative_to(folder) and path.name.endswith(suffix), f"非法素材路径 {relative}")
    return path


def sources(plan, manifest, folder, original=None):
    require(manifest.get("takeId") == plan["takeId"] and manifest.get("complete") is True,
            "清单未完成或 takeId 不符")
    number(manifest.get("schemaVersion"), 1, 2, "manifest.schemaVersion", integer=True)
    fps = plan["output"].get("fps", 30)
    require(number(manifest.get("fps"), 1, 120, "manifest.fps", integer=True) == fps, "清单 fps 不符")
    rows = manifest.get("segments")
    require(isinstance(rows, list) and len(rows) == len(plan["timeline"]), "清单段数与时间轴不符")
    audio = plan["output"].get("audio", True)
    for attr, label in (("missingModels", "模型缺失或不完整"), ("unavailableSounds", "音效缺失")):
        if manifest.get(attr):
            print(f"警告：导出清单报告{label}，请检查原始素材。", file=sys.stderr)
    if original:
        require(audio and original.is_file() and original.suffix.lower() == ".wav",
                "--original 需要开启 audio 并指定从录制起点开始的 WAV 原声")
        with wave.open(str(original), "rb") as src:
            require(src.getnframes() * 20 >= plan["timeline"][-1]["endTick"] * src.getframerate(),
                    "整段 WAV 原声未覆盖最后的结束时间")
    checked = []
    for i, (clip, row) in enumerate(zip(plan["timeline"], rows), 1):
        require(isinstance(row, dict) and all(row.get(k) == clip[k] for k in
                ("camId", "startTick", "endTick")), f"第 {i} 段机位或时间与清单不符")
        expected = ((clip["endTick"] - clip["startTick"]) * fps + 19) // 20
        number(row.get("frameCount"), expected, expected, f"第 {i} 段 frameCount", integer=True)
        pattern = local_file(folder, row.get("frames"), "%06d.png")
        require(pattern.name == "%06d.png" and "%" not in str(pattern.parent), f"第 {i} 段帧名应为 %06d.png")
        for j in range(expected):
            image = pattern.with_name(f"{j:06d}.png")
            require(image.is_file() and not image.is_symlink(), f"第 {i} 段缺帧或非法链接 {image}")
        require(not pattern.with_name(f"{expected:06d}.png").exists(), f"第 {i} 段有多余连续帧")
        wav = original
        if audio and not original:
            if row.get("audio"):
                wav = local_file(folder, row["audio"], ".wav")
                require(wav.is_file(), f"第 {i} 段缺少已声明的音频 {wav}")
            else:
                print(f"警告：第 {i} 段无游戏原声，以等长静音补齐。可用 --original 指定原声 WAV。",
                      file=sys.stderr)
        checked.append((pattern, wav))
    return checked


def tempo(speed):
    chain = []
    while speed > 2:
        chain.append("atempo=2")
        speed /= 2
    while speed < .5:
        chain.append("atempo=0.5")
        speed *= 2
    chain.append(f"atempo={speed:.12f}")
    return chain


def filters(clip, fps, count, audio, *, first=True, last=True, end_black=False):
    speed = clip.get("speed", 1)
    seconds = count / fps
    video = ["settb=AVTB", f"setpts=(PTS-STARTPTS)/{speed:.12f}",
             "tpad=stop_mode=clone:stop_duration=4", f"fps={fps}:round=near", f"trim=end_frame={count}",
             f"setpts=N/({fps}*TB)", "scale=1920:1080:force_original_aspect_ratio=decrease:force_divisible_by=2",
             "pad=1920:1080:(ow-iw)/2:(oh-ih)/2", "setsar=1", "format=yuv420p"]
    sound = ["aresample=48000", "aformat=sample_fmts=fltp:channel_layouts=stereo",
             f"atrim=duration={duration(clip) * speed:.9f}", "asetpts=PTS-STARTPTS",
             *tempo(speed), "apad", f"atrim=end_sample={round(seconds*48000)}"]
    tag = clip.get("pacingTag", "quiet_build")
    if clip.get("grade")=="sunset":
        # Preserve armour detail in the shadows. Warm the naturally lit western sky.
        video.extend(["curves=r='0/.015 .08/.088 .17/.226 .32/.425 .50/.598 .7/.829 .85/.972 1/1'"
                      ":g='0/.026 .08/.094 .17/.20 .32/.35 .50/.49 .7/.685 .85/.834 1/.965'"
                      ":b='0/.043 .08/.117 .17/.21 .32/.314 .50/.432 .7/.566 .85/.639 1/.842'",
                      "vignette=PI/6.7","format=yuv420p"])
    if clip.get("shockSec"):
        times=clip["shockSec"]
        require(isinstance(times,list) and len(times)<=16, "震屏事件过多")
        def pulse(rate, amplitude, base):
            terms=[]
            for value in times:
                t=number(value,0,duration(clip),"shockSec")
                dt=f"(t-{t:.8f})"
                terms.append(f"between({dt},0,0.32)*exp(-11*{dt})*sin({rate}*{dt})")
            return f"{base}+{amplitude}*("+"+".join(terms)+")"
        video+=["crop=1896:1066:x='"+pulse(97,10,12)+"':y='"+pulse(72,6,7)+"':exact=1","scale=1920:1080","setsar=1"]
    quiet = min(.10, seconds / 3) if tag == "quiet_build" else 0
    enter = min(clip.get("fadeInSec", quiet), seconds)
    leave = min(clip.get("fadeOutSec", .5 if tag == "impact_hold" else quiet), seconds - enter)
    # Each segment starts at PTS zero. Applying a default video fade to
    # internal cuts inserts a black frame, even for a very short fade.
    for mode, start, length, picture in (
            ("in", 0, enter, first or "fadeInSec" in clip),
            ("out", seconds - leave, leave, last or "fadeOutSec" in clip)):
        if length > 0:
            settings = f"t={mode}:st={start:.9f}:d={length:.9f}"
            if picture and (mode == "in" or (last and end_black)):
                # Sample the fade at the end of each frame interval, then
                # restore its timestamp. Promo cuts finish on true black.
                video.extend(["setpts=PTS+1", "fade=" + settings, "setpts=PTS-1"])
            elif picture:
                video.append("fade=" + settings)
            sound.append("afade=" + settings)
    return ["-vf", ",".join(video)] + (["-af", ",".join(sound)] if audio else [])


def assemble(plan, manifest_path, out, *, ffmpeg=None, original=None, force=False):
    return render(plan, read_json(manifest_path), manifest_path.resolve().parent, out,
                  ffmpeg=ffmpeg, original=original, force=force)


def render(plan, manifest, folder, out, *, ffmpeg=None, original=None, force=False, mix=None):
    """Render a checked shot list. Optional (audio source, graph) mixes PCM before AAC encoding."""
    validate(plan)
    require(out.suffix.lower() == ".mp4", "输出文件应为 .mp4")
    require(force or not out.exists(), f"{out} 已存在，指定 --force 才会替换")
    inputs = sources(plan, manifest, folder, original)
    fps = plan["output"].get("fps", 30)
    audio = plan["output"].get("audio", True)
    common = [executable(ffmpeg), "-hide_banner", "-loglevel", "error", "-nostdin", "-xerror", "-n"]
    out.parent.mkdir(parents=True, exist_ok=True)

    # Only one source is decoded at a time. The intermediates carry H.264 and
    # uncompressed PCM, so the final mux copies the video and encodes AAC once.
    with tempfile.TemporaryDirectory(prefix="director-", dir=out.parent) as directory:
        work = Path(directory)
        playlist = []
        elapsed, written = 0., 0
        for i, (clip, (pattern, wav)) in enumerate(zip(plan["timeline"], inputs), 1):
            elapsed += duration(clip)
            count = round(elapsed * fps) - written
            require(count >= 1, f"第 {i} 段比一帧还短，请提高 fps 或延长镜头")
            written += count
            args = ["-f", "image2", "-framerate", str(fps), "-start_number", "0",
                    "-start_number_range", "1", "-c:v", "png", "-i", str(pattern)]
            if audio:
                if wav:
                    if original:
                        args += ["-ss", f"{clip['startTick'] / 20:.6f}"]
                    args += ["-f", "wav", "-i", str(wav.resolve())]
                else:
                    args += ["-f", "lavfi", "-i", "anullsrc=r=48000:cl=stereo"]
            args += ["-map", "0:v:0", "-sn", "-dn", "-map_metadata", "-1"]
            if audio:
                args += ["-map", "1:a:0", "-c:a", "pcm_s16le"]
            args += filters(clip, fps, count, audio, first=i == 1, last=i == len(inputs),
                            end_black=mix is not None)
            name = f"part{i:02d}.mkv"
            subprocess.run(common + args + ["-c:v", "libx264", "-crf", "17", "-preset", "veryfast",
                           "-bf", "0", "-threads", "4", name], cwd=work, check=True)
            playlist.append(f"file '{name}'\nduration {count / fps:.9f}\n")
        (work / "parts.txt").write_text("".join(playlist), encoding="ascii")
        args = ["-f", "concat", "-safe", "1", "-i", "parts.txt"]
        if mix is not None:
            path, graph, *stems = mix
            for source in (path,*stems):
                args += ["-i", str(source.resolve())]
            args += ["-filter_complex", graph]
        args += ["-map", "0:v:0", "-c:v", "copy", "-map_metadata", "-1", "-map_chapters", "-1", "-sn", "-dn"]
        if mix is not None:
            # The MKVs have millisecond timestamps. With no B-frames, restore
            # the exact constant-rate grid at the muxer, without re-encoding.
            clock = fps * 1000
            args += ["-bsf:v", f"setts=pts=N*1000:dts=N*1000:duration=1000:time_base=1/{clock}",
                     "-video_track_timescale", str(clock)]
        if audio:
            args += ["-map", "[mixed]" if mix is not None else "0:a:0", "-c:a", "aac", "-b:a", "192k"]
        subprocess.run(common + args + ["-movflags", "+faststart", "cut.mp4"], cwd=work, check=True)
        require(force or not out.exists(), f"{out} 已存在")
        (work / "cut.mp4").replace(out)
    return written / fps


def main():
    parser = argparse.ArgumentParser(description="按导演计划合成 1080p 无字幕 MP4")
    parser.add_argument("plan", type=Path)
    parser.add_argument("manifest", nargs="?", type=Path)
    parser.add_argument("-o", "--output", type=Path)
    parser.add_argument("--original", type=Path, help="可选，从 take 第 0 tick 开始的整段游戏原声 WAV")
    parser.add_argument("--ffmpeg", help="FFmpeg 路径，默认查找 FFMPEG 或 PATH")
    parser.add_argument("--force", action="store_true", help="允许替换已有成片")
    args = parser.parse_args()
    try:
        plan = read_json(args.plan)
        validate(plan)
        manifest = args.manifest or args.plan.parent / "exports" / plan["takeId"] / "manifest.json"
        out = args.output or manifest.parent / "final_cut.mp4"
        seconds = assemble(plan, manifest, out, ffmpeg=args.ffmpeg, original=args.original, force=args.force)
        print(f"{out}  1920x1080  {seconds:.3f} 秒")
    except (OSError, ValueError, TypeError, KeyError, RecursionError, EOFError, wave.Error,
            subprocess.CalledProcessError) as error:
        parser.error(str(error))


if __name__ == "__main__":
    main()
