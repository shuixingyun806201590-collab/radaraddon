#!/usr/bin/env python3
"""Compile and execute complete production CPU mesh builder/colours with capture-only external API fixtures.

No OpenGL or game rendering is claimed. BufferBuilder records the actual emitted vertex attributes;
the test compares those triangles to the shared height/water rules and checks local-water textures.
"""
import argparse
import importlib.util
from pathlib import Path
import subprocess

ROOT = Path(__file__).resolve().parents[3]
P = "com/yourname/radaraddon/dhground/"
SOURCES = [P + name + ".java" for name in (
    "DhGroundTile", "DhGroundColours", "DhGroundMeshMath", "DhGroundFine", "DhGroundFineSurface", "DhGroundWater",
    "DhGroundSplit", "DhGroundTruthApply", "DhGroundSurfaceRule", "client/DhGroundMeshBuild", "client/DhGroundMeshSplit",
    "client/DhGroundMeshTemplates", "client/DhGroundMeshScratch", "client/DhGroundMeshBand", "client/DhGroundMeshMorph",
    "client/DhGroundMeshColours", "client/DhGroundColourScratch", "client/DhGroundLook", "client/DhGroundPalette",
    "client/DhGroundAtlasSlots",
)]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--source-target", action="store_true")
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    classes = args.output / "classes"
    classes.mkdir(exist_ok=True)
    module = ROOT / "tools/ai/farmesh_colour_regression/boundary_stubs.py"
    spec = importlib.util.spec_from_file_location("boundaries",module)
    boundaries = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(boundaries)
    stubs = dict(boundaries.STUBS)
    stubs[P + "DhGroundConfig.java"] = """package com.yourname.radaraddon.dhground;
public final class DhGroundConfig {
 public static boolean upgrade = true, slots;
 public static boolean meshPolish() { return false; }
 public static boolean meshVisualUpgrade(){return upgrade;}
 public static boolean meshArt(){return false;}
 public static boolean meshAdaptive(){return true;}
 public static boolean meshTextureSlots(){return slots;}
 public static boolean meshBatchUpload(){return true;}
} """
    # Memory-only textures model the exact rectangles copied by flush(). No GL context is created.
    for name in ("com/mojang/blaze3d/vertex/BufferBuilder.java", "com/mojang/blaze3d/platform/NativeImage.java",
                 "net/minecraft/client/renderer/texture/DynamicTexture.java"):
        stubs[name] = (ROOT / "tools/ai/farmesh/modbench/stub" / (name + ".txt")).read_text(encoding="utf-8")
    files = [str(ROOT / "src/main/java" / name) for name in SOURCES]
    for name, body in stubs.items():
        path = args.output / "fixtures" / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(body)
        files.append(str(path))
    files.append(str(Path(__file__).with_name("FarMeshRenderReview.java")))
    files.append(str(Path(__file__).with_name("FarMeshSeamReview.java")))
    flags = ["-source","17","-target","17","-Xlint:-options"] if args.source_target else ["--release","17"]
    compile = subprocess.run(["java","-m","jdk.compiler/com.sun.tools.javac.Main",*flags,"-encoding","UTF-8","-d",str(classes),*files],
                             text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    (args.output / "compile.log").write_text(compile.stdout)
    print(compile.stdout,end="",flush=True)
    if compile.returncode:
        return compile.returncode
    result = subprocess.run(["java","-ea","-cp",str(classes),"com.yourname.radaraddon.dhground.client.FarMeshRenderReview"],
                            text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT)
    (args.output / "review.log").write_text(result.stdout)
    print(result.stdout,end="",flush=True)
    return result.returncode


if __name__ == "__main__":
    raise SystemExit(main())
