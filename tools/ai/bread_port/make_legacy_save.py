#!/usr/bin/env python3
"""BREAD-B1 §3.5: turn a world built with radaraddon into one that looks saved by the original mianbao mod.

  python -I tools/ai/bread_port/make_legacy_save.py <world dir> [--ids CSV] [--extra p1,p2,...] [--effects p1,p2,...]

Every NBT string equal to "radaraddon:<p>" for a listed path p becomes "mianbaos_modernwarfare:<p>" in: level.dat
(Forge registry snapshot keys, the host player), playerdata/*.dat, region/*.mca (palettes, block-entity ids, items in
containers), entities/*.mca (item entities). Paths: the ids in --ids (default: B1 list) + --extra + --effects.
Also: the player capability key radaraddon:player_variables is renamed to mianbaos_modernwarfare:player_variables
(the empty legacy key this mod writes is dropped first); the listed effects get new numeric ids in the snapshot and
the players' ActiveEffects "Id" follows them ("forge:id" is renamed by the string rule); the mod list gains
mianbaos_modernwarfare 2.7.0. level.dat_old is removed. Pure Python (own NBT / Anvil code), no third-party packages.
Run it on a copy: the world is rewritten in place.
"""
import argparse
import csv
import gzip
import io
import struct
import sys
import time
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
OLD, NEW = "mianbaos_modernwarfare", "radaraddon"

# ---------------------------------------------------------------- NBT (big endian), values kept with their tag type

END, BYTE, SHORT, INT, LONG, FLOAT, DOUBLE, BYTE_ARRAY, STRING, LIST, COMPOUND, INT_ARRAY, LONG_ARRAY = range(13)


class R:
    def __init__(self, b):
        self.b, self.i = b, 0

    def take(self, n):
        v = self.b[self.i:self.i + n]
        self.i += n
        return v

    def u(self, fmt):
        n = struct.calcsize(fmt)
        return struct.unpack(">" + fmt, self.take(n))[0]

    def string(self):
        n = self.u("H")
        return self.take(n).decode("utf-8", "surrogatepass")


def read_payload(r, t):
    if t == BYTE: return r.u("b")
    if t == SHORT: return r.u("h")
    if t == INT: return r.u("i")
    if t == LONG: return r.u("q")
    if t == FLOAT: return r.take(4)  # raw bytes: exact round trip
    if t == DOUBLE: return r.take(8)
    if t == BYTE_ARRAY: return r.take(r.u("i"))
    if t == STRING: return r.string()
    if t == LIST:
        et, n = r.u("b"), r.u("i")
        return (et, [read_payload(r, et) for _ in range(n)])
    if t == COMPOUND:
        d = {}
        while True:
            ct = r.u("b")
            if ct == END:
                return d
            name = r.string()
            d[name] = (ct, read_payload(r, ct))
    if t == INT_ARRAY:
        n = r.u("i")
        return r.take(4 * n)
    if t == LONG_ARRAY:
        n = r.u("i")
        return r.take(8 * n)
    raise ValueError(f"bad tag {t}")


def write_string(out, s):
    b = s.encode("utf-8", "surrogatepass")
    out.write(struct.pack(">H", len(b)))
    out.write(b)


def write_payload(out, t, v):
    if t == BYTE: out.write(struct.pack(">b", v))
    elif t == SHORT: out.write(struct.pack(">h", v))
    elif t == INT: out.write(struct.pack(">i", v))
    elif t == LONG: out.write(struct.pack(">q", v))
    elif t in (FLOAT, DOUBLE): out.write(v)
    elif t == BYTE_ARRAY:
        out.write(struct.pack(">i", len(v))); out.write(v)
    elif t == STRING: write_string(out, v)
    elif t == LIST:
        et, items = v
        out.write(struct.pack(">bi", et if items else (et or END), len(items)))
        for x in items:
            write_payload(out, et, x)
    elif t == COMPOUND:
        for name, (ct, cv) in v.items():
            out.write(struct.pack(">b", ct)); write_string(out, name); write_payload(out, ct, cv)
        out.write(b"\x00")
    elif t == INT_ARRAY:
        out.write(struct.pack(">i", len(v) // 4)); out.write(v)
    elif t == LONG_ARRAY:
        out.write(struct.pack(">i", len(v) // 8)); out.write(v)
    else:
        raise ValueError(t)


def parse(b):
    r = R(b)
    t = r.u("b")
    assert t == COMPOUND
    name = r.string()
    return name, read_payload(r, COMPOUND)


def dump(name, root):
    out = io.BytesIO()
    out.write(b"\x0a"); write_string(out, name); write_payload(out, COMPOUND, root)
    return out.getvalue()


# ---------------------------------------------------------------- rewriting

class Rewriter:
    def __init__(self, paths, effects):
        self.paths, self.effects = paths, effects
        self.count = {}
        self.effect_ids = {}  # old numeric id -> new numeric id (radaraddon effect renamed)

    def name(self, s):
        if s.startswith(NEW + ":") and s[len(NEW) + 1:] in self.paths:
            return OLD + ":" + s[len(NEW) + 1:]
        return None

    def walk(self, t, v, where):
        """Rewrite in place; returns the new value."""
        if t == STRING:
            n = self.name(v)
            if n:
                self.count[where] = self.count.get(where, 0) + 1
                return n
            return v
        if t == LIST:
            et, items = v
            return (et, [self.walk(et, x, where) for x in items])
        if t == COMPOUND:
            for k in list(v):
                ct, cv = v[k]
                v[k] = (ct, self.walk(ct, cv, where))
            return v
        return v

    def snapshot(self, fml):
        regs = fml.get("Registries")
        if not regs:
            raise SystemExit("make_legacy_save: level.dat has no fml.Registries snapshot")
        regs = regs[1]
        eff = regs.get("minecraft:mob_effect")
        if eff:
            ids = eff[1]["ids"][1][1]
            top = max(e["V"][1] for e in ids)
            nxt = top + 100
            for e in sorted(ids, key=lambda e: e["V"][1]):
                k = e["K"][1]
                if k.startswith(NEW + ":") and k.split(":", 1)[1] in self.effects:
                    self.effect_ids[e["V"][1]] = nxt
                    e["V"] = (e["V"][0], nxt)
                    nxt += 1
        self.walk(COMPOUND, regs, "level.dat registry snapshot")
        mods = fml.get("LoadingModList")
        if mods and not any(m.get("ModId", (0, ""))[1] == OLD for m in mods[1][1]):
            mods[1][1].append({"ModId": (STRING, OLD), "ModVersion": (STRING, "2.7.0")})

    def player(self, p, where):
        caps = p.get("ForgeCaps")
        if caps:
            c = caps[1]
            key_new, key_old = NEW + ":player_variables", OLD + ":player_variables"
            if key_new in c:
                c.pop(key_old, None)
                c[key_old] = c.pop(key_new)
                self.count[where + " capability key"] = 1
        effs = p.get("ActiveEffects")
        if effs:
            for e in effs[1][1]:
                fid = e.get("forge:id", (STRING, ""))[1]
                if fid.startswith(NEW + ":") and fid.split(":", 1)[1] in self.effects and "Id" in e:
                    t, old = e["Id"]
                    if old in self.effect_ids:
                        e["Id"] = (t, self.effect_ids[old])
                        self.count[where + " effect numeric Id"] = self.count.get(where + " effect numeric Id", 0) + 1
        self.walk(COMPOUND, p, where)


def rewrite_gzip_nbt(path, fn):
    name, root = parse(gzip.decompress(path.read_bytes()))
    fn(root)
    path.write_bytes(gzip.compress(dump(name, root), mtime=0))


def rewrite_region(path, rw, where):
    data = path.read_bytes()
    if len(data) < 8192:
        return 0
    header = data[:4096]
    stamps = data[4096:8192]
    chunks = []
    for i in range(1024):
        off = int.from_bytes(header[i * 4:i * 4 + 3], "big")
        cnt = header[i * 4 + 3]
        if off == 0 or cnt == 0:
            chunks.append(None)
            continue
        start = off * 4096
        length = int.from_bytes(data[start:start + 4], "big")
        comp = data[start + 4]
        raw = data[start + 5:start + 4 + length]
        if comp == 2:
            nbt = zlib.decompress(raw)
        elif comp == 1:
            nbt = gzip.decompress(raw)
        elif comp == 3:
            nbt = raw
        else:
            raise SystemExit(f"{path}: chunk compression {comp} not handled")
        name, root = parse(nbt)
        rw.walk(COMPOUND, root, where)
        chunks.append(zlib.compress(dump(name, root)))
    out = bytearray(8192)
    out[4096:8192] = stamps
    sector = 2
    n = 0
    for i, c in enumerate(chunks):
        if c is None:
            continue
        body = struct.pack(">ib", len(c) + 1, 2) + c
        sectors = (len(body) + 4095) // 4096
        out[i * 4:i * 4 + 4] = sector.to_bytes(3, "big") + bytes([sectors])
        out += body + b"\x00" * (sectors * 4096 - len(body))
        sector += sectors
        n += 1
    path.write_bytes(bytes(out))
    return n


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("world")
    ap.add_argument("--ids", default=str(ROOT / "docs/ai/evidence/bread-full/b1-blocks.csv"))
    ap.add_argument("--extra", default="")
    ap.add_argument("--effects", default="")
    a = ap.parse_args()
    world = Path(a.world)
    paths = {r["id"].strip() for r in csv.DictReader(open(a.ids, encoding="utf-8"))}
    extra = {x for x in a.extra.split(",") if x}
    effects = {x for x in a.effects.split(",") if x}
    rw = Rewriter(paths | extra | effects, effects)

    def level(root):
        rw.snapshot(root["fml"][1])
        data = root["Data"][1]
        if "Player" in data:
            rw.player(data["Player"][1], "level.dat host player")
        rw.walk(COMPOUND, data, "level.dat other")
    rewrite_gzip_nbt(world / "level.dat", level)
    (world / "level.dat_old").unlink(missing_ok=True)
    for p in sorted((world / "playerdata").glob("*.dat")):
        rewrite_gzip_nbt(p, lambda root: rw.player(root, "playerdata"))
    chunks = 0
    for sub, where in (("region", "region chunks"), ("entities", "entity chunks")):
        for p in sorted((world / sub).glob("*.mca")):
            chunks += rewrite_region(p, rw, where)
    print(f"make_legacy_save: {world.name}: {chunks} chunks rewritten; effects renumbered {len(rw.effect_ids)}")
    for k, v in sorted(rw.count.items()):
        print(f"  {k}: {v}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
