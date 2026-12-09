#!/usr/bin/env python3
"""Replay interleaved radar pictures through production Java client methods with Minecraft and VS fixtures."""
import argparse
from pathlib import Path
import subprocess
import tempfile


def method(source, declaration):
    start = source.index(declaration)
    opening = source.index("{", start)
    depth = 0
    for index in range(opening, len(source)):
        depth += int(source[index] == "{") - int(source[index] == "}")
        if depth == 0:
            return source[start:index + 1]
    raise ValueError(f"Unclosed method {declaration}")


def methods(source, declarations):
    return "\n".join(method(source, declaration) for declaration in declarations)


def build(root, template):
    client = root / "src/main/java/com/yourname/radaraddon/client"
    hooks = (client / "ClientPacketHooks.java").read_text(encoding="utf-8")
    feed = (client / "display/SensorFeedCache.java").read_text(encoding="utf-8")
    screen = (client / "screen/AirborneRadarScreen.java").read_text(encoding="utf-8")
    head = (client / "screen/HeadTrackRenderer.java").read_text(encoding="utf-8")
    hook_code = methods(hooks, ["public static void airborneRadarData(", "private static boolean placeholder("])
    hook_code = hook_code.replace("com.yourname.radaraddon.RadarAddonMod.LOGGER", "NoLog")
    hook_code = hook_code.replace("com.yourname.radaraddon.AirborneRadarTrace", "NoLog")
    cache_methods = [
        "public static void aliasAirborne(",
        "public static AirborneFeed getAirborne(",
        "public static boolean sameAirframe(",
        "public static void putAirborne(",
        "public static BlockPos newestRadarPos(long maxAgeMs,",
        "public static void bindSoleRecent(",
    ]
    for declaration in [
        "public static boolean matchesRadarPicture(",
        "public static void beginRadarView(",
        "private static boolean isRadarBlockAlias(",
    ]:
        if declaration in feed:
            cache_methods.append(declaration)
    cache_code = methods(feed, cache_methods)
    cache_code = cache_code.replace("@org.jetbrains.annotations.Nullable ", "")
    cache_code = cache_code.replace("com.yourname.radaraddon.network.AirborneScanWire.EMPTY", '""')
    cache_code = cache_code.replace("com.yourname.radaraddon.ew.EwPodSnap.EMPTY", '""')
    for name, replacement in {
        "HOOKS": hook_code,
        "ACTIVATE": method(head, "public static void activate("),
        "CACHE": cache_code,
        "CONSTRUCTOR": method(screen, "public AirborneRadarScreen("),
        "HOLD": method(screen, "public void holdPicture("),
    }.items():
        template = template.replace(f"/*{name}*/", replacement)
    return template


def main():
    here = Path(__file__).resolve().parent
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=here.parents[2], help="Project checkout to test")
    parser.add_argument("--baseline", action="store_true", help="Expect the old cross-source failures")
    args = parser.parse_args()
    source = build(args.root, (here / "Probe.java.in").read_text(encoding="utf-8"))
    with tempfile.TemporaryDirectory() as temporary:
        file = Path(temporary) / "Probe.java"
        file.write_text(source, encoding="utf-8")
        subprocess.run([
            "java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-Xlint:-options",
            "-encoding", "UTF-8", "-source", "17", "-target", "17", str(file)
        ], check=True)
        result = subprocess.run(["java", "-cp", temporary, "Probe"], text=True, capture_output=True)
    print(result.stdout, end="")
    if result.stderr:
        print(result.stderr, end="")
    if args.baseline:
        required = (
            "FAIL B arrives first: no console picture on A",
            "FAIL empty foreign scan cannot wipe A HUD",
            "FAIL open B menu: late A packet leaves B panel",
        )
        return 0 if result.returncode == 1 and all(case in result.stdout for case in required) else 1
    return result.returncode


if __name__ == "__main__":
    raise SystemExit(main())
