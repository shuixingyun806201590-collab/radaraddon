#!/usr/bin/env python3
"""Naval breech loading 11-01 (user): with the Cannon Loader pushing from the breech end, the last powder charge always
stayed at the chamber door (one charge never went in). CBC ScrewBreechBlockEntity.canLoadBlock is always false, so the
ram head could not enter the breech cell. The naval breech now lets loaders (ram/worm head, poles) in while OPEN.

Source checks with mutants plus a small 1-D push model of the CBC loader (MC/CBC not available offline). Live game NOT_RUN.
"""
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon/cannon/naval/NavalScrewBreechBlockEntity.java"
fails = 0


def check(ok, what):
    global fails
    print(("PASS " if ok else "FAIL ") + what)
    if not ok:
        fails += 1


def rows(src):
    body = src.split("private boolean loaderMayPass")[1] if "private boolean loaderMayPass" in src else ""
    return [
        ("public boolean canLoadBlock(StructureTemplate.StructureBlockInfo blockInfo)" in src
         and "if (loaderMayPass(blockInfo)) {" in src and "return super.canLoadBlock(blockInfo);" in src,
         "breech: loaders pass, munitions keep the CBC rule"),
        ("state.getValue(ScrewBreechBlock.OPEN) != BigCannonEnd.OPEN" in body, "breech: only while fully open"),
        ("!this.cannonBehavior().block().state().isAir()" in body, "breech: only when the breech cell is empty"),
        ("IBigCannonBlockEntity.isValidLoader(facing.getAxis(), blockInfo)" in body, "breech: only loaders on the cannon axis"),
    ]


def push(n_charges, chamber, ram_enters_breech):
    """1-D CBC loader model. Cells: 0 = breech, 1..chamber = chamber, chamber+1 = shell (blocks).
    Train (front first): n charges then the ram head, starting just behind the breech. The train advances while the
    front block can enter the next cell; the ram head may enter the breech only when ram_enters_breech. Returns the
    number of charges that end inside the chamber (cells 1..chamber)."""
    pos = [-(i + 1) for i in range(n_charges)] + [-(n_charges + 1)]  # charges front-first, ram last
    while True:
        nxt = [p + 1 for p in pos]
        if nxt[0] > chamber:  # front would hit the shell
            break
        if nxt[-1] == 0 and not ram_enters_breech:  # ram head blocked at the breech
            break
        pos = nxt
    return sum(1 for p in pos[:-1] if 1 <= p <= chamber)


src = SRC.read_text(encoding="utf-8")
for ok, what in rows(src):
    check(ok, what)

for n in (1, 4, 5, 6, 7):
    check(push(n, 8, False) == n - 1, f"model reproduces the report: {n} charge(s) -> {n - 1} in (ram stuck at breech)")
    check(push(n, 8, True) == n, f"model with the fix: {n} charge(s) -> all {n} in")

mutants = {
    "no loader pass": ("if (loaderMayPass(blockInfo)) {", "if (false) {"),
    "closed breech too": ("state.getValue(ScrewBreechBlock.OPEN) != BigCannonEnd.OPEN", "false"),
    "anything passes": ("IBigCannonBlockEntity.isValidLoader(facing.getAxis(), blockInfo)", "true"),
    "occupied cell": ("!this.cannonBehavior().block().state().isAir()", "false"),
}
for name, (a, b) in mutants.items():
    m = src.replace(a, b, 1)
    check(m != src and not all(ok for ok, _ in rows(m)), f"mutant caught: {name}")

print(f"test_naval_breech_load: {'PASS' if not fails else 'FAIL'} ({fails} failed); compile/live NOT_RUN")
sys.exit(1 if fails else 0)
