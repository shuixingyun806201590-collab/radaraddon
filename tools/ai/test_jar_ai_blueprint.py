#!/usr/bin/env python3
"""jar 内置 TAOV AI 蓝图：工具 add/remove/check 与加载源码契约。"""
from __future__ import annotations

import gzip
import shutil
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "tools" / "ai"))
import jar_ai_blueprint as tool  # noqa: E402

PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


def fake_repo(tmp: Path) -> Path:
    d = tmp / tool.SCHEM_REL
    d.mkdir(parents=True)
    src = ROOT / tool.SCHEM_REL
    for f in ("default-noxes.nbt", "default-xgetl.nbt"):
        shutil.copy(src / f, d / f)
    (d / "index.txt").write_text("default-noxes.nbt\ndefault-xgetl.nbt\n", encoding="utf-8")
    p = tmp / tool.POOL_REL
    p.parent.mkdir(parents=True)
    p.write_text('[\n  {"namespace":"default","name":"noxes","weight":0}\n]\n', encoding="utf-8")
    return tmp


def run(root: Path, *args) -> int:
    return tool.main(["--root", str(root), *args])


def main() -> int:
    src = ROOT / tool.SCHEM_REL / "default-noxes.nbt"
    # NBT 往返不变（不改写时 add 是原样字节复制，改名时才重写）
    for f in sorted((ROOT / tool.SCHEM_REL).glob("*.nbt")):
        data = f.read_bytes()
        n, r = tool.read_nbt(data)
        check(gzip.decompress(tool.write_nbt(n, r)) == gzip.decompress(data), f"roundtrip {f.name}")

    # 仓库现状通过 check
    check(run(ROOT, "check") == 0, "repo check")

    with tempfile.TemporaryDirectory() as t:
        root = fake_repo(Path(t))
        repo = tool.Repo(root)
        # 原样加入：已存在需 --replace
        check(run(root, "add", str(src)) == 2, "add existing without --replace refused")
        check(run(root, "add", str(src), "--replace") == 0, "add --replace")
        check(repo.index().count("default-noxes.nbt") == 1, "index no duplicate")
        # 改名加入：键被改写，文件名与键一致，生成池行写入
        check(run(root, "add", str(src), "--namespace", "radaraddon", "--name", "noxes_mk2",
                  "--type", "ship", "--weight", "5") == 0, "add renamed")
        out = root / tool.SCHEM_REL / "radaraddon-noxes_mk2.nbt"
        check(out.is_file(), "renamed file written")
        check(tool.schematic_key(tool.read_nbt(out.read_bytes())[1]) == ("radaraddon", "noxes_mk2"), "key rewritten")
        _, a = tool.read_nbt(src.read_bytes())
        _, b = tool.read_nbt(out.read_bytes())
        check(a["schematicsContent"] == b["schematicsContent"], "content untouched by rename")
        check("radaraddon-noxes_mk2.nbt" in repo.index(), "index updated")
        rows = repo.pool_rows()
        row = [r for r in rows if r.get("name") == "noxes_mk2"]
        check(len(row) == 1 and row[0]["vehicleType"] == "taov_core:ship" and row[0]["weight"] == 5, "pool row")
        check(any(r.get("name") == "noxes" for r in rows), "old pool rows kept")
        # 再加一次同键不产生重复池行
        check(run(root, "add", str(out), "--replace", "--type", "ship") == 0, "re-add")
        check(sum(1 for r in repo.pool_rows() if r.get("name") == "noxes_mk2") == 1, "pool upsert")
        check(run(root, "check") == 0, "check after add")
        # 坏输入
        bad = Path(t) / "bad.nbt"
        bad.write_bytes(b"not gzip")
        check(run(root, "add", str(bad)) == 2, "non-nbt refused")
        bad.write_bytes(tool.write_nbt("", {"x": (8, "y")}))
        check(run(root, "add", str(bad)) == 2, "non-taov nbt refused")
        check(run(root, "add", str(src), "--namespace", "a-b") == 2, "dash namespace refused")
        check(run(root, "add", str(src), "--name", "../x") == 2, "path name refused")
        # 漏登记 / 缺文件 -> check 失败
        (root / tool.SCHEM_REL / "default-stray.nbt").write_bytes(src.read_bytes())
        check(run(root, "check") == 1, "unlisted file fails check")
        (root / tool.SCHEM_REL / "default-stray.nbt").unlink()
        repo.write_index(repo.index() + ["default-gone.nbt"])
        check(run(root, "check") == 1, "missing file fails check")
        repo.write_index([f for f in repo.index() if f != "default-gone.nbt"])
        # 删除：文件、清单、生成池行一起去掉
        check(run(root, "remove", "radaraddon-noxes_mk2") == 0, "remove")
        check(not out.exists() and "radaraddon-noxes_mk2.nbt" not in repo.index(), "removed file+index")
        check(not any(r.get("name") == "noxes_mk2" for r in repo.pool_rows()), "removed pool row")
        check(run(root, "check") == 0, "check after remove")

    # 加载源码契约：注入按 index.txt，缺清单才退回 FILES；预览可读 jar 内蓝图
    java = (ROOT / "src/main/java/com/yourname/radaraddon/deadlystrike/DsBundledAiSchematics.java").read_text(encoding="utf-8")
    check("for (String file : files())" in java, "inject iterates files()")
    check('DIR + "index.txt"' in java and "return List.of(FILES);" in java, "index with FILES fallback")
    check("validName(line)" in java, "index entries validated")
    lesson = (ROOT / "src/main/java/com/yourname/radaraddon/client/lesson/LessonTaovNbt.java").read_text(encoding="utf-8")
    check('"/data/radaraddon/ai_schematics/" + fileName' in lesson, "preview falls back to jar schematics")
    gradle = (ROOT / "build.gradle").read_text(encoding="utf-8")
    check("dependsOn tasks.named('checkAiSchematicIndex')" in gradle, "build checks index")

    # sync：按整合包文件夹更新已打包蓝图、按需新增、复制训练出的 ACM 难度档
    with tempfile.TemporaryDirectory() as t:
        root = fake_repo(Path(t) / "repo")
        game = Path(t) / "game"
        (game / "ai_schematics").mkdir(parents=True)
        newer = gzip.compress(gzip.decompress(src.read_bytes()), mtime=12345)
        (game / "ai_schematics" / "default-noxes.nbt").write_bytes(newer)
        n, r = tool.read_nbt(src.read_bytes())
        r["schematicsKey"][1]["name"] = (8, "testjet")
        (game / "ai_schematics" / "default-testjet.nbt").write_bytes(tool.write_nbt(n, r))
        acm = game / "saves" / "w1" / "radaraddon" / "acm"
        acm.mkdir(parents=True)
        (acm / "train-current.tiers.json").write_text('{"ace":{"aggression":0.9}}', encoding="utf-8")
        check(run(root, "sync", "--game", str(game), "--dry-run") == 0, "sync dry-run")
        check((root / tool.SCHEM_REL / "default-noxes.nbt").read_bytes() == src.read_bytes() and not (root / tool.TIERS_REL).exists(), "dry-run writes nothing")
        check(run(root, "sync", "--game", str(game)) == 0, "sync")
        check((root / tool.SCHEM_REL / "default-noxes.nbt").read_bytes() == newer, "bundled blueprint updated from the instance folder")
        check("default-testjet.nbt" not in tool.Repo(root).index(), "unbundled blueprint only listed without --all/--add")
        check((root / tool.TIERS_REL).read_text(encoding="utf-8") == '{"ace":{"aggression":0.9}}', "trained ACM tiers copied into the jar resources")
        check(run(root, "sync", "--game", str(game), "--world", "w1", "--add", "default-testjet.nbt") == 0, "sync --add")
        check("default-testjet.nbt" in tool.Repo(root).index() and any(x.get("name") == "testjet" and x.get("weight") == 0 for x in tool.Repo(root).pool_rows()), "added blueprint indexed with a weight-0 pool row")
        check(run(root, "check") == 0, "check after sync")
        (acm / "train-current.tiers.json").write_text('{"nope":1}', encoding="utf-8")
        check(tool.find_tiers(game, "w1") is None, "invalid tiers file ignored")

    print(f"{'PASS' if FAIL == 0 else 'FAIL'} jar_ai_blueprint {PASS} passed, {FAIL} failed")
    return 1 if FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
