#!/usr/bin/env python3
"""Check actual official 1.20.1 client APIs and run production meshing with real BufferBuilder.

This needs the Mojang client remapped with its matching official mappings. Forge/channel and
unrelated mod-module boundaries remain fixtures; it is not the full Forge build or game rendering.
Download only client-native dependencies from the supplied official Minecraft version manifest.
"""
import argparse
import concurrent.futures
import hashlib
import importlib.util
import json
from pathlib import Path
import subprocess
import urllib.request

ROOT = Path(__file__).resolve().parents[3]
P = "com/yourname/radaraddon/"
D = P + "dhground/"
C = D + "client/"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--runtime", required=True, type=Path)
    parser.add_argument("--manifest", required=True, type=Path)
    parser.add_argument("--server-runtime", required=True, type=Path)
    parser.add_argument("--source-target", action="store_true")
    args = parser.parse_args()
    args.runtime.mkdir(parents=True, exist_ok=True)
    manifest = json.loads(args.manifest.read_text())
    wanted = []
    for library in manifest["libraries"]:
        name = library["name"]
        if any(name.startswith(prefix) for prefix in ("org.lwjgl:lwjgl:", "org.lwjgl:lwjgl-opengl:", "org.lwjgl:lwjgl-jemalloc:")):
            if "natives-" not in name or name.endswith(":natives-linux"):
                wanted.append(library["downloads"]["artifact"])

    def fetch(metadata):
        path = args.runtime / "libraries" / metadata["path"]
        if not path.exists():
            with urllib.request.urlopen(metadata["url"], timeout=30) as response:
                data = response.read()
            if len(data) != metadata["size"] or hashlib.sha1(data).hexdigest() != metadata["sha1"]:
                raise RuntimeError("Official library digest mismatch: " + metadata["path"])
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
        if hashlib.sha1(path.read_bytes()).hexdigest() != metadata["sha1"]:
            raise RuntimeError("Cached official library digest mismatch: " + str(path))
        return path

    with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
        libraries = list(pool.map(fetch, wanted))
    actual_client = args.runtime / "client-mojmap-1.20.1.jar"
    if not actual_client.exists():
        raise RuntimeError("Map the matching official client.jar before this API check")
    libraries += list((args.server_runtime / "bundled/META-INF/libraries").rglob("*.jar"))
    classpath = ":".join(map(str, [actual_client, *libraries]))
    (args.runtime / "classpath.txt").write_text(classpath)
    spec = importlib.util.spec_from_file_location("object_boundaries", Path(__file__).with_name("run_client_review.py"))
    boundary = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(boundary)
    stubs = {name: body for name, body in boundary.STUBS.items()
             if not name.startswith(("net/minecraft/", "com/mojang/", "org/lwjgl/"))}
    stubs[C + "DhGroundMeshShader.java"] = """package com.yourname.radaraddon.dhground.client;
import com.mojang.blaze3d.vertex.*;
public final class DhGroundMeshShader {
 public static final VertexFormat FORMAT=new VertexFormat(com.google.common.collect.ImmutableMap.<String,VertexFormatElement>builder()
 .put("Position",DefaultVertexFormat.ELEMENT_POSITION).put("UV0",DefaultVertexFormat.ELEMENT_UV0).put("Color",DefaultVertexFormat.ELEMENT_COLOR)
 .put("Normal",DefaultVertexFormat.ELEMENT_NORMAL).put("Padding",DefaultVertexFormat.ELEMENT_PADDING).put("UV2",DefaultVertexFormat.ELEMENT_UV2).build());
}"""
    classes = args.runtime / "classes"
    classes.mkdir(exist_ok=True)
    files = [ROOT / "src/main/java" / (D + "DhGroundObjectChunk.java")]
    names = ["DhGroundObjectFaceSink", "DhGroundObjectFaceKey", "DhGroundObjectGeometry", "DhGroundObjectBufferPart",
             "DhGroundObjectBuilt", "DhGroundObjectGpuPart", "DhGroundObjectLive", "DhGroundObjectUpload", "DhGroundObjectMeshBuild",
             "DhGroundObjectJob", "DhGroundObjectClient", "DhGroundPartBounds", "DhGroundDhCoverageAtlas", "DhGroundUploadPacer"]
    files += [ROOT / "src/main/java" / (C + n + ".java") for n in names]
    for name, body in stubs.items():
        path = args.runtime / "fixtures" / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(body)
        files.append(path)
    files.append(Path(__file__).with_name("ObjectGeometryReview.java"))
    flags = ["-source", "17", "-target", "17", "-Xlint:-options"] if args.source_target else ["--release", "17"]
    compile = subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", *flags, "-encoding", "UTF-8",
                              "-cp", classpath, "-d", str(classes), *map(str, files)], text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    (args.runtime / "compile.log").write_text(f"compiler_exit_code={compile.returncode}\n" + compile.stdout)
    print(compile.stdout, end="", flush=True)
    if compile.returncode:
        return compile.returncode
    print("Official mapped Minecraft 1.20.1 client API compilation: PASS; Forge/unrelated modules are boundaries", flush=True)
    run = subprocess.run(["java", "-ea", "-Xmx512m", "-cp", f"{classes}:{classpath}",
                          "com.yourname.radaraddon.dhground.client.ObjectGeometryReview"],
                         text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    (args.runtime / "real-buffer-review.log").write_text(run.stdout)
    print(run.stdout, end="", flush=True)
    return run.returncode


if __name__ == "__main__":
    raise SystemExit(main())
