"""Append only observed flight actors to a new take. The audited take stays untouched."""
import argparse
from collections import Counter, defaultdict
import hashlib
import json
import math
import os
from pathlib import Path
import re
import stat
import tempfile


def require(ok, message):
    if not ok:
        raise ValueError(message)


def sha(path):
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1 << 20), b""):
            digest.update(block)
    return digest.hexdigest()


def publish(path, content):
    """Publish on the same filesystem without replacing any existing path."""
    with tempfile.NamedTemporaryFile("w", dir=path.parent, encoding="utf8", delete=False) as temp:
        work = Path(temp.name)
        try:
            json.dump(content, temp, ensure_ascii=False, allow_nan=False, separators=(",", ":"))
            temp.flush()
            os.fsync(temp.fileno())
        except BaseException:
            temp.close()
            work.unlink()
            raise
    try:
        digest = sha(work)
        if path.exists():
            require(not path.is_symlink() and sha(path) == digest, "existing output differs: " + str(path))
        else:
            os.link(work, path)
    finally:
        work.unlink()
    if path.stat().st_mode & stat.S_IWUSR:
        path.chmod(stat.S_IREAD | stat.S_IRGRP | stat.S_IROTH)
    return digest


def valid(actor, expected):
    ship = expected == "valkyrienskies:ship"
    fields = {"id", "kind", "type", "pos", "vel", "yaw", "pitch", "roll"}
    if ship:
        fields.update(("quat", "pivot", "scale"))
    if set(actor) != fields or actor["type"] != expected or actor["kind"] != ("ship" if ship else "projectile"):
        return False
    def finite(n):
        return type(n) in (float, int) and math.isfinite(n)
    for key, limit in (("pos", 30_000_000), ("vel", 1e7), ("pivot", 1e8), ("scale", 1024), ("quat", 1.01)):
        if key in actor:
            v = actor[key]
            if not isinstance(v, list) or len(v) != (4 if key == "quat" else 3):
                return False
            if not all(finite(n) and abs(n) <= limit for n in v):
                return False
    if ship and (min(actor["scale"]) <= 0 or abs(sum(n*n for n in actor["quat"]) - 1) >= .01):
        return False
    return all(finite(actor[k]) and abs(actor[k]) <= 1e8 for k in ("yaw", "pitch", "roll"))


def supplement(game):
    root = game / "config/radaraddon/director"
    verdict, field = root / "audit.json", game / "field.tsv"
    audit_sha = sha(verdict)
    audit = json.loads(verdict.read_text(encoding="utf8"))
    wing = audit["wing"]
    require(audit["ok"] is True and wing["ok"] is True and not audit["issues"] and not wing["issues"],
            "source failed gameplay gates")
    require(re.fullmatch(r"take_[a-zA-Z0-9_]+_v3\.json", audit["take"]), "unexpected source name")
    source = root / "takes" / audit["take"]
    target = source.with_name(source.stem + "_wing.json")
    sidecar = root / "wing_evidence.json"
    require(sha(source) == audit["sha256"] and sha(field) == audit["notesSha256"], "source hashes changed")
    with source.open(encoding="utf8") as stream:
        take = json.load(stream)
    frames = take["frames"]
    require(take["takeId"] == source.stem and take["schemaVersion"] == 2
            and len(frames) == take["durationTicks"] == audit["durationTicks"]
            and all(f["t"] == n for n, f in enumerate(frames)), "source take identity or clock invalid")
    models = {v[0] for v in take["hulls"] if v[7] is True and v[8]}
    planes = {"ship_" + str(wing[k]) for k in ("leader", "wing") if wing[k] in models}
    guns = {"proj_" + uid: r for uid, r in wing["rounds"].items()
            if r["ship"] == wing["wing"] and r["tracer"] is True and r["stamp"] == "radaraddon_host_ship"
            and r["type"] in ("createbigcannons:ap_autocannon", "createbigcannons:flak_autocannon")}
    require(len(planes) == 2 and len(guns) == wing["gun"] > 0, "missing audited hull or gun identity")
    clocks, shots, skipped = {}, {}, []
    samples = defaultdict(dict)
    with field.open(encoding="utf8") as stream:
        for line, text in enumerate(stream, 1):
            age, rec, kind, *payload = text.rstrip("\r\n").split(" ", 3)
            moment = (int(age), int(rec))
            if moment[1] < 0:
                continue
            if kind == "CLOCK":
                t = int(payload[0].split()[0])
                require(t not in clocks, "duplicate director clock")
                clocks[t] = (moment, line)
            elif kind == "WING_JOIN":
                f = dict(re.findall(r"(\w+)=([^\s]+)", payload[0]))
                key = "proj_" + f["uuid"]
                if key in guns:
                    require(key not in shots and int(f["ship"]) == wing["wing"] and f["tracer"] == "true"
                            and f["weapon"] == "GUN" and f["type"] == guns[key]["type"]
                            and f["stamp"] == guns[key]["stamp"], "inconsistent gun receipt " + key)
                    shots[key] = (moment, line)
            elif kind in ("WING_POSE", "WING_AMMO"):
                actor = json.loads(payload[0])
                key = actor["id"]
                if kind == "WING_POSE" and key in planes:
                    expected = "valkyrienskies:ship"
                elif kind == "WING_AMMO" and key in guns:
                    expected = guns[key]["type"]
                    if key not in shots or not shots[key][0][1] <= moment[1] <= guns[key]["lastRec"]:
                        skipped.append([line, key, "outside verified lifetime"])
                        continue
                else:
                    continue  # Includes the original high-drag bombs already present in the take.
                if not valid(actor, expected) or key in samples[moment]:
                    samples[moment][key] = None
                    skipped.append([line, key, "incomplete or ambiguous actor"])
                else:
                    samples[moment][key] = (line, actor)
    require(set(shots) == set(guns), "missing native launch receipt")
    added, by_type, preserved = Counter(), Counter(), Counter()
    missing, proof, used = [], [], set()
    total = sum(len(f["actors"]) for f in frames)
    for frame in frames:
        tick = frame["t"]
        if tick not in clocks:
            missing.append([tick, "no CLOCK"])
            continue
        moment, clock_line = clocks[tick]
        actors = frame["actors"]
        existing = {x["id"] for x in actors}
        available = samples.get(moment, {})
        absent = sorted(planes - existing - available.keys())
        if absent:
            missing.append([tick, "no exact aircraft sample", absent])
        for key, row in available.items():
            if row is None:
                continue
            if key in existing:
                preserved[key] += 1
                continue
            if len(actors) >= 128 or total >= 262144:
                missing.append([tick, "director actor limit", key])
                continue
            line, actor = row
            actors.append(actor)
            total += 1
            added[key] += 1
            by_type[actor["type"]] += 1
            used.add(line)
            proof.append([tick, clock_line, *moment, line, key])
    take["takeId"] = target.stem
    require(sha(source) == audit["sha256"] and sha(field) == audit["notesSha256"] and sha(verdict) == audit_sha,
            "input changed during verification")
    evidence = dict(source=source.name, sourceSha256=audit["sha256"], notesSha256=audit["notesSha256"],
                    auditSha256=audit_sha, take=target.name, sha256=publish(target, take),
                    clock="exact (age, rec) from CLOCK; no interpolation or extrapolation",
                    scope="missing VS aircraft and admitted CBC rounds only; original actors and events retained",
                    passNumber=wing["pass"], leader=wing["leader"], wing=wing["wing"], gunUuids=len(guns),
                    joinLines={key: row[1] for key, row in shots.items()}, durationTicks=len(frames),
                    added=dict(added), byType=dict(by_type), preserved=dict(preserved), addedActors=len(proof),
                    distinctSourceRows=len(used), missing=missing, skipped=skipped,
                    columns=["directorTick", "clockLine", "age", "rec", "sampleLine", "actorId"], samples=proof)
    publish(sidecar, evidence)
    return evidence


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("game", type=Path)
    result = supplement(parser.parse_args().game)
    print(json.dumps({k: result[k] for k in ("take", "sha256", "byType", "addedActors", "gunUuids",
                                            "distinctSourceRows", "missing", "skipped")}, ensure_ascii=False))
