#!/usr/bin/env python3
"""把 TAOV AI 敌人蓝图（ai_schematics/*.nbt）打进本模组 jar。

jar 内目录：src/main/resources/data/radaraddon/ai_schematics/
  - <namespace>-<name>.nbt  TAOV 原格式（gzip NBT，根含 schematicsKey / schematicsContent）
  - index.txt               清单，DsBundledAiSchematics 按它注入 TAOV；构建时 checkAiSchematicIndex 校验
生成池：src/main/resources/data/radaraddon/ai_vehicles/bundled.json（TAOV AIVehicleUnitLoader 读）

用法（在仓库根目录）：
  python tools/ai/jar_ai_blueprint.py list
  python tools/ai/jar_ai_blueprint.py add  <文件.nbt> [--namespace NS] [--name NAME] [--type aircraft|ship]
                                           [--strength N] [--weight N] [--distance N] [--profession ID]
                                           [--no-pool] [--replace]
  python tools/ai/jar_ai_blueprint.py remove <namespace-name>[.nbt] [--keep-pool]
  python tools/ai/jar_ai_blueprint.py check
详细说明见 docs/ai/JAR-AI-BLUEPRINTS.md。
"""
from __future__ import annotations

import argparse
import gzip
import io
import json
import re
import struct
import sys
from pathlib import Path

SCHEM_REL = Path("src/main/resources/data/radaraddon/ai_schematics")
POOL_REL = Path("src/main/resources/data/radaraddon/ai_vehicles/bundled.json")
INDEX = "index.txt"
PART = re.compile(r"^[a-z0-9_.][a-z0-9_.\-]*$", re.I)
TYPES = {"aircraft": "taov_core:aircraft", "ship": "taov_core:ship"}


class ToolError(Exception):
    pass


# ---------------- 最小 NBT 读写（保留原类型，往返不变） ----------------

def _read_payload(b: io.BytesIO, t: int):
    if t == 1:
        return struct.unpack(">b", b.read(1))[0]
    if t == 2:
        return struct.unpack(">h", b.read(2))[0]
    if t == 3:
        return struct.unpack(">i", b.read(4))[0]
    if t == 4:
        return struct.unpack(">q", b.read(8))[0]
    if t == 5:
        return b.read(4)
    if t == 6:
        return b.read(8)
    if t == 7:
        n = struct.unpack(">i", b.read(4))[0]
        return b.read(n)
    if t == 8:
        n = struct.unpack(">H", b.read(2))[0]
        return b.read(n).decode("utf-8", "surrogatepass")
    if t == 9:
        et = b.read(1)[0]
        n = struct.unpack(">i", b.read(4))[0]
        return (et, [_read_payload(b, et) for _ in range(n)])
    if t == 10:
        out = {}
        while True:
            ct = b.read(1)
            if not ct:
                raise ToolError("NBT 截断")
            ct = ct[0]
            if ct == 0:
                return out
            n = struct.unpack(">H", b.read(2))[0]
            name = b.read(n).decode("utf-8", "surrogatepass")
            out[name] = (ct, _read_payload(b, ct))
    if t == 11:
        n = struct.unpack(">i", b.read(4))[0]
        return b.read(4 * n)
    if t == 12:
        n = struct.unpack(">i", b.read(4))[0]
        return b.read(8 * n)
    raise ToolError(f"未知 NBT 类型 {t}")


def _write_payload(o: io.BytesIO, t: int, v) -> None:
    if t == 1:
        o.write(struct.pack(">b", v))
    elif t == 2:
        o.write(struct.pack(">h", v))
    elif t == 3:
        o.write(struct.pack(">i", v))
    elif t == 4:
        o.write(struct.pack(">q", v))
    elif t in (5, 6):
        o.write(v)
    elif t == 7:
        o.write(struct.pack(">i", len(v)))
        o.write(v)
    elif t == 8:
        raw = v.encode("utf-8", "surrogatepass")
        o.write(struct.pack(">H", len(raw)))
        o.write(raw)
    elif t == 9:
        et, items = v
        o.write(bytes([et]))
        o.write(struct.pack(">i", len(items)))
        for it in items:
            _write_payload(o, et, it)
    elif t == 10:
        for name, (ct, cv) in v.items():
            o.write(bytes([ct]))
            raw = name.encode("utf-8", "surrogatepass")
            o.write(struct.pack(">H", len(raw)))
            o.write(raw)
            _write_payload(o, ct, cv)
        o.write(b"\x00")
    elif t == 11:
        o.write(struct.pack(">i", len(v) // 4))
        o.write(v)
    elif t == 12:
        o.write(struct.pack(">i", len(v) // 8))
        o.write(v)
    else:
        raise ToolError(f"未知 NBT 类型 {t}")


def read_nbt(data: bytes):
    """返回 (根名, 根 compound)。"""
    try:
        raw = gzip.decompress(data)
    except OSError as e:
        raise ToolError(f"不是 gzip NBT：{e}")
    b = io.BytesIO(raw)
    t = b.read(1)
    if not t or t[0] != 10:
        raise ToolError("根不是 compound")
    n = struct.unpack(">H", b.read(2))[0]
    name = b.read(n).decode("utf-8", "surrogatepass")
    try:
        return name, _read_payload(b, 10)
    except (struct.error, IndexError) as e:
        raise ToolError(f"NBT 截断：{e}")


def write_nbt(name: str, root: dict) -> bytes:
    o = io.BytesIO()
    o.write(b"\x0a")
    raw = name.encode("utf-8")
    o.write(struct.pack(">H", len(raw)))
    o.write(raw)
    _write_payload(o, 10, root)
    return gzip.compress(o.getvalue(), mtime=0)


def schematic_key(root: dict) -> tuple[str, str]:
    """TAOV 格式校验，返回 (namespace, name)。"""
    key = root.get("schematicsKey")
    body = root.get("schematicsContent")
    if not key or key[0] != 10 or not body or body[0] != 10:
        raise ToolError("缺 schematicsKey / schematicsContent，不是 TAOV AI 蓝图（ai_schematics 里的 .nbt）")
    ns, name = key[1].get("namespace"), key[1].get("name")
    if not ns or ns[0] != 8 or not name or name[0] != 8:
        raise ToolError("schematicsKey 缺 namespace/name 字符串")
    if "block_data" not in body[1]:
        raise ToolError("schematicsContent 缺 block_data，蓝图为空或格式不对")
    return ns[1], name[1]


# ---------------- 仓库内文件 ----------------

class Repo:
    def __init__(self, root: Path):
        self.root = root
        self.dir = root / SCHEM_REL
        self.pool = root / POOL_REL
        if not self.dir.is_dir():
            raise ToolError(f"找不到 {self.dir}；请在仓库根目录运行或传 --root")

    def index(self) -> list[str]:
        p = self.dir / INDEX
        if not p.exists():
            return []
        out = []
        for line in p.read_text(encoding="utf-8-sig").splitlines():
            line = line.strip()
            if line and not line.startswith("#") and line not in out:
                out.append(line)
        return out

    def write_index(self, files: list[str]) -> None:
        (self.dir / INDEX).write_text("".join(f + "\n" for f in files), encoding="utf-8", newline="\n")

    def nbt_files(self) -> list[str]:
        return sorted(p.name for p in self.dir.glob("*.nbt"))

    def pool_rows(self) -> list[dict]:
        if not self.pool.exists():
            return []
        rows = json.loads(self.pool.read_text(encoding="utf-8-sig"))
        if not isinstance(rows, list):
            raise ToolError(f"{POOL_REL} 不是 JSON 数组")
        return rows

    def write_pool(self, rows: list[dict]) -> None:
        body = ",\n".join("  " + json.dumps(r, ensure_ascii=False, separators=(",", ":")) for r in rows)
        self.pool.parent.mkdir(parents=True, exist_ok=True)
        self.pool.write_text("[\n" + body + "\n]\n", encoding="utf-8", newline="\n")


def file_name(ns: str, name: str) -> str:
    return f"{ns}-{name}.nbt"


def cmd_add(repo: Repo, a) -> int:
    src = Path(a.file)
    if not src.is_file():
        raise ToolError(f"文件不存在：{src}")
    data = src.read_bytes()
    root_name, root = read_nbt(data)
    ns, name = schematic_key(root)
    new_ns, new_name = a.namespace or ns, a.name or name
    for part in (new_ns, new_name):
        if not PART.match(part):
            raise ToolError(f"命名空间/名称只能用字母数字 _ . -：{part!r}")
    if "-" in new_ns:
        raise ToolError("命名空间不能含 '-'（TAOV 文件名用 '-' 分隔命名空间与名称）")
    if (new_ns, new_name) != (ns, name):
        root["schematicsKey"][1]["namespace"] = (8, new_ns)
        root["schematicsKey"][1]["name"] = (8, new_name)
        data = write_nbt(root_name, root)
    target = file_name(new_ns, new_name)
    dest = repo.dir / target
    if dest.exists() and not a.replace:
        raise ToolError(f"jar 里已有 {target}；确认覆盖请加 --replace")
    dest.write_bytes(data)
    files = repo.index()
    if target not in files:
        files.append(target)
    repo.write_index(files)
    pool_msg = "未写生成池（--no-pool）"
    if not a.no_pool:
        rows = [r for r in repo.pool_rows() if not (r.get("namespace") == new_ns and r.get("name") == new_name)]
        rows.append({
            "namespace": new_ns, "name": new_name, "vehicleType": TYPES[a.type],
            "profession": a.profession, "strengthReference": a.strength,
            "weight": a.weight, "generateDistance": a.distance,
        })
        repo.write_pool(rows)
        pool_msg = f"生成池行 type={a.type} weight={a.weight}"
    renamed = "" if (new_ns, new_name) == (ns, name) else f"（原键 {ns}:{name} 已改写）"
    print(f"OK 已加入 jar：{target}{renamed}；{pool_msg}")
    print(f"   游戏内键 {new_ns}:{new_name}，生成：/cai spawn {new_ns} {new_name}")
    return 0


def cmd_remove(repo: Repo, a) -> int:
    target = a.key if a.key.endswith(".nbt") else a.key + ".nbt"
    dest = repo.dir / target
    files = repo.index()
    if not dest.exists() and target not in files:
        raise ToolError(f"jar 里没有 {target}")
    ns_name = None
    if dest.exists():
        try:
            ns_name = schematic_key(read_nbt(dest.read_bytes())[1])
        except ToolError:
            ns_name = None
        dest.unlink()
    repo.write_index([f for f in files if f != target])
    if not a.keep_pool and ns_name:
        rows = repo.pool_rows()
        kept = [r for r in rows if not (r.get("namespace") == ns_name[0] and r.get("name") == ns_name[1])]
        if len(kept) != len(rows):
            repo.write_pool(kept)
    print(f"OK 已从 jar 移除 {target}")
    return 0


def collect(repo: Repo) -> tuple[list[str], list[str], list[tuple]]:
    """返回 (errors, warnings, rows[(file, key, pool)])。"""
    errors, warns, rows = [], [], []
    files = repo.index()
    present = set(repo.nbt_files())
    if not (repo.dir / INDEX).exists():
        errors.append("缺 index.txt")
    for f in files:
        if "/" in f or "\\" in f or ".." in f or not f.lower().endswith(".nbt"):
            errors.append(f"index 非法条目 {f}")
    for f in sorted(present - set(files)):
        errors.append(f"{f} 在目录里但不在 index.txt（不会被打进游戏）")
    for f in files:
        if f not in present:
            errors.append(f"index.txt 列了 {f} 但文件不存在")
    try:
        pool = repo.pool_rows()
    except (ToolError, ValueError) as e:
        errors.append(f"{POOL_REL}: {e}")
        pool = []
    pooled = {(r.get("namespace"), r.get("name")) for r in pool}
    seen = {}
    for f in files:
        if f not in present:
            continue
        try:
            ns, name = schematic_key(read_nbt((repo.dir / f).read_bytes())[1])
        except ToolError as e:
            errors.append(f"{f}: {e}")
            continue
        if f != file_name(ns, name):
            # TAOV 只认 schematicsKey，文件名不参与；旧文件不改，只提示（新文件由 add 保证一致）
            warns.append(f"{f}: 内部键是 {ns}:{name}，与文件名不一致；游戏里要用 {ns}:{name}")
        if (ns, name) in seen:
            errors.append(f"{f}: 键 {ns}:{name} 与 {seen[(ns, name)]} 重复")
        seen[(ns, name)] = f
        has_pool = (ns, name) in pooled
        if not has_pool:
            warns.append(f"{f}: 生成池没有对应行（只能用 /cai spawn 或竞技场按键调用）")
        rows.append((f, f"{ns}:{name}", has_pool))
    for ns, name in sorted(pooled - set(seen), key=str):
        if ns == "default" or ns == "radaraddon":
            warns.append(f"生成池行 {ns}:{name} 在 jar 里没有蓝图（需玩家文件夹自带）")
    return errors, warns, rows


def cmd_list(repo: Repo, a) -> int:
    errors, warns, rows = collect(repo)
    for f, key, pool in rows:
        print(f"{f:32s} {key:28s} {'池' if pool else '-'}")
    print(f"共 {len(rows)} 份")
    for w in warns:
        print("WARN", w)
    for e in errors:
        print("ERROR", e)
    return 1 if errors else 0


def cmd_check(repo: Repo, a) -> int:
    errors, warns, rows = collect(repo)
    for w in warns:
        print("WARN", w)
    for e in errors:
        print("ERROR", e)
    print(("FAIL" if errors else "PASS") + f" jar AI 蓝图 {len(rows)} 份，错误 {len(errors)}，警告 {len(warns)}")
    return 1 if errors else 0


def main(argv=None) -> int:
    ap = argparse.ArgumentParser(description="TAOV AI 敌人蓝图打进 jar")
    ap.add_argument("--root", default=".", help="仓库根目录")
    sub = ap.add_subparsers(dest="cmd", required=True)
    sub.add_parser("list")
    sub.add_parser("check")
    ad = sub.add_parser("add")
    ad.add_argument("file")
    ad.add_argument("--namespace")
    ad.add_argument("--name")
    ad.add_argument("--type", choices=sorted(TYPES), default="aircraft")
    ad.add_argument("--strength", type=int, default=80)
    ad.add_argument("--weight", type=int, default=0, help="0=不自然刷新，只供指令/竞技场/编制调用")
    ad.add_argument("--distance", type=int, default=400)
    ad.add_argument("--profession", default="taov_core:normal")
    ad.add_argument("--no-pool", action="store_true")
    ad.add_argument("--replace", action="store_true")
    rm = sub.add_parser("remove")
    rm.add_argument("key")
    rm.add_argument("--keep-pool", action="store_true")
    a = ap.parse_args(argv)
    try:
        repo = Repo(Path(a.root).resolve())
        return {"list": cmd_list, "check": cmd_check, "add": cmd_add, "remove": cmd_remove}[a.cmd](repo, a)
    except ToolError as e:
        print("ERROR", e, file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())
