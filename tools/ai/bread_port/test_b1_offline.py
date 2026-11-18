#!/usr/bin/env python3
"""BREAD-B1 offline acceptance 1-3 in one run (card §4).

  python -I tools/ai/bread_port/test_b1_offline.py <decompiled src dir> <tsrg> <extracted jar dir>

1  generator determinism (two runs, byte equal, equal to the committed file) + a fixture with one property method
   renamed to an unknown name: the generator must fail and name the block and the method.
2  check_b1.py: 0 differences; then mutations of the generated table (a strength, a shape number, a dropped skylight,
   an item stack size, a facing kind) must each be reported (proves the checker can see them).
3  bread_assets.py --check: 0 differences; gen_legacy_aliases.py --check OK.
Temporary files live in a fresh temp directory; the repo is restored after the mutation runs.
"""
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
TOOLS = ROOT / "tools/ai"
GEN = ROOT / "src/main/java/com/yourname/radaraddon/bread/init/BreadStaticBlocks.java"
results = []


def run(*args):
    p = subprocess.run([sys.executable, "-I", *map(str, args)], capture_output=True, text=True, encoding="utf-8")
    return p.returncode, p.stdout + p.stderr


def check(name, ok, info=""):
    results.append(ok)
    print(("PASS " if ok else "FAIL ") + name, info)


def main():
    src, tsrg, jar = sys.argv[1:4]
    tmp = Path(tempfile.mkdtemp(prefix="b1test_"))
    try:
        gen = TOOLS / "bread_port/gen_static_blocks.py"
        rc1, _ = run(gen, src, tsrg, "--out", tmp / "a.java")
        rc2, _ = run(gen, src, tsrg, "--out", tmp / "b.java")
        same = rc1 == rc2 == 0 and (tmp / "a.java").read_bytes() == (tmp / "b.java").read_bytes()
        check("1 determinism (two runs byte-equal)", same)
        check("1 committed file == fresh output", same and (tmp / "a.java").read_bytes() == GEN.read_bytes())
        # fixture: copy the decompiled package, rename noOcclusion (m_60955_) in one class to an unknown srg name
        fx = tmp / "fixture"
        pkg = Path(src) / "net/mcreator/myfirstmod"
        shutil.copytree(pkg / "init", fx / "net/mcreator/myfirstmod/init")
        shutil.copytree(pkg / "block", fx / "net/mcreator/myfirstmod/block")
        victim = fx / "net/mcreator/myfirstmod/block/CommandersScopeType1GreenBlock.java"
        victim.write_text(victim.read_text(encoding="utf-8").replace(".m_60955_()", ".m_99999_()"), encoding="utf-8")
        rc, out = run(gen, fx, tsrg, "--out", tmp / "c.java")
        check("1 fixture unknown property fails and names it",
              rc != 0 and "commanders_scope_type_1_green" in out and "m_99999_" in out, out.strip().splitlines()[-1][:160])
        victim.write_text(victim.read_text(encoding="utf-8").replace(".m_99999_()", ".m_60955_()")
                          .replace("return true;", "return state != null;"), encoding="utf-8")
        rc, out = run(gen, fx, tsrg, "--out", tmp / "c.java")
        check("1 fixture non-constant override fails", rc != 0 and "canConnectRedstone not constant" in out,
              out.strip().splitlines()[-1][:160])

        chk = TOOLS / "bread_port/check_b1.py"
        rc, out = run(chk, src, jar)
        check("2 independent check 0 differences", rc == 0 and " 0 differences" in out, out.strip().splitlines()[0])
        original = GEN.read_text(encoding="utf-8")
        mutations = [
            ("strength", 'reg("ceramicarmourblack", Properties.of().sound(SoundType.METAL).strength(5.0F, 80.0F)',
             'reg("ceramicarmourblack", Properties.of().sound(SoundType.METAL).strength(5.0F, 81.0F)'),
            ("shape number", '.shape("north", 2.0, 0.0, 2.0, 14.0, 12.0, 14.0)', '.shape("north", 2.0, 0.0, 2.0, 14.0, 13.0, 14.0)'),
            ("dropped skylight", ".lightBlock(0).skylight(true)", ".lightBlock(0)"),
            ("item stack size", "16.0, 23.0, 16.0), 1)", "16.0, 23.0, 16.0), 0)"),
            ("facing kind", "BreadStaticSpec.of(BreadStaticFacing.NONE)", "BreadStaticSpec.of(BreadStaticFacing.HORIZONTAL)"),
            ("lost property", ".requiresCorrectToolForDrops()", ""),
        ]
        try:
            for name, a, b in mutations:
                if a not in original:
                    check(f"2 mutation {name}", False, "pattern not found")
                    continue
                GEN.write_text(original.replace(a, b, 1), encoding="utf-8")
                rc, out = run(chk, src, jar)
                check(f"2 mutation {name} caught", rc != 0, out.strip().splitlines()[0])
        finally:
            GEN.write_text(original, encoding="utf-8", newline="\n")
        rc, out = run(TOOLS / "bread_assets.py", jar, ROOT / "docs/ai/evidence/bread-full/b1-blocks.csv", "--check")
        check("3 bread_assets --check 0 differences", rc == 0, out.strip().splitlines()[-1])
        rc, out = run(TOOLS / "bread_port/gen_legacy_aliases.py", "--check")
        check("3 legacy block-entity alias list in sync", rc == 0, out.strip())
    finally:
        shutil.rmtree(tmp, ignore_errors=True)
    print(f"RESULT pass={sum(results)} fail={len(results) - sum(results)}")
    return 0 if all(results) else 1


if __name__ == "__main__":
    sys.exit(main())
