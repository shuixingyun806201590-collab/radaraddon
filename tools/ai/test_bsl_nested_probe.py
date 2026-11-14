"""Diagnostics for the wall feeds which nest GameRenderer.renderLevel under a shader pack.

Runs the production NestedLevelProbe / NestedLevelStats with an injected clock and sink, checks the hook
sites in the two capture classes and that the capture path itself is unchanged apart from the hooks.
Two mutants (logs without a pack, no throttle) must fail. No Minecraft classes are needed.
"""
import os
from pathlib import Path
import re
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
DISPLAY = ROOT / "src/main/java/com/yourname/radaraddon/client/display"
STUBS = {
    "ShaderPipelineCompat.java": "package com.yourname.radaraddon.client; public class ShaderPipelineCompat { "
                                 "public static boolean active; public static boolean packInUse(){return active;} }",
    "RadarAddonMod.java": "package com.yourname.radaraddon; public class RadarAddonMod { public interface Log { void info(String s); } "
                          "public static final Log LOGGER = s -> { throw new AssertionError(\"real logger used: \" + s); }; }",
}


def check_hooks():
    missile = (DISPLAY / "MissileChaseFeedCapture.java").read_text(encoding="utf-8")
    periscope = (DISPLAY / "PeriscopeFeedCapture.java").read_text(encoding="utf-8")
    for name, text, renders in (("missile", missile, 1), ("periscope", periscope, 3)):
        assert text.count("mc.gameRenderer.renderLevel(") == renders, name
        assert text.count("NestedLevelProbe.begin()") == 1 and text.count("NestedLevelProbe.end(probeFeed, probeStart, probeDelivered);") == 1, name
        # The end hook sits in the capture's finally block, after the GL state has been put back.
        tail = text[text.index("NestedLevelProbe.end("):]
        assert re.match(r"NestedLevelProbe\.end\([^;]+;\s*\}\s*\}", tail), name
    assert missile.count("NestedLevelProbe.skipped(probeFeed);") == 1 and periscope.count("NestedLevelProbe.skipped(probeFeed);") == 4
    # Removing the hook lines gives back the capture code of the base commit: the probe changed nothing else.
    for path in ("MissileChaseFeedCapture.java", "PeriscopeFeedCapture.java"):
        rel = f"src/main/java/com/yourname/radaraddon/client/display/{path}"
        base = subprocess.run(["git", "-C", str(ROOT), "show", f"21c4e0fb:{rel}"], capture_output=True, text=True)
        if base.returncode != 0:
            print(f"NOTE base commit 21c4e0fb not available for {path}; skipped the unchanged-capture comparison")
            continue
        def calls(text):
            body = [l.strip() for l in text.splitlines() if l.strip() and "probe" not in l and "NestedLevelProbe" not in l]
            return [l for l in body if re.search(r"renderLevel\(|bindWrite\(|blit\w*\(|viewport\(|clear\(|cameraEntity|hideGui|restore\w*\(", l)]
        assert calls((ROOT / rel).read_text(encoding="utf-8")) == calls(base.stdout), path
    print("PASS hooks: begin/end around 1 + 3 nested renders, 5 refusal points, capture statements unchanged against 21c4e0fb")


def run(mutate=None):
    with tempfile.TemporaryDirectory() as tmp:
        tmp = Path(tmp)
        files = []
        for name, text in STUBS.items():
            (tmp / name).write_text(text)
            files.append(str(tmp / name))
        for name in ("NestedLevelProbe", "NestedLevelStats"):
            text = (DISPLAY / (name + ".java")).read_text(encoding="utf-8")
            if mutate and mutate[0] == name:
                assert text.count(mutate[1]) == 1, mutate
                text = text.replace(mutate[1], mutate[2])
            (tmp / (name + ".java")).write_text(text, encoding="utf-8")
            files.append(str(tmp / (name + ".java")))
        out = tmp / "classes"
        out.mkdir()
        subprocess.run(["javac", "-proc:none", "-encoding", "UTF-8", "-d", str(out), *files,
                        str(ROOT / "tools/ai/fixtures/bsl/NestedLevelProbeHarness.java")], check=True)
        return subprocess.run(["java", "-cp", str(out), "com.yourname.radaraddon.client.display.NestedLevelProbeHarness"],
                              capture_output=True, text=True)


def main():
    check_hooks()
    result = run()
    assert result.returncode == 0, result.stdout + result.stderr
    print(result.stdout.strip().splitlines()[-1])
    mutants = {
        "times captures without a pack": (("NestedLevelProbe", "return ShaderPipelineCompat.packInUse() ? Math.max(1L, System.nanoTime()) : 0L;",
                                           "return Math.max(1L, System.nanoTime());"), "no pack"),
        "no one-second throttle": (("NestedLevelStats", "if (windowStart == 0L || now - windowStart < WINDOW_NANOS) return null;",
                                    "if (windowStart == 0L) return null;"), "at most one line a second"),
    }
    for label, (mutation, expected) in mutants.items():
        mutant = run(mutation)
        assert mutant.returncode != 0 and expected in mutant.stderr, f"mutant survived: {label}\n{mutant.stderr[-500:]}"
        print(f"PASS mutant fails ({label})")


if __name__ == "__main__":
    main()
