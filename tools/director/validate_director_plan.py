"""Validate a director plan, optionally against the recorded take. Python 3.10+."""
import argparse
import json
import math
import re
import sys
from pathlib import Path

DOLLY = {"lineup_flyby", "aftermath_pullback"}
FOLLOW = {"lead_chase_dutch", "intent_closeup", "projectile_bridge"}
ARCHETYPES = DOLLY | FOLLOW | {"cpa_whip_pass"}
PACING = {"quiet_build", "whip_cut", "impact_hold"}
PROMO = "promo38"
PROMO_FRAMES = 1134
PROMO_FPS = 30
PROMO_SECONDS = PROMO_FRAMES / PROMO_FPS


def require(condition, message):
    if not condition:
        raise ValueError(message)


def read_json(path):
    with Path(path).open(encoding="utf-8-sig") as stream:
        data = json.load(stream)
    require(isinstance(data, dict), f"{path} 须为 JSON 对象")
    return data


def number(value, low, high, field, *, integer=False):
    valid = type(value) is int or (not integer and type(value) is float and math.isfinite(value))
    require(valid and low <= value <= high, f"{field} 超出 {low}–{high} 或类型不对")
    return value


def identifier(value, field):
    require(isinstance(value, str) and re.fullmatch(r"[\w-]{1,96}", value), f"非法 {field}")
    return value


def vector(value, field):
    require(isinstance(value, list) and len(value) == 3, f"{field} 需要 [x,y,z]")
    bound = 512 if field == "localOffset" else 30_000_000
    return [number(x, -bound, bound, field) for x in value]


def no_titles(value, path=()):
    require(len(path) < 16, "JSON 嵌套超过限制")
    if isinstance(value, dict):
        for key, child in value.items():
            current = path + (key,)
            if current != ("output", "subtitles"):
                flat = re.sub(r"[\W_]", "", key.lower())
                require(not any(s in flat for s in (
                    "subtitle", "caption", "drawtext", "watermark", "字幕", "水印")),
                    f"禁止字幕或水印字段 {'.'.join(current)}")
            no_titles(child, current)
    elif isinstance(value, list):
        for child in value:
            no_titles(child, path + ("[]",))


def check_camera(camera, version):
    name = identifier(camera.get("camId"), "camId")
    kind = camera.get("archetype")
    if version == 2:
        require(isinstance(kind, str) and kind in ARCHETYPES, f"{name} 未知 archetype")
        if kind in DOLLY:
            fields = ("dollyStart", "dollyEnd")
        elif kind in FOLLOW:
            fields = ("followEntity", "localOffset")
        else:
            fields = ("anchor",)
        require(all(k in camera for k in fields), f"{name} 缺少 {fields}")
        require(kind in FOLLOW or "lookAt" in camera or "lookAtEntity" in camera, f"{name} 无焦点")
    for key in ("dollyStart", "dollyEnd", "anchor", "localOffset", "lookAt"):
        if key in camera:
            vector(camera[key], key)
    for key in ("followEntity", "lookAtEntity"):
        if key in camera:
            actor = camera[key]
            require(isinstance(actor, str) and actor.strip() and len(actor) <= 128, f"{name} 非法 {key}")
    number(camera.get("fov", 70), 10, 150, "fov")
    number(camera.get("smoothTauSec", .15), 0, 5, "smoothTauSec")
    number(camera.get("rollDeg", 0), -8, 8, "rollDeg")
    require(type(camera.get("avoidOcclusion", True)) is bool, "avoidOcclusion 必须是布尔值")
    return name


def duration(clip):
    return (clip["endTick"] - clip["startTick"]) / (20 * clip.get("speed", 1))


def validate(plan, take=None):
    version = number(plan.get("schemaVersion"), 1, 2, "schemaVersion", integer=True)
    take_id = identifier(plan.get("takeId"), "takeId")
    no_titles(plan)
    output = plan.get("output")
    require(isinstance(output, dict) and output.get("subtitles") is False, "output.subtitles 必须为 false")
    require(type(output.get("audio", True)) is bool and (version == 1 or "audio" in output),
            "output.audio 必须是布尔值")
    for k, default in (("fps", 30), ("width", 1920), ("height", 1080)):
        number(output.get(k, default if version == 1 else None), 1, 120 if k == "fps" else 8192,
               k, integer=True)
    promo = plan.get("profile") == PROMO
    if promo:
        require(version == 2 and output["audio"] and output["fps"] == PROMO_FPS
                and (output["width"], output["height"]) == (1920, 1080),
                "promo38 要求 v2、1920×1080、30 fps 和音频")
        number(plan.get("targetDurationSec", PROMO_SECONDS), PROMO_SECONDS, PROMO_SECONDS,
               "targetDurationSec")
    elif "targetDurationSec" in plan:
        number(plan["targetDurationSec"], 18, 32, "targetDurationSec")
    limit = 2_147_483_647
    if take is not None:
        require(take.get("takeId") == take_id, "计划和 takeId 不符")
        limit = number(take.get("durationTicks"), 1, limit, "durationTicks", integer=True)
    elif "durationTicks" in plan:
        limit = number(plan["durationTicks"], 1, limit, "durationTicks", integer=True)
    for key in ("cameras", "timeline"):
        rows = plan.get(key)
        require(isinstance(rows, list) and 1 <= len(rows) <= 64 and all(isinstance(r, dict) for r in rows),
                f"{key} 须为包含 1–64 个对象的数组")
    cameras = {}
    for camera in plan["cameras"]:
        name = check_camera(camera, version)
        require(name not in cameras, f"重复 camId {name}")
        cameras[name] = camera
    prev = 0
    for index, clip in enumerate(plan["timeline"], 1):
        name = identifier(clip.get("camId"), "camId")
        require(name in cameras, f"镜头 {index} 引用了不存在的机位 {name}")
        start = number(clip.get("startTick"), 0, limit, "startTick", integer=True)
        end = number(clip.get("endTick"), 1, limit, "endTick", integer=True)
        require(prev <= start < end, f"镜头 {index} 顺序错误、为空或发生重叠")
        prev = end
        number(clip.get("speed", 1), .25, 4, "speed")
        tag = clip.get("pacingTag", "quiet_build")
        require(isinstance(tag, str) and tag in PACING, f"镜头 {index} 未知 pacingTag")
        fades = sum(number(clip.get(k, 0), 0, 32, k) for k in ("fadeInSec", "fadeOutSec"))
        require(fades <= duration(clip) + 1e-8, f"镜头 {index} 淡化时间过长")
        camera = cameras[name]
        if take is not None and "lookAt" not in camera:
            for field in ("followEntity", "lookAtEntity"):
                if field in camera:
                    require(any(start <= f["t"] < end and any(a["id"] == camera[field] for a in f["actors"])
                                for f in take.get("frames", [])), f"{name} 缺少 {field} 对应轨迹且无 lookAt")
    seconds = math.fsum(duration(c) for c in plan["timeline"])
    if promo:
        require(round(seconds * PROMO_FPS) == PROMO_FRAMES,
                f"变速后 {seconds:.4f} 秒，promo38 需要 37.8 秒（1134 帧）")
    else:
        require(18 - 1e-8 <= seconds <= 32 + 1e-8, f"变速后 {seconds:.3f} 秒，不在 18–32 秒内")
    return seconds


def main():
    parser = argparse.ArgumentParser(description="校验导演计划 v1/v2")
    parser.add_argument("plan", type=Path)
    parser.add_argument("--take", type=Path, help="默认查找计划旁的 takes/<takeId>.json")
    args = parser.parse_args()
    try:
        plan = read_json(args.plan)
        name = identifier(plan.get("takeId"), "takeId")
        path = args.take or args.plan.parent / "takes" / f"{name}.json"
        take = read_json(path) if args.take or path.exists() else None
        seconds = validate(plan, take)
        if take is None:
            print("未提供 take，无法核实录制尾界及演员轨迹", file=sys.stderr)
        print(f"OK  {name}  {len(plan['timeline'])} 段  {seconds:.3f} 秒")
    except (ValueError, OSError, TypeError, KeyError, AttributeError, RecursionError) as error:
        parser.error(str(error))


if __name__ == "__main__":
    main()
