"""PFM-1: radaraddon's PFM mixin must apply (player crash 10-25 19:07, client died at "Initializing game"):

    Mixin apply failed mixins.radaraddon.json:pfm.MixinPfmWorldGenNeighborRead -> com.unlikepaladin.pfm.blocks.FreezerBlock:
    InvalidInjectionException: 'static' modifier of handler method does not match target ... @Redirect::radaraddon$srg

A @Redirect handler's static modifier must match its target method; with method = "*" every caller of BlockGetter.getBlockState in
the target classes is a target. CALLERS below is javap of paladin-furniture-mod-1.2.1-forge-mc1.20.1.jar (Modrinth xVZBZ4ol): every
call is in an instance method, so both handlers must be instance methods. With PFM_JAR=<path> (or the jar in the session scratchpad)
the list is checked against the real bytecode again. --old checks the first (static) version from git and fails.
Run: python tools/ai/test_pfm_mixin_targets.py [--old]
"""
from pathlib import Path
import glob
import os
import re
import subprocess
import sys
import tempfile
import zipfile

ROOT = Path(__file__).resolve().parents[2]
MIXIN = "src/main/java/com/yourname/radaraddon/mixin/pfm/MixinPfmWorldGenNeighborRead.java"
PASS = FAIL = 0

# class -> methods calling BlockGetter.getBlockState (m_8055_), all instance methods (javap -c -p, 10-25)
CALLERS = {
    "ArmChairColoredBlock": ["canConnect", "getShape", "isDifferentOrientation"],
    "BasicLampBlock": ["m_5940_"],
    "BasicTableBlock": ["canConnect"],
    "ClassicNightstandBlock": ["isStand"],
    "ClassicTableBlock": ["m_5940_"],
    "DinnerTableBlock": ["isTable"],
    "FreezerBlock": ["m_5940_"],
    "FridgeBlock": ["m_5940_"],
    "IronFridgeBlock": ["m_5940_"],
    "KitchenCabinetBlock": ["isDifferentOrientation", "m_5940_"],
    "KitchenCounterBlock": ["canConnect", "isDifferentOrientation", "m_5940_"],
    "KitchenCounterOvenBlock": ["m_5940_"],
    "KitchenDrawerBlock": ["m_5940_"],
    "KitchenWallCounterBlock": ["m_5940_"],
    "KitchenWallDrawerBlock": ["m_5940_"],
    "LogTableBlock": ["isTable"],
    "ModernDinnerTableBlock": ["isTable"],
    "SimpleBunkLadderBlock": ["canPlaceOn"],
    "SimpleSofaBlock": ["canConnect"],
}
STATIC_CALLERS = {}   # none in 1.2.1


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


def scan(jar):
    """javap the jar's PFM classes: {class: {method: static}} for methods calling BlockGetter.getBlockState."""
    found = {}
    with tempfile.TemporaryDirectory() as t:
        with zipfile.ZipFile(jar) as z:
            for n in z.namelist():
                if n.startswith("com/unlikepaladin/pfm/") and n.endswith(".class"):
                    z.extract(n, t)
        classes = sorted(glob.glob(t + "/com/unlikepaladin/pfm/blocks/*.class"))   # the furniture blocks (one javap run for all)
        txt = subprocess.run(["javap", "-c", "-p"] + classes, capture_output=True, text=True).stdout
        owner, cur, static = None, None, False
        for line in txt.splitlines():
            c = re.match(r"^(?:[\w ]*?)(?:class|interface) com\.unlikepaladin\.pfm\.blocks\.([\w$]+)", line)
            if c:
                owner = c.group(1)
                continue
            m = re.match(r"^  (.*?)([\w$<>]+)\((.*)\)(?: throws .*)?;$", line)
            if m:
                cur, static = m.group(2), " static " in " " + m.group(1) + " "
                continue
            if "BlockGetter.m_8055_" in line or "BlockGetter.getBlockState" in line:
                found.setdefault(owner, {})[cur] = static
    return found


if "--old" in sys.argv:
    src = subprocess.run(["git", "show", "4d3993d3:" + MIXIN], cwd=ROOT, capture_output=True, text=True).stdout
else:
    src = (ROOT / MIXIN).read_text(encoding="utf-8")

targets = re.findall(r'"com\.unlikepaladin\.pfm\.blocks\.(\w+)"', src)
check(sorted(targets) == sorted(CALLERS), "the mixin targets exactly the 19 PFM classes that call BlockGetter.getBlockState")
redirects = re.findall(r"@Redirect\((.*?)\n\s*(private|public|protected)\s+(static\s+)?BlockState\s+([\w$]+)\(", src, re.S)
check(len(redirects) == 2, "two @Redirect handlers (SRG and dev names)")
for args, _vis, static, name in redirects:
    star = 'method = "*"' in args
    if star:
        check(not static, f"{name}: method = \"*\" over instance-only callers -> the handler must not be static (startup crash 10-25)")
        check(not STATIC_CALLERS, f"{name}: method = \"*\" is only safe while no target class has a static caller")
check("@Unique" in src and "private static BlockState radaraddon$read" in src, "the shared reader stays a static @Unique helper (called, not a handler)")

jar = os.environ.get("PFM_JAR") or next(iter(glob.glob("/tmp/claude-*/*/*/scratchpad/pfmjar/pfm-1.2.1-forge-mc1.20.1.jar")), None)
if jar and Path(jar).exists() and "--old" not in sys.argv:
    real = scan(jar)
    check({c: sorted(m) for c, m in real.items()} == {c: sorted(m) for c, m in CALLERS.items()}, f"pinned callers match the jar's bytecode: {real}")
    check(not any(s for m in real.values() for s in m.values()), "no static caller of getBlockState in PFM 1.2.1")
    print("checked against", jar)
else:
    print("SKIP bytecode cross-check: no PFM jar (set PFM_JAR)")

print(("PASS" if FAIL == 0 else "FAIL") + f" pfm_mixin_targets {PASS} passed, {FAIL} failed")
raise SystemExit(1 if FAIL else 0)
