#!/usr/bin/env python3
"""Execute production IR rack/flight sun decisions and NBT storage with only Minecraft value types substituted.

--baseline-ref compiles the selected git revision's production classes with the
same expectations. Its missing clocked entry falls back to that revision's real
step method, so rejection is a behaviour failure rather than an API compile error.
"""
import argparse
from pathlib import Path
import subprocess
import tempfile

from test_ir_seeker_r2 import STUBS as COMMON

ROOT = Path(__file__).resolve().parents[2]
BASE = "src/main/java/com/yourname/radaraddon/"
NAMES = ("IrSeekerLogic", "IrSeekerSpec", "IrHeatSource", "IrSeekerState", "IrSeekerStep",
         "IrSeekerStore", "IrRackJudge", "IrRackSeekerState", "IrRackView", "IrCue")
STUBS = dict(COMMON)
STUBS["net/minecraft/nbt/CompoundTag.java"] = """package net.minecraft.nbt;
import java.util.*;
public class CompoundTag {
 private final Map<String,Object> values=new HashMap<>();
 public void putInt(String k,int v){values.put(k,v);} public void putLong(String k,long v){values.put(k,v);}
 public void putDouble(String k,double v){values.put(k,v);} public void putBoolean(String k,boolean v){values.put(k,v);}
 public void putString(String k,String v){values.put(k,v);} public void putUUID(String k,UUID v){values.put(k,v);}
 public boolean contains(String k){return values.containsKey(k);} public void remove(String k){values.remove(k);}
 public boolean hasUUID(String k){return values.get(k) instanceof UUID;} public UUID getUUID(String k){return (UUID)values.get(k);}
 public int getInt(String k){return values.get(k) instanceof Number n?n.intValue():0;}
 public long getLong(String k){return values.get(k) instanceof Number n?n.longValue():0;}
 public double getDouble(String k){return values.get(k) instanceof Number n?n.doubleValue():0;}
 public boolean getBoolean(String k){return Boolean.TRUE.equals(values.get(k));}
 public String getString(String k){return values.get(k) instanceof String s?s:"";}
}
"""


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source-root", type=Path, default=ROOT)
    parser.add_argument("--baseline-ref")
    parser.add_argument("--case", choices=("all", "rack", "flight", "timing", "store"), default="all")
    args = parser.parse_args()
    paths = [BASE + "guidance/ir/" + name + ".java" for name in NAMES]
    paths += [BASE + "guidance/aam/IrCaptureRules.java", BASE + "guidance/aam/IrCaptureDetail.java"]
    with tempfile.TemporaryDirectory(prefix="ir-sun-") as tmp:
        out = Path(tmp)
        files = []
        for rel in paths:
            source = subprocess.check_output(["git", "show", f"{args.baseline_ref}:{rel}"], cwd=args.source_root, text=True) \
                if args.baseline_ref else (args.source_root / rel).read_text()
            path = out / rel
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(source)
            files.append(path)
        for rel, source in STUBS.items():
            path = out / "stubs" / rel
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(source)
            files.append(path)
        files.append(ROOT / "tools/ai/ir-tests/IrSunGateChecks.java")
        subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-encoding", "UTF-8",
                        "-source", "17", "-target", "17", "-Xlint:-options", "-d", str(out / "classes"),
                        *map(str, files)], check=True)
        return subprocess.run(["java", "-cp", str(out / "classes"), "IrSunGateChecks", args.case]).returncode


if __name__ == "__main__":
    raise SystemExit(main())
