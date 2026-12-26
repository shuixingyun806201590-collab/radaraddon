"""Arrange a recorded take into a continuous 20–30 second edit."""
import argparse
import bisect
import json
import math
from pathlib import Path

from validate_director_plan import identifier, number, read_json, require, validate, vector


def shifted(pos, x, y, z):
    return [round(a + b, 4) for a, b in zip(pos, (x, y, z))]


def axis(dx, dz):
    length = math.hypot(dx, dz)
    return (dx / length, dz / length) if length > .001 else (0, 1)


def follow(kind, actor, offset, fallback, fov, roll, tau):
    return dict(archetype=kind, followEntity=actor, lookAtEntity=actor, lookAt=fallback,
                localOffset=offset, fov=fov, rollDeg=roll, smoothTauSec=tau)


def flyby(a, b):
    dx, dz = axis(b[0] - a[0], b[2] - a[2])
    return dict(archetype="lineup_flyby",
                dollyStart=shifted(a, 4 * dz - 4 * dx, 2.35, -4 * dx - 4 * dz),
                dollyEnd=shifted(b, 4 * dz + 4 * dx, 2.9, -4 * dx + 4 * dz),
                lookAt=shifted([(x + y) * .5 for x, y in zip(a, b)], 0, 1.3, 0),
                fov=68, rollDeg=-3.5, smoothTauSec=.14)


def plan_take(take):
    require(take.get("schemaVersion") == 2, "编排需要 v2 take")
    take_id = identifier(take.get("takeId"), "takeId")
    length = number(take.get("durationTicks"), 400, 2_147_483_647,
                    "素材不足或时长无效，请至少录满 20 秒，durationTicks", integer=True)

    # Keep the actual primary actor at each tick, including changes of vehicle.
    times, leads, movement, actors = [], [], [], []
    for frame in take["frames"]:
        t = number(frame["t"], 0, length - 1, "frame.t", integer=True)
        require(not times or times[-1] < t, "帧时间必须递增")
        source = next((a for a in frame["actors"] if a["id"] == frame["sourceId"]), None)
        if source is None:
            continue
        vector(source["pos"], "pos")
        velocity = vector(source["vel"], "vel")
        speed = math.hypot(*velocity)
        change = 0 if not times else (speed - movement[-1][0]) * 20 / (t - times[-1])
        movement.append((speed, speed + max(0, change) * 2))
        times.append(t)
        leads.append(source)
        actors.append(frame["actors"])
    require(times and times[0] <= 20 and length - times[-1] <= 21
            and all(y - x <= 20 for x, y in zip(times, times[1:])),
            "主角轨迹缺失超过 1 秒，请重新录制或检查丢帧")

    def frame_at(t):
        return max(0, bisect.bisect_right(times, t) - 1)

    def lead(t):
        return leads[frame_at(t)]

    def lineup(e):
        cam = flyby(e["axisStart"], e["axisEnd"])
        center = cam["lookAt"]
        # A PCA axis can pass through a gap between two squads. Track a real
        # member near its center, within the row's lateral corridor.
        a, b = e["axisStart"], e["axisEnd"]
        dx, dz = axis(b[0]-a[0], b[2]-a[2])
        # DirectorSenses.fitLine classifies players and living actors as infantry.
        kinds = {"ship_line": ("ship",), "vehicle_line": ("vehicle",),
                 "infantry_line": ("living", "player")}.get(e.get("groupKind"), ())
        members = [m for m in actors[frame_at(e["t"])] if m["kind"] in kinds
                   and abs(m["pos"][1] - a[1]) < 3
                   and abs((m["pos"][0]-a[0])*dz - (m["pos"][2]-a[2])*dx) < 3
                   and math.dist(m["pos"], center) <= math.dist(a, b)/2 + 2]
        if members:
            subject = min(members, key=lambda m: math.dist(m["pos"], center))
            cam.update(lookAtEntity=subject["id"], lookAt=shifted(subject["pos"], 0, 1, 0))
        return cam

    events = {}
    for event in take.get("events", []):
        tag = event["type"]
        if tag in ("TARGET_INTENT", "FORMATION_CLUSTER", "CPA_PASS", "MANUAL_MARK",
                   "PROJECTILE_SPAWN", "PROJECTILE_HIT"):
            number(event["t"], 0, length - 1, "event.t", integer=True)
            events.setdefault(tag, []).append(event)

    shots = []

    def free(start, end):
        return 0 <= start < end <= length and all(end <= a or b <= start for a, b, *_ in shots)

    def add(start, end, camera, tag="quiet_build", speed=1):
        require(free(start, end), "镜头时间冲突")
        shots.append((start, end, camera, tag, speed))

    # Reserve the final reveal first. Prefer the hit paired with a usable launch.
    spawns = events.get("PROJECTILE_SPAWN", [])
    launches = {e["projectileId"]: e["t"] for e in spawns}
    hits = [e for e in events.get("PROJECTILE_HIT", []) if 325 <= e["t"] <= length - 40]
    hit = max(hits, key=lambda e: (launches.get(e["projectileId"], length) <= e["t"] - 26, e["t"]),
              default=None)
    outro = min(hit["t"], length - 75) if hit else length - 75
    intents = sorted(events.get("TARGET_INTENT", []), key=lambda e: -e.get("confidence", 0))
    late = next((e for e in intents if hit and hit["t"] + 80 <= e["t"] <= length - 90), None)
    if late:
        # Keep the impact at source time and reserve a separate reveal after the later lock.
        point = shifted(hit["pos"], 0, .45, 0)
        add(hit["t"], hit["t"] + 50, dict(archetype="aftermath_pullback",
            dollyStart=shifted(point, 5, 3, 7), dollyEnd=shifted(point, 17, 9, 21),
            lookAt=point, fov=63, smoothTauSec=.16), "impact_hold")
        outro = length - 60
        focus = shifted(late["pos"], 0, .45, 0)
        intents = [late]
    else:
        focus = shifted(hit["pos"] if hit else lead(outro)["pos"], 0, .45, 0)
    add(outro, outro + (60 if late else 75), dict(archetype="aftermath_pullback", dollyStart=shifted(focus, 14, 17, 19),
        dollyEnd=shifted(focus, 49, 46, 67), lookAt=focus, fov=58, smoothTauSec=.25), "impact_hold")

    # Scores within a family break ties; a manual landmark is a quiet establishing shot.
    marks = events.get("MANUAL_MARK", [])
    mark = next((e for e in marks if e["t"] < 65), None)
    formations = sorted(events.get("FORMATION_CLUSTER", []), key=lambda e: -e["count"])
    early = next((e for e in formations if e["t"] < 65), None)
    if early:
        opening = lineup(early)
    elif mark:
        p = mark["pos"]
        opening = flyby(shifted(p, -8, 0, 0), shifted(p, 8, 0, 0))
    else:
        actor = lead(32)
        opening = follow("lead_chase_dutch", actor["id"], [18, 8, 26], actor["pos"], 59, 0, .24)
    add(0, 65, opening)

    launch = launches.get(hit["projectileId"]) if hit else None
    for e in intents:
        start = e["t"] - 30
        end = min(start + 60, outro)
        # A lock may be confirmed just after firing. Cut from the target to the
        # matching projectile at launch, retaining at least one second of lead-in.
        if launch is not None and start + 20 <= launch < end and launch + 26 <= hit["t"]:
            end = launch
        if end - start >= 20 and free(start, end):
            add(start, end, follow("intent_closeup", e["targetId"], [6.5, 1.2, 11],
                                   e["pos"], 52, 0, .22))
            break
    # Launches are brief. Choose the matching projectile before a repeatable flyby.
    for e in sorted(spawns, key=lambda e: 0 if hit and e["projectileId"] == hit["projectileId"] else 1):
        start = e["t"]
        if start + 26 <= outro and free(start, start + 26):
            add(start, start + 26, follow("projectile_bridge", e["projectileId"], [1.8, 1.1, -4.5],
                                         e["pos"], 66, 0, .09), "whip_cut", .85)
            break
    for e in formations:
        start = max(65, e["t"] - 30)
        if 65 <= e["t"] and start + 80 <= outro and free(start, start + 80):
            add(start, start + 80, lineup(e))
            break
    for e in sorted(events.get("CPA_PASS", []), key=lambda e: e["minDist"]):
        start = e["t"] - 16
        if start + 40 <= outro and free(start, start + 40):
            vx, _, vz = lead(e["t"])["vel"]
            dx, dz = axis(vx, vz)
            add(start, start + 40, dict(archetype="cpa_whip_pass", anchor=shifted(e["pos"], 8*dz, .65, -8*dx),
                lookAt=e["pos"], lookAtEntity=e["sourceId"], fov=76, smoothTauSec=.08), "whip_cut")
            break
    for e in marks:
        if e["t"] + 30 <= outro and free(e["t"] - 30, e["t"] + 30):
            p = e["pos"]
            add(e["t"] - 30, e["t"] + 30, flyby(shifted(p, 0, 0, -11), shifted(p, 0, 0, 11)))
            break

    # Fill the strongest remaining acceleration windows. Avoid one long, identical
    # chase if the take has no battle events. Tiny gaps are left out of the edit.
    offsets = ([8, 2, 14], [-16, 6, -8], [5, 1, -10], [-8, 3, 17], [20, 9, 4])
    for i, offset in enumerate(offsets):
        used = sum(b-a for a, b, *_ in shots)
        if i and used >= 400:
            break
        best = None
        shots.sort()
        for left, right in zip(shots, shots[1:]):
            a, b = left[1], right[0]
            width = min(b - a, 64 if i == 0 else 76)
            if width < 32:
                continue
            for j in range(bisect.bisect_left(times, a), bisect.bisect_left(times, b)):
                actor = leads[j]
                score = movement[j][1]
                if movement[j][0] < .75:
                    for other in actors[j]:
                        if other["kind"] in ("ship", "vehicle"):
                            speed = math.hypot(*other["vel"])
                            if speed > max(.75, score):
                                actor, score = other, speed
                score *= min(1, width / 50)
                if best is None or score > best[0]:
                    best = (score, max(a, min(b-width, times[j] - width//2)), width, actor)
        if not best:
            break
        _, start, width, actor = best
        add(start, start + width, follow("lead_chase_dutch", actor["id"], offset, actor["pos"],
            63 if i % 2 == 0 else 74, 6 if i % 2 == 0 else -4, .15),
            "whip_cut" if i % 2 == 0 else "quiet_build")

    # Slow a fragmented edit slightly instead of duplicating or overlapping footage.
    scale = min(1, sum((b - a) / speed for a, b, _, _, speed in shots) / 405)
    require(scale >= .75, "事件过密，可用镜头不足，请延长录制")
    cameras, timeline = [], []
    for i, (a, b, cam, tag, speed) in enumerate(sorted(shots), 1):
        name = f"cam_{i:02d}_{cam['archetype']}"
        cameras.append(dict(cam, camId=name, avoidOcclusion=True))
        timeline.append(dict(camId=name, startTick=a, endTick=b, speed=round(speed*scale, 5), pacingTag=tag))
    timeline[0]["fadeInSec"] = .35
    timeline[-1]["fadeOutSec"] = .5
    plan = dict(schemaVersion=2, takeId=take_id,
                output=dict(width=1920, height=1080, fps=30, audio=True, subtitles=False),
                cameras=cameras, timeline=timeline)
    seconds = validate(plan, take)
    require(20 <= seconds <= 30, f"成片时长异常 {seconds:.3f} 秒")
    plan["targetDurationSec"] = round(seconds, 4)
    return plan


def main():
    parser = argparse.ArgumentParser(description="按事件自动编排 20–30 秒无字幕镜头")
    parser.add_argument("take", type=Path)
    parser.add_argument("-o", "--output", type=Path)
    parser.add_argument("--force", action="store_true", help="允许替换已有计划")
    args = parser.parse_args()
    try:
        plan = plan_take(read_json(args.take))
        base = args.take.parent
        out = args.output or (base.parent if base.name == "takes" else base) / "director_plan.json"
        require(out.resolve() != args.take.resolve(), "不能覆盖录制原件")
        with out.open("w" if args.force else "x", encoding="utf-8") as stream:
            json.dump(plan, stream, ensure_ascii=False, indent=2, allow_nan=False)
            stream.write("\n")
        print(f"{out}  {len(plan['timeline'])} 段  {plan['targetDurationSec']} 秒")
    except (ValueError, OSError, KeyError, TypeError, AttributeError, IndexError, RecursionError) as error:
        parser.error(str(error))


if __name__ == "__main__":
    main()
