#!/usr/bin/env python3
"""BREAD-FULL assets: copy the resources of a list of mianbao blocks into radaraddon (BREAD-B1 card §3.2).

  python -I tools/ai/bread_assets.py <extracted jar dir> <id csv> [--check] [--batch B1]

For every id: blockstate, block/item models (following parents inside the mianbao namespace), the textures they
use (+ .mcmeta), the block loot table, en_us/zh_cn names, and the block-tag entries of these ids. In JSON only the
resource-location prefix "mianbaos_modernwarfare:" is changed to "radaraddon:" (textual, at the start of a JSON
string; everything else, e.g. render_type, stays byte for byte).

Rules: a target that already exists with the same bytes is skipped; with other bytes the repo version is KEPT and
the file is listed in docs/ai/evidence/bread-full/assets-conflicts.csv. Lang keys are only added, never overwritten.
Tags: entries appended to the repo's tag files (replace:false), the mod's own tags era/fencearmor go to radaraddon:.
Writes docs/ai/evidence/bread-full/assets-manifest.csv (target, source, sha256, origin).
--check rebuilds the plan and compares it with the repo: prints the number of differences (0 = in sync).
The jar content is read as data only; nothing in it is executed.
"""
import argparse
import csv
import hashlib
import io
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / "src/main/resources"
EVID = ROOT / "docs/ai/evidence/bread-full"
OLD, NEW = "mianbaos_modernwarfare", "radaraddon"
ORIGIN = "mianbao 2.7.0 作者内容（作者授权给用户，用户 11-18 确认）"
# ids whose art shows a third-party trademark: ported (old saves need the ids) but flagged for the user's decision
SUSPECT = {
    "symbol_arasaka_white": "疑似第三方商标图案（Cyberpunk 2077 Arasaka），待用户确认",
    "symbol_arasaka_red": "疑似第三方商标图案（Cyberpunk 2077 Arasaka），待用户确认",
    "symbol_militech": "疑似第三方商标图案（Cyberpunk 2077 Militech），待用户确认",
}
# block tags: jar file -> repo file
TAGS = {
    "data/minecraft/tags/blocks/mineable/pickaxe.json": "data/minecraft/tags/blocks/mineable/pickaxe.json",
    "data/minecraft/tags/blocks/needs_iron_tool.json": "data/minecraft/tags/blocks/needs_iron_tool.json",
    "data/createbigcannons/tags/blocks/spark_effect_on_impact.json": "data/createbigcannons/tags/blocks/spark_effect_on_impact.json",
    "data/mianbaos_modernwarfare/tags/blocks/era.json": "data/radaraddon/tags/blocks/era.json",
    "data/mianbaos_modernwarfare/tags/blocks/fencearmor.json": "data/radaraddon/tags/blocks/fencearmor.json",
}
LANGS = ("en_us", "zh_cn")


def rewrite(raw):
    """Change only the namespace prefix at the start of JSON strings; verify nothing else changed."""
    text = raw.decode("utf-8")
    out = text.replace('"' + OLD + ":", '"' + NEW + ":")
    a, b = json.loads(text), json.loads(out)

    def walk(x, y):
        if isinstance(x, dict):
            assert x.keys() == y.keys()
            for k in x:
                walk(x[k], y[k])
        elif isinstance(x, list):
            assert len(x) == len(y)
            for p, q in zip(x, y):
                walk(p, q)
        elif isinstance(x, str):
            assert y == (NEW + x[len(OLD):] if x.startswith(OLD + ":") else x), (x, y)
        else:
            assert x == y
    walk(a, b)
    if OLD + ":" in out:
        raise SystemExit(f"bread_assets: '{OLD}:' left inside a string: {out[:120]}")
    return out.encode("utf-8")


def strings(o):
    if isinstance(o, str):
        yield o
    elif isinstance(o, dict):
        for v in o.values():
            yield from strings(v)
    elif isinstance(o, list):
        for v in o:
            yield from strings(v)


def split_rl(s):
    return s.split(":", 1) if ":" in s else ("minecraft", s)


def plan(jar, ids):
    """-> files {target rel path: (source rel path, bytes, ids)}, lang {lang: {key: value}}, tags {repo rel: [values]}, notes."""
    A = jar / "assets" / OLD
    files, notes = {}, []

    def add(src_rel, dst_rel, data, bid):
        if dst_rel in files:
            files[dst_rel][2].add(bid)
            return
        files[dst_rel] = (src_rel, data, {bid})

    for bid in ids:
        bs_rel = f"assets/{OLD}/blockstates/{bid}.json"
        bs = jar / bs_rel
        if not bs.exists():
            raise SystemExit(f"bread_assets: no blockstate for {bid}")
        add(bs_rel, f"assets/{NEW}/blockstates/{bid}.json", rewrite(bs.read_bytes()), bid)
        models = [s for s in strings(json.loads(bs.read_text(encoding="utf-8"))) if s.startswith(OLD + ":")]
        models.append(f"{OLD}:item/{bid}")
        seen = set()
        while models:
            m = models.pop()
            if m in seen:
                continue
            seen.add(m)
            ns, p = split_rl(m)
            if ns != OLD:
                continue
            rel = f"assets/{OLD}/models/{p}.json"
            f = jar / rel
            if not f.exists():
                raise SystemExit(f"bread_assets: {bid}: missing model {m}")
            add(rel, f"assets/{NEW}/models/{p}.json", rewrite(f.read_bytes()), bid)
            j = json.loads(f.read_text(encoding="utf-8"))
            if "loader" in j:
                raise SystemExit(f"bread_assets: {bid}: model {m} uses a loader ({j['loader']}), not handled")
            if "parent" in j:
                pn, pp = split_rl(j["parent"])
                models.append(f"{pn}:{pp}")
            for v in j.get("textures", {}).values():
                if v.startswith("#"):
                    continue
                tn, tp = split_rl(v)
                if tn != OLD:
                    continue
                for ext in (".png", ".png.mcmeta"):
                    trel = f"assets/{OLD}/textures/{tp}{ext}"
                    if (jar / trel).exists():
                        add(trel, f"assets/{NEW}/textures/{tp}{ext}", (jar / trel).read_bytes(), bid)
                    elif ext == ".png":
                        raise SystemExit(f"bread_assets: {bid}: missing texture {v}")
        loot_rel = f"data/{OLD}/loot_tables/blocks/{bid}.json"
        if (jar / loot_rel).exists():
            add(loot_rel, f"data/{NEW}/loot_tables/blocks/{bid}.json", rewrite((jar / loot_rel).read_bytes()), bid)
        else:
            notes.append(f"{bid}: the jar has no loot table (drops nothing in the original too)")
    lang = {}
    for lg in LANGS:
        src = json.loads((A / "lang" / f"{lg}.json").read_text(encoding="utf-8"))
        lang[lg] = {}
        for bid in ids:
            for kind in ("block", "item"):
                k = f"{kind}.{OLD}.{bid}"
                if k in src:
                    lang[lg][f"{kind}.{NEW}.{bid}"] = src[k]
    tags = {}
    idset = set(ids)
    for src_rel, dst_rel in TAGS.items():
        vals = json.loads((jar / src_rel).read_text(encoding="utf-8")).get("values", [])
        tags[dst_rel] = [NEW + ":" + v.split(":", 1)[1] for v in vals
                         if isinstance(v, str) and v.startswith(OLD + ":") and v.split(":", 1)[1] in idset]
    return files, lang, tags, notes


def origin_of(bids):
    flagged = {SUSPECT[b] for b in bids if b in SUSPECT}
    if flagged and all(b in SUSPECT for b in bids):
        return " / ".join(sorted(flagged))
    return ORIGIN


def lang_text(path, add):
    """Append keys before the closing brace, keeping the existing file's formatting; returns (text, added)."""
    text = path.read_text(encoding="utf-8")
    cur = json.loads(text)
    new = {k: v for k, v in add.items() if k not in cur}
    if not new:
        return text, 0
    body = text.rstrip()
    assert body.endswith("}")
    body = body[:-1].rstrip()
    lines = "".join(f",\n  {json.dumps(k, ensure_ascii=False)}: {json.dumps(v, ensure_ascii=False)}" for k, v in sorted(new.items()))
    out = body + lines + "\n}\n"
    merged = json.loads(out)
    assert all(merged[k] == cur[k] for k in cur) and len(merged) == len(cur) + len(new)
    return out, len(new)


def tag_text(path, values):
    if path.exists():
        text = path.read_text(encoding="utf-8")
        cur = json.loads(text)
        if cur.get("replace", False):
            raise SystemExit(f"bread_assets: {path} has replace:true")
        if json.dumps(cur, indent=2, ensure_ascii=False) + "\n" != text and json.dumps(cur, indent=2, ensure_ascii=False) != text:
            raise SystemExit(f"bread_assets: {path} is not in the indent-2 layout; not touching it")
    else:
        cur = {"replace": False, "values": []}
    have = set(v if isinstance(v, str) else v.get("id") for v in cur["values"])
    added = [v for v in values if v not in have]
    cur["values"] = cur["values"] + added
    return json.dumps(cur, indent=2, ensure_ascii=False) + "\n", len(added)


def sha(b):
    return hashlib.sha256(b).hexdigest()


def run(jar, ids, check):
    files, lang, tags, notes = plan(jar, ids)
    diffs, conflicts, manifest = [], [], []
    written = skipped = 0
    for dst in sorted(files):
        src_rel, data, bids = files[dst]
        target = RES / dst
        manifest.append((f"src/main/resources/{dst}", src_rel, sha(data), origin_of(bids)))
        if target.exists():
            cur = target.read_bytes()
            if cur == data:
                skipped += 1
                continue
            conflicts.append((f"src/main/resources/{dst}", src_rel, sha(cur), sha(data), ";".join(sorted(bids))))
            continue
        if check:
            diffs.append(f"missing {dst}")
        else:
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(data)
            written += 1
    for lg, add in lang.items():
        p = RES / f"assets/{NEW}/lang/{lg}.json"
        text, n = lang_text(p, add)
        if n:
            if check:
                diffs.append(f"lang {lg}: {n} keys missing")
            else:
                p.write_text(text, encoding="utf-8", newline="\n")
    for rel, values in tags.items():
        p = RES / rel
        text, n = tag_text(p, values)
        if n or not p.exists():
            if check:
                diffs.append(f"tag {rel}: {n} entries missing")
            else:
                p.parent.mkdir(parents=True, exist_ok=True)
                p.write_text(text, encoding="utf-8", newline="\n")
    man_buf = io.StringIO()
    w = csv.writer(man_buf, lineterminator="\n")
    w.writerow(["target", "source", "sha256", "origin"])
    w.writerows(manifest)
    con_buf = io.StringIO()
    w = csv.writer(con_buf, lineterminator="\n")
    w.writerow(["target", "source", "repo_sha256", "jar_rewritten_sha256", "ids"])
    w.writerows(conflicts)
    outs = {EVID / "assets-manifest.csv": man_buf.getvalue(), EVID / "assets-conflicts.csv": con_buf.getvalue()}
    for p, text in outs.items():
        if check:
            if not p.exists() or p.read_text(encoding="utf-8") != text:
                diffs.append(f"{p.name} differs from a fresh run")
        else:
            p.write_text(text, encoding="utf-8", newline="\n")
    tag_n = {k: len(v) for k, v in tags.items()}
    print(f"bread_assets: {len(ids)} ids, {len(files)} files ({written} written, {skipped} identical, "
          f"{len(conflicts)} conflicts kept repo), lang {', '.join(f'{k}:{len(v)}' for k, v in lang.items())}, tags {tag_n}")
    for n in notes:
        print("  note:", n)
    if check:
        print(f"bread_assets --check: {len(diffs)} differences")
        for d in diffs[:40]:
            print("  ", d)
        return 1 if diffs else 0
    return 0


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("jar")
    ap.add_argument("ids")
    ap.add_argument("--check", action="store_true")
    a = ap.parse_args()
    ids = [r["id"].strip() for r in csv.DictReader(open(a.ids, encoding="utf-8", newline=""))]
    return run(Path(a.jar), ids, a.check)


if __name__ == "__main__":
    sys.exit(main())
