"""Cross-check the server's mixed strike against its sampled actors and the director clock."""
from collections import Counter, defaultdict
import json
import math
import re
import uuid


def _point(values, size=3):
    if len(values) != size or not all(math.isfinite(v) for v in values):
        raise ValueError("invalid flight vector")
    return values


def _uuid(value):
    key = uuid.UUID(value)
    if not key.int or str(key) != value:
        raise ValueError("invalid UUID " + value)
    return value


def _require(condition, message):
    if not condition:
        raise ValueError(message)


def _read(rows):
    events = defaultdict(list)
    poses = defaultdict(dict)
    ammo = defaultdict(dict)
    joins = defaultdict(list)
    keys = set()
    clock = []
    for age, rec, kind, rest in rows:
        if kind == "CLOCK":
            clock.append((rec, int(rest.split()[0])))
        if not kind.startswith("WING_"):
            continue
        if kind in ("WING_POSE", "WING_AMMO"):
            if rec < 0:
                continue
            actor = json.loads(rest)
            _point(actor["pos"])
            _point(actor["vel"])
            _point([actor[k] for k in ("yaw", "pitch", "roll")])
            if kind == "WING_POSE":
                _require(actor["kind"] == "ship" and actor["type"] == "valkyrienskies:ship"
                         and re.fullmatch(r"ship_[1-9]\d*", actor["id"]), "invalid VS actor")
                _point(actor["pivot"])
                _require(min(_point(actor["scale"])) > 0, "invalid hull scale")
                q = _point(actor["quat"], 4)
                _require(abs(sum(c*c for c in q) - 1) < .01, "invalid VS rotation")
                track = poses[int(actor["id"][5:])]
            else:
                _require(actor["kind"] == "projectile" and actor["id"].startswith("proj_"),
                         "invalid aircraft munition")
                track = ammo[_uuid(actor["id"][5:])]
            _require(rec not in track, "duplicate observation at rec=" + str(rec))
            track[rec] = actor
            continue
        fields = dict(re.findall(r"(\w+)=([^\s]+)", rest))
        _require(int(fields.get("rec", rec)) == rec, "inconsistent recorder time")
        if kind == "WING_JOIN":
            key = _uuid(fields["uuid"])
            _require(key not in keys, "duplicate projectile " + key)
            keys.add(key)
            joins[age, int(fields["ship"])].append(fields)
        events[kind].append((age, rec, fields))
    return events, poses, ammo, joins, clock


def _check(rows, take, out):
    events, poses, ammo, joins, clock = _read(rows)

    def only(kind):
        _require(len(events[kind]) == 1, f"expected one {kind}, found {len(events[kind])}")
        return events[kind][0]

    team = only("WING_START")[2]["team"]
    _require(team == "gv_ground", "unexpected aircraft team")
    hulls = {f["blueprint"]: int(f["ship"]) for _, _, f in events["WING_HULL"]}
    _require(len(events["WING_HULL"]) == len(hulls) == 2, "expected two VS blueprints")
    lead, wing = hulls["default:jh17-bomb"], hulls["default:jh17"]
    _require(lead > 0 and wing > 0 and lead != wing, "invalid aircraft IDs")
    out.update(team=team, leader=lead, wing=wing, blueprints=hulls)
    # Preserve diagnostics for a rejected run without crediting unpaired admissions.
    observed = Counter(f.get("weapon") for _, rec, f in events["WING_JOIN"] if rec >= 0)
    out["observed"] = dict(gun=observed["GUN"], bomb=observed["BOMB"], receipts=[
        dict(rec=rec, ship=f.get("ship"), leader=f.get("leader"), weapon=f.get("weapon"),
             count=f.get("count"), joined=f.get("joined"), target=f.get("target"),
             eligible=f.get("eligible"), sortie=f.get("pass"))
        for _, rec, f in events["WING_FIRE"] if rec >= 0])
    launch_age, out["launchRec"], launch = only("WING_LAUNCH")
    end_age, end, result = only("WING_PASS")
    sortie, target = int(result["pass"]), result["target"]
    out.update({"pass": sortie, "target": target, "egressRec": end})
    _require(sortie >= 0 and end >= 0 and result["egress"] == "2", "both pilots must exit the attack")
    if target.startswith("player_"):
        _uuid(target[7:])
    else:
        _require(re.fullmatch(r"ship_[1-9]\d*", target) and int(target[5:]) not in (lead, wing),
                 "invalid ground target " + target)
    formed = None
    for age, rec, f in events["WING_FORM"]:
        if age > end_age:
            continue
        _require(launch_age < age and int(f["leader"]) == lead and int(f["wing"]) == wing,
                 "incorrect mixed formation")
        formed = rec if f["paired"] == "true" else None
    _require(formed is not None, "mixed flight absent at egress")
    out["formedRec"] = formed
    for f in (launch, result):
        _require(int(f["leader"]) == lead and int(f["wing"]) == wing, "flight identity changed")
    common = sorted(t for t in poses[lead].keys() & poses[wing].keys() if formed <= t <= end)
    _require(common and common[-1] == end, "missing paired VS tracks through egress")
    out["startRec"] = common[0]
    client_ids = {f"ship_{lead}", f"ship_{wing}"}
    seen = Counter(a["id"] for f in take["frames"] for a in f["actors"] if a["id"] in client_ids)
    out["clientFrames"] = {i: seen[i] for i in sorted(client_ids)}
    records = out["fire"]
    flight_agl = []
    for age, rec, f in events["WING_TRACK"] + events["WING_FIRE"]:
        if common[0] <= rec <= end and int(f["ship"]) in (lead, wing) and f["agl"] != "-":
            flight_agl.append(float(f["agl"]))
    if flight_agl:
        _require(all(math.isfinite(h) for h in flight_agl), "invalid measured altitude")
        out["peakAgl"] = max(flight_agl)
    spent = set()
    for age, rec, f in events["WING_FIRE"]:
        if rec < 0 or age > end_age or int(f["pass"]) != sortie or f["eligible"] != "true":
            continue
        kind, ship, n = f["weapon"], int(f["ship"]), int(f["count"])
        _require(kind in ("BOMB", "GUN") and ship == (lead if kind == "BOMB" else wing),
                 "wrong weapon or aircraft")
        _require(rec in common and int(f["leader"]) == lead and f["target"] == target
                 and f["steering"] == f["paired"] == "true", f"unpaired or unrelated fire at {rec}")
        born = joins[age, ship]
        _require(n > 0 and len(born) == n == int(f["joined"]), f"spawn count mismatch at {rec}")
        pos = _point(json.loads(f["pos"]))
        aim = _point(json.loads(f["aim"]))
        _require(math.dist(pos, poses[ship][rec]["pos"]) < .01, f"wrong hull pose at {rec}")
        entry = dict(rec=rec, ship=ship, weapon=kind, count=n, pos=pos, aim=aim,
                     agl=float(f["agl"]), range=round(math.dist(pos, aim), 2), uuids=[])
        _require(math.isfinite(entry["agl"]) and entry["agl"] > 0, "weapon fired below ground")
        for j in born:
            key = j["uuid"]
            _require(key not in spent, "reused projectile " + key)
            spent.add(key)
            if kind == "GUN":
                valid = (j["stamp"] == "radaraddon_host_ship" and j["tracer"] == "true"
                         and j["type"] in ("createbigcannons:ap_autocannon", "createbigcannons:flak_autocannon"))
            else:
                valid = j["stamp"] == "launch_ship" and j["type"] == "radaraddon:highresistancebombtanshe"
            _require(valid and j["weapon"] == kind, "wrong native launcher/type " + key)
            path = ammo[key]
            muzzle = _point(json.loads(j["pos"]))
            _require(path and min(path) == rec and path[rec]["type"] == j["type"]
                     and math.dist(path[rec]["pos"], muzzle) < .01, "missing launch sample " + key)
            _require(math.dist(muzzle, pos) < 64, "munition spawned away from its aircraft " + key)
            entry["uuids"].append(key)
            out["rounds"][key] = dict(type=j["type"], ship=ship, stamp=j["stamp"], muzzle=muzzle,
                                      tracer=j.get("tracer") == "true", samples=len(path), lastRec=max(path))
        records.append(entry)
        name = kind.lower()
        out[name] += n
        if out[name + "Rec"] is None:
            out[name + "Rec"] = rec
    for label, count in (("gun", "gunRounds"), ("bomb", "bombShots")):
        _require(out[label] > 0 and out[label] == int(result[count]), "unconfirmed " + label + " count")
        paths = [ammo[key] for f in records if f["weapon"].lower() == label for key in f["uuids"]]
        _require(any(any(math.dist(path[min(path)]["pos"], a["pos"]) > .5 for a in path.values())
                     for path in paths), "no moving " + label + " projectile")
    first = min(out["gunRec"], out["bombRec"])
    _require(all(t in poses[lead] and t in poses[wing] for t in range(first, end + 1)),
             "gap in paired aircraft poses during strike")
    distance = {str(i): round(math.dist(poses[i][common[0]]["pos"], poses[i][end]["pos"]), 2)
                for i in (lead, wing)}
    _require(min(distance.values()) > 0, "stationary aircraft")
    out["displacement"] = distance
    valid_ticks = {f["t"] for f in take["frames"]}
    in_take = [(r, tick) for r, tick in clock if tick in valid_ticks]
    _require(in_take and min(in_take)[0] <= first and max(in_take)[0] >= end,
             "director clock does not span the verified strike")
    out["takeTicks"] = {key: min(in_take, key=lambda item: abs(item[0] - out[key]))[1]
                        for key in ("startRec", "gunRec", "bombRec", "egressRec")}
    out["clientProjectiles"] = len({a["id"] for frame in take["frames"] for a in frame["actors"]
                                    if a["id"].startswith("proj_") and a["id"][5:] in ammo})


def audit(rows, take):
    """Validate server attribution even when the recording player's 192-block radius misses a sortie."""
    out = dict(ok=False, issues=[], leader=None, wing=None, startRec=None, gunRec=None,
               bombRec=None, egressRec=None, peakAgl=None, gun=0, bomb=0, fire=[], rounds={})
    out["pass"] = None
    try:
        _check(rows, take, out)
        out["ok"] = True
    except (ValueError, TypeError, KeyError, IndexError, AttributeError, OverflowError) as ex:
        out["issues"].append(f"wing: {ex}")
    return out
