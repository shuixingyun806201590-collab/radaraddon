"""Read-only audit of the native trench drill, its two platoons and the recorded time window."""
from bisect import bisect_left, bisect_right
from collections import defaultdict
from math import dist, isfinite
from uuid import UUID


def _require(ok, message):
    if not ok:
        raise ValueError(message)


def _identity(value):
    key = UUID(value)
    _require(key.int and str(key) == value, "invalid infantry UUID")
    return value


def _fields(words):
    return dict(w.split("=", 1) for w in words if "=" in w)


def _survey(rows, out):
    # The drill checks a five-block-wide flood with headroom. A centre cell can be
    # obstructed at a bend even though the connected route passes beside it.
    sides, board, roster, surveys = {}, {-1: {}, 1: {}}, {}, []
    for _, _, key, value in rows:
        if key == "LINE_SURVEY":
            surveys.append(_fields(value.split()))
        elif key == "LINE_SIDE":
            side, *params = value.split()
            sides[int(side)] = _fields(params)
        elif key == "LINE_BOARD":
            side, x, _, z, _ = value.split()
            board[int(side)][int(x)] = int(z)
        elif key == "LINE_SQUADS":
            side, base, count = map(int, value.split())
            roster[side] = range(base, base + count)
    _require(len(surveys) == 1, "expected a single native LINE_SURVEY")
    field = surveys[0]
    span = [int(field[k]) for k in ("homeConnected", "enemyConnected")]
    gaps = [int(field[k]) for k in ("gapMin", "gapMax")]
    shared = board[1].keys() & board[-1].keys()
    avg = float(field["gapAvg"])
    _require(isfinite(avg), "invalid gap average")
    out.update(span=span, gaps=gaps, gapAvg=avg, pairedColumns=len(shared))
    if not all(180 <= n <= 220 for n in span):
        out["issues"].append("connected trench spans outside 180..220")
    if not 60 <= gaps[0] <= out["gapAvg"] <= gaps[1] <= 100:
        out["issues"].append("trench separation outside 60..100")
    for side, length in zip((-1, 1), span):
        _require(int(sides[side]["connected"]) == length and
                 int(sides[side]["centers"]) == len(board[side]), "incomplete LINE_SIDE or LINE_BOARD")
        _require(side in roster, "missing LINE_SQUADS")
    _require(shared and all(gaps[0] <= board[1][x] - board[-1][x] <= gaps[1] for x in shared),
             "trench centre samples disagree with survey")
    return roster


def _clock(rows, take, out):
    seen = defaultdict(list)
    frames = set()
    for frame in take["frames"]:
        t = int(frame["t"])
        frames.add(t)
        for actor in frame["actors"]:
            if actor["id"].startswith("living_"):
                seen[actor["id"][7:]].append(t)
    clock = [(a, r, int(v.split()[0])) for a, r, k, v in rows if k == "CLOCK" and r >= 0]
    clock = [stamp for stamp in clock if stamp[2] in frames]
    _require(len(clock) >= 2 and clock[0][1] < clock[-1][1], "no recording interval shared by CLOCK and take")
    _require(all(a <= b and r <= s and t < u for (a, r, t), (b, s, u) in zip(clock, clock[1:])),
             "non-monotonic CLOCK")
    out.update(startRec=clock[0][1], endRec=clock[-1][1], startTick=clock[0][2], endTick=clock[-1][2])
    return clock, seen


def _read(rows, clock, roster):
    members, tracks = {}, defaultdict(lambda: defaultdict(dict))
    fire, damage, muzzle = defaultdict(dict), defaultdict(list), defaultdict(int)
    for age, rec, key, value in rows:
        if key not in ("INF_JOIN", "INF", "INF_FIRE", "INF_HIT", "INF_MUZZLE"):
            continue
        if age > clock[-1][0] or rec > clock[-1][1]:
            continue
        # Pre-roll admissions identify shooters and victims. No pre-roll sample,
        # counter increment or damage event participates in a recording statistic.
        if key != "INF_JOIN" and (age < clock[0][0] or rec < clock[0][1]):
            continue
        f = value.split()
        side, squad = group = int(f[0]), int(f[1])
        _require(squad in roster[side], "foreign infantry squad")
        uid = _identity(f[3] if key == "INF" else f[2])
        if key in ("INF_JOIN", "INF"):
            slot = int(f[2] if key == "INF" else f[3])
            _require(0 <= slot < 5 and members.setdefault(uid, (group, slot)) == (group, slot),
                     "soldier changed slot or side")
            if key == "INF":
                xyz = list(map(float, f[8:11]))
                _require(len(xyz) == 3 and all(map(isfinite, xyz)) and float(f[15]) > 0, "invalid INF sample")
                _require(uid not in tracks[group][rec], "duplicate infantry sample")
                tracks[group][rec][uid] = xyz
        elif key == "INF_FIRE":
            delta = int(f[3])
            _require(0 < delta <= 255 and (uid, rec) not in fire[group], "invalid shot counter delta")
            fire[group][uid, rec] = delta
        elif key == "INF_HIT":
            amount = float(f[4])
            if isfinite(amount) and amount > 0:
                damage[group].append((rec, uid, _identity(f[3]), amount))
        elif key == "INF_MUZZLE":
            muzzle[group] += 1
    return members, tracks, fire, damage, muzzle


def _advance(samples, members, side):
    """Compare the same people in the same time interval, in the direction of the opposing line."""
    runs, best = {}, dict(advance=0., members=0, uuids=[])
    for rec, positions in sorted(samples.items()):
        _require(len({members[u][1] for u in positions}) == len(positions), "duplicate live squad slot")
        for uid, xyz in positions.items():
            start, prev = runs.get(uid, (rec, rec))
            # Allow two missed five-tick observations, never splice a respawn or a teleport.
            if rec - prev > 15 or dist(xyz, samples[prev][uid]) > max(2., (rec - prev) * 1.2):
                start = rec
            runs[uid] = start, rec
        for first in {runs[u][0] for u in positions}:
            if first == rec:
                continue
            ids = sorted(u for u in positions if runs[u][0] <= first and u in samples[first])
            if len(ids) < 3:
                continue
            advance = sum(side * (samples[first][u][2] - positions[u][2]) for u in ids) / len(ids)
            if advance > best["advance"]:
                best = dict(advance=advance, members=len(ids), uuids=ids, startRec=first, endRec=rec)
    return best


def _combat(group, shots, hits, members):
    # SoldierBurst can settle a volley as one LivingDamageEvent. Require the
    # same shooter to have fired in this take, and a known opponent as victim.
    by_source = defaultdict(list)
    for uid, rec in shots:
        _require(members[uid][0] == group, "shot attributed to wrong squad")
        by_source[uid].append(rec)
    valid = []
    for rec, uid, victim, amount in hits:
        if uid not in by_source or victim not in members or members[victim][0][0] != -group[0]:
            continue
        if any(0 <= rec - r <= 100 for r in reversed(by_source[uid])):
            valid.append(dict(rec=rec, shooter=uid, victim=victim, damage=amount))
    times = sorted({r for _, r in shots})
    # A single long machine-gun burst can occupy up to 28 ticks.
    sustained = len(times) >= 3 and times[-1] - times[0] >= 40
    return dict(fire=sum(shots.values()), hit=len(valid), sustained=sustained, shooters=sorted(by_source),
                firstFire=times[0] if times else None, lastFire=times[-1] if times else None,
                firstHit=valid[0] if valid else None, damageEvents=len(hits))


def _rush(track, visible, server, client):
    # Suggest a real six-second push, not a frame at the end of a long stationary tail.
    best, score = None, ()
    times = [p[0] for p in track]
    for a in track:
        b = track[bisect_right(times, a[0] + 120) - 1]
        if b[0] - a[0] < min(60, times[-1] - times[0]) or b[3] <= a[3]:
            continue
        lo, hi = bisect_left(server, a[0]), bisect_right(server, b[0]) - 1
        if hi <= lo:
            continue
        frames = bisect_right(visible, client[hi]) - bisect_left(visible, client[lo])
        rank = (b[3] - a[3], frames)
        if rank > score:
            score = rank
            best = dict(startRec=a[0], endRec=b[0], startTick=client[lo], endTick=client[hi],
                        start=a[1:], end=b[1:], advance=rank[0], clientFrames=frames)
    return best


def _candidates(summary, samples, seen, client, server):
    if summary["side"] != -1 or summary["advance"] < 10:
        return
    first, last = summary["startRec"], summary["endRec"]
    lo, hi = bisect_left(server, first), bisect_right(server, last) - 1
    if hi <= lo:
        return
    for uid in summary["uuids"]:
        track = [[r, *samples[r][uid]] for r in sorted(samples) if first <= r <= last and uid in samples[r]]
        advance = track[-1][3] - track[0][3]
        if advance < 10:
            continue
        visible = sorted(t for t in seen.get(uid, ()) if client[lo] <= t <= client[hi])
        windows = []
        for t in visible:
            if not windows or t - windows[-1][1] > 6:
                windows.append([t, t])
            else:
                windows[-1][1] = t
        rush = _rush(track, visible, server, client)
        if not rush:
            continue
        yield dict(uuid=uid, actor="living_" + uid, squad=summary["squad"], side=-1, rush=rush,
                   startRec=first, endRec=last, startTick=client[lo], endTick=client[hi],
                   start=track[0][1:], end=track[-1][1:], advance=advance, track=track,
                   clientFrames=len(visible), clientWindows=windows, squadPassed=summary["ok"],
                   needsServerTrack=len(visible) < client[hi] - client[lo] + 1)


def _check(rows, take, out):
    roster = _survey(rows, out)
    clock, seen = _clock(rows, take, out)
    members, tracks, fire, damage, muzzle = _read(rows, clock, roster)
    _, server, client = zip(*clock)
    candidates = []
    for group in sorted(set(tracks) | set(fire) | set(damage)):
        side, squad = group
        summary = dict(side=side, squad=squad, muzzle=muzzle[group])
        summary.update(_advance(tracks[group], members, side))
        summary.update(_combat(group, fire[group], damage[group], members))
        summary["ok"] = summary["advance"] >= 10 and summary["sustained"] and summary["hit"] > 0
        out["allSquads"].append(summary)
        if summary["ok"]:
            out["squads"].append(summary)
        candidates.extend(_candidates(summary, tracks[group], seen, client, server))
    for key in ("fire", "hit", "muzzle", "damageEvents"):
        out[key] = sum(s[key] for s in out["allSquads"])
        out[key + "BySide"] = [sum(s[key] for s in out["allSquads"] if s["side"] == side) for side in (-1, 1)]
    # Keep the per-squad proof in the short gate.txt as well as the full audit.
    out["moves"] = {f"{s['side']}/{s['squad']}": round(s["advance"], 3) for s in out["squads"]}
    candidates.sort(key=lambda c: (c["rush"]["clientFrames"] >= 40, c["squadPassed"],
                                   c["rush"]["advance"], c["clientFrames"]), reverse=True)
    out["follow"] = candidates[:10]
    if candidates:
        out["camera"] = candidates[0]
    else:
        out["issues"].append("no advancing friendly squad member for the ground shot")
    if len(out["squads"]) < 2:
        out["issues"].append("need two squads each advancing 10+ on average, sustained fire and confirmed damage")


def audit(rows, take):
    """Return JSON-safe evidence and vetoes. Ticks index the take, rec indexes server observations."""
    out = dict(ok=False, issues=[], span=[], gaps=[], squads=[], allSquads=[], fire=0, hit=0, follow=[], camera=None)
    try:
        _check(rows, take, out)
    except (ValueError, TypeError, IndexError, KeyError, OverflowError) as exc:
        out["issues"].append("bad line evidence: " + str(exc))
    out["ok"] = not out["issues"]
    return out
