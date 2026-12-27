"""Assemble a 37.8 s director cut from several exports and a supplied soundtrack."""
import argparse
import json
import math
import re
import subprocess
import wave
from pathlib import Path

from assemble_cut import executable, render
from validate_director_plan import (PROMO, PROMO_FPS, PROMO_SECONDS, duration, identifier,
                                    number, read_json, require, validate)

FADE = .8
SAMPLES = round(PROMO_SECONDS * 48000)
STEREO = "aresample=48000,aformat=sample_fmts=fltp:channel_layouts=stereo"
MUSIC = f"{STEREO},atrim=end_sample={SAMPLES},asetpts=N/SR/TB"
TARGET = "loudnorm=I=-14:TP=-2:LRA=11"


def merge_manifests(plan, paths):
    """Resolve cameras by ID while preserving paths relative to the take's export folder."""
    require(paths, "未找到 manifest_数字.json，可重复传入 --manifest 指定清单")
    folder = paths[0].resolve().parent
    rows = {}
    combined = dict(schemaVersion=2, takeId=plan["takeId"], fps=PROMO_FPS, complete=True)
    for path in paths:
        require(path.resolve().parent == folder, "所有清单须位于同一个导出目录")
        data = read_json(path)
        require(data.get("complete") is True and data.get("takeId") == plan["takeId"],
                f"{path} 未完成或 takeId 不符")
        number(data.get("schemaVersion"), 1, 2, "schemaVersion", integer=True)
        number(data.get("fps"), PROMO_FPS, PROMO_FPS, "fps", integer=True)
        for key in ("missingModels", "unavailableSounds"):
            combined[key] = combined.get(key, 0) + number(data.get(key, 0), 0, 2**31-1, key, integer=True)
        segments = data.get("segments")
        require(isinstance(segments, list) and segments, f"{path} 没有镜头")
        for row in segments:
            require(isinstance(row, dict), f"{path} 分段格式错误")
            name = identifier(row.get("camId"), "camId")
            require(name not in rows, f"多份清单中 camId 重复 {name}")
            rows[name] = row
    selected = []
    for clip in plan["timeline"]:
        name = clip["camId"]
        require(name in rows, f"清单缺少 {name}")
        selected.append(rows[name])
    combined["segments"] = selected
    return combined, folder


def mix_graph(ffmpeg, bgm, battle=False):
    """Measure exactly the supplied first 37.8 seconds, using only its first audio stream."""
    require(bgm.is_file(), f"找不到音乐来源 {bgm}")
    command = [ffmpeg, "-hide_banner", "-nostdin", "-nostats", "-xerror", "-progress", "pipe:1",
               "-i", str(bgm.resolve()), "-map", "0:a:0", "-vn", "-sn", "-dn",
               "-af", f"{MUSIC},{TARGET}:print_format=json", "-f", "null", "-"]
    result = subprocess.run(command, capture_output=True, encoding="utf-8", errors="replace")
    require(result.returncode == 0, f"无法分析输入音轨 {result.stderr[-500:]}")
    times = re.findall(r"^out_time_us=(\d+)$", result.stdout, re.M)
    require(times and int(times[-1]) >= round(PROMO_SECONDS * 1e6) - 1000, "输入音轨不足 37.8 秒")
    reports = re.findall(r'\{\s*"input_i"\s*:[^{}]+\}', result.stderr)
    require(reports, "未读到 FFmpeg 响度分析")
    report = json.loads(reports[-1])
    measured = {field: float(report[key]) for field, key in (
        ("measured_I", "input_i"), ("measured_TP", "input_tp"), ("measured_LRA", "input_lra"),
        ("measured_thresh", "input_thresh"), ("offset", "target_offset"))}
    require(all(map(math.isfinite, measured.values())), "输入音轨静音或响度无效")
    loudness = TARGET + ":linear=true" + "".join(f":{k}={v}" for k, v in measured.items())
    # Preserve the original start. The last shot fades the game track and picture;
    # apply the same fade only to the music. Compensate limiter look-ahead.
    duck=("volume='1-0.33930655*clip((t-25.50)/0.24,0,1)*clip((30-t)/0.50,0,1)':eval=frame,"
          if battle else "")
    bus="[game][music][2:a:0]amix=inputs=3" if battle else "[game][music]amix=inputs=2"
    trim="volume=-0.90dB," if battle else ""
    return (f"[0:a:0]{STEREO},asetpts=N/SR/TB,volume=-8dB[game];"
            f"[1:a:0]{MUSIC},{loudness},{STEREO},{duck}afade=t=out:st={PROMO_SECONDS-FADE}:d={FADE}[music];"
            f"{bus}:normalize=0:duration=longest:dropout_transition=0,{trim}"
            "alimiter=limit=0.794328:level=false:latency=true,aformat=sample_rates=48000,"
            f"apad,atrim=end_sample={SAMPLES},asetpts=N/SR/TB[mixed]")


def assemble_promo(plan, paths, bgm, out, *, ffmpeg=None, force=False):
    require(plan.get("profile") == PROMO, "宣传片需要顶层 profile=promo38")
    validate(plan)
    require(out.resolve() != bgm.resolve(), "不能覆盖音乐源")
    require(force or not out.exists(), f"{out} 已存在，指定 --force 才会替换")
    combined, folder = merge_manifests(plan, paths)
    last = dict(plan["timeline"][-1], fadeOutSec=FADE)
    require(duration(last) >= FADE, "末镜头不足 0.8 秒，无法同步淡出")
    effective = dict(plan, timeline=[*plan["timeline"][:-1], last])
    ffmpeg = executable(ffmpeg)
    battle=plan.get('treatment')=='frontline_v2'
    stems=[]
    if battle:
        from battle_audio import effects
        effective=dict(effective,timeline=[dict(c,grade='sunset') for c in effective['timeline']])
        stems.append(effects(ffmpeg,plan,folder))
    return render(effective, combined, folder, out, ffmpeg=ffmpeg, force=force,
                  mix=(bgm, mix_graph(ffmpeg, bgm,battle),*stems))


def main():
    parser = argparse.ArgumentParser(description="多清单合成 37.8 秒宣传片，使用本地音视频中的首条音轨")
    parser.add_argument("plan", type=Path)
    parser.add_argument("--bgm", type=Path, required=True, help="用户提供的音视频，至少 37.8 秒")
    parser.add_argument("--manifest", type=Path, action="append", help="可重复，默认读取 manifest_数字.json")
    parser.add_argument("-o", "--output", type=Path)
    parser.add_argument("--ffmpeg")
    parser.add_argument("--force", action="store_true", help="允许替换已有成片")
    args = parser.parse_args()
    try:
        plan = read_json(args.plan)
        folder = args.plan.parent / "exports" / identifier(plan.get("takeId"), "takeId")
        paths = args.manifest or sorted(p for p in folder.glob("manifest_*.json")
                                        if re.fullmatch(r"manifest_[0-9]+\.json", p.name))
        out = args.output or (paths[0].parent if paths else folder) / "promo38.mp4"
        seconds = assemble_promo(plan, paths, args.bgm, out, ffmpeg=args.ffmpeg, force=args.force)
        print(f"{out}  1920x1080  {seconds:.3f} 秒  {len(paths)} 份清单")
    except (OSError, ValueError, TypeError, KeyError, RecursionError, EOFError, wave.Error,
            subprocess.CalledProcessError) as error:
        parser.error(str(error))


if __name__ == "__main__":
    main()
