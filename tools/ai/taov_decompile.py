"""Decompile the TAOV / ControlCraft classes the AI analysis needs into a folder OUTSIDE the repository.

Card: docs/ai/tasks/2026-10-25-taov-decompile-notes.md. Both mods are All Rights Reserved: the decompiled sources stay on
the local machine; only the written notes (docs/ai/reports/2026-10-25-taov-decompile-notes.md) go to GitHub.

  python tools/ai/taov_decompile.py --jar "<mods>/The Adventure of Valkyrien-Skies Forge-1.20.1-0.7.21-all.jar" \
      --cfr <cfr-0.152.jar> --out D:/5-taov-decomp

Writes <out>/<jar name>/ (CFR output for the listed packages) and <out>/manifest.txt (jar name, size, SHA-256, classes found
per target, missing targets). Refuses an output folder inside the repository.
"""
import argparse
import hashlib
import re
import subprocess
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]

# Simple class names (or prefixes ending in '*') the notes must cover, by package root. Report section 4 + our mixin targets.
TARGETS = {
    "com/verr1/taov/": [
        "foundation/vs/attachments/AIAirForceInducer", "foundation/vs/attachments/PlayerHelmForceInducer",
        "foundation/vs/attachments/FloaterAttachment", "foundation/vs/contexts/LogicalAir", "foundation/vs/contexts/LogicalPlayerHelm",
        "foundation/vs/IPhysObject", "foundation/ai/context/air/*", "foundation/ai/targeting/*",
        "blocks/ai_flight/*", "blocks/ai_air/*", "experimental_ai/AiAirBlockEntity", "experimental_ai/weapon/*",
        "blocks/ai_air_weapon/*", "blocks/ai_naval/*", "blocks/TaovAIBase", "blocks/ai_manager/*", "blocks/gun/*",
        "blocks/cannon_control/big_cannon/*", "unstable/management/*", "unstable/valkyrienskies/attachments/AIBlockNetwork",
        "unstable/ai/core/*", "util/TaovAISpawningUtils", "util/VariableTicker", "workers/ShipGenerator",
        "foundation/data/battles/AIVehicleBlackboard", "foundation/data/battles/AIDestroyType", "*AiPlaneBase*",
    ],
    "com/verr1/controlcraft/": [
        "foundation/vsapi/PhysShipWrapper", "foundation/vsapi/*", "content/blocks/OnShipBlockEntity*", "*OnShipBlockEntity*",
    ],
}


def match(name, pattern):
    rx = "^" + re.escape(pattern).replace(r"\*", ".*") + r"(\$.*)?\.class$"
    return re.match(rx, name) is not None


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--jar", required=True, action="append", help="mod jar (repeat for TAOV and ControlCraft)")
    ap.add_argument("--cfr", required=True, help="cfr-0.152.jar")
    ap.add_argument("--out", required=True)
    ap.add_argument("--java", default="java")
    a = ap.parse_args()
    out = Path(a.out).resolve()
    if out == ROOT or ROOT in out.parents:
        sys.exit("refusing to decompile into the repository: " + str(out))
    out.mkdir(parents=True, exist_ok=True)
    lines = []
    for jar in map(Path, a.jar):
        data = jar.read_bytes()
        lines.append(f"jar {jar.name} size {len(data)} sha256 {hashlib.sha256(data).hexdigest()}")
        with zipfile.ZipFile(jar) as z:
            names = [n for n in z.namelist() if n.endswith(".class")]
        wanted = set()
        for root, pats in TARGETS.items():
            for pat in pats:
                full = pat if pat.startswith("*") else root + pat
                if pat.startswith("*"):
                    hits = [n for n in names if n.startswith(root) and match(n[len(root):].split("/")[-1], pat)]
                else:
                    hits = [n for n in names if match(n, full)]
                if not any(n.startswith(root) for n in names):
                    continue
                lines.append(f"  {full}: {len(hits)} class file(s)" + ("" if hits else "  <-- MISSING"))
                wanted.update(hits)
        if not wanted:
            lines.append("  (no target package in this jar)")
            continue
        regex = "^(" + "|".join(re.escape(n[:-6].replace("/", ".")) for n in sorted(wanted) if "$" not in n) + ")(\\$.*)?$"
        dest = out / jar.stem
        r = subprocess.run([a.java, "-jar", a.cfr, str(jar), "--outputdir", str(dest), "--jarfilter", regex,
                            "--silent", "true", "--comments", "false"], capture_output=True, text=True)
        lines.append(f"  cfr exit {r.returncode}, {sum(1 for _ in dest.rglob('*.java'))} java files -> {dest}")
        if r.returncode != 0:
            lines.append("  " + (r.stderr or r.stdout)[-600:].replace("\n", "\n  "))
    (out / "manifest.txt").write_text("\n".join(lines) + "\n", encoding="utf-8")
    print("\n".join(lines))


if __name__ == "__main__":
    main()
